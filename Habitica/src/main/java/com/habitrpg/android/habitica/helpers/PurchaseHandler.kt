package com.habitrpg.android.habitica.helpers

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.core.content.edit
import androidx.lifecycle.asFlow
import androidx.preference.PreferenceManager
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesResponseListener
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryPurchasesParams
import com.android.billingclient.api.acknowledgePurchase
import com.android.billingclient.api.consumePurchase
import com.android.billingclient.api.queryPurchasesAsync
import com.habitrpg.android.habitica.HabiticaBaseApplication
import com.habitrpg.android.habitica.R
import com.habitrpg.android.habitica.data.ApiClient
import com.habitrpg.android.habitica.extensions.addOkButton
import com.habitrpg.android.habitica.models.user.User
import com.habitrpg.android.habitica.ui.activities.PurchaseActivity
import com.habitrpg.android.habitica.ui.viewmodels.MainUserViewModel
import com.habitrpg.android.habitica.ui.views.dialogs.HabiticaAlertDialog
import com.habitrpg.common.habitica.helpers.Clearable
import com.habitrpg.common.habitica.helpers.ExceptionHandler
import com.habitrpg.common.habitica.helpers.launchCatching
import com.habitrpg.shared.habitica.models.IAPGift
import com.habitrpg.shared.habitica.models.PurchaseValidationRequest
import com.habitrpg.shared.habitica.models.Transaction
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import retrofit2.HttpException
import java.util.Date
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.DurationUnit
import kotlin.time.toDuration

fun ProductDetails.getBaseOfferDetails(): ProductDetails.SubscriptionOfferDetails? =
    subscriptionOfferDetails?.firstOrNull {
        it.offerId ==
            null ||
            it.offerId == it.basePlanId
    }

class PurchaseHandler(
    private val context: Context,
    private val apiClient: ApiClient,
    private val userViewModel: MainUserViewModel,
    private val configManager: AppConfigManager,
    private val crashReporter: CrashReporter,
    billingClientFactory: (PurchasesUpdatedListener) -> BillingClient = { listener ->
        BillingClient
            .newBuilder(context)
            .setListener(listener)
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .enableAutoServiceReconnection()
            .build()
    },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : PurchasesUpdatedListener,
    PurchasesResponseListener,
    Clearable {
    private var scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val billingClient = billingClientFactory(this)
    private val inventoryManager = InventoryManager(billingClient, crashReporter)

    // Kept per instance (the handler is a singleton) and persisted, so a flow survives an app restart
    private val preferences: SharedPreferences = PreferenceManager.getDefaultSharedPreferences(context)
    private val pendingGifts: MutableMap<String, Triple<Date, String, String>> = ConcurrentHashMap()
    private var deferredSubscriptionSku: String? = null
        set(value) {
            field = value
            preferences.edit { putString(DEFERRED_SUBSCRIPTION_SKU_KEY, value) }
        }
    private var upgradedSubscriptionSku: String? = null
        set(value) {
            field = value
            preferences.edit { putString(UPGRADED_SUBSCRIPTION_SKU_KEY, value) }
        }

    override fun onPurchasesUpdated(
        result: BillingResult,
        purchases: MutableList<Purchase>?,
    ) {
        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            resetPendingFlowState()
        }
        processPurchases(result, purchases ?: emptyList())
    }

    private fun resetPendingFlowState() {
        removeGift(pendingFlowSku)
        pendingFlowSku = null
        deferredSubscriptionSku = null
        upgradedSubscriptionSku = null
        isSaleGemPurchase = false
    }

    override fun onQueryPurchasesResponse(
        result: BillingResult,
        purchases: MutableList<Purchase>,
    ) {
        processPurchases(result, purchases)
    }

    private fun processPurchases(
        result: BillingResult,
        purchases: List<Purchase>,
    ) {
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                if (purchases.isEmpty()) return
                scope.launchCatching {
                    val user =
                        userViewModel.user
                            .asFlow()
                            .filterNotNull()
                            .first()
                    val plan = user.purchased?.plan
                    for (purchase in purchases) {
                        val product = HabiticaProduct.forSku(purchase.products.firstOrNull() ?: "") ?: continue
                        if (plan?.isActive == true &&
                            HabiticaProduct.allSubscriptionTypes.contains(product) &&
                            purchase.purchaseToken == plan.customerId
                        ) {
                            // Same purchase that the plan was created from. If the user cancelled and then
                            // resubscribed through the Play Store, the token stays the same but it auto renews again.
                            if (plan.dateTerminated != null && purchase.isAutoRenewing) {
                                reactivateSubscription(purchase)
                            }
                            if (!purchase.isAcknowledged) {
                                scope.launchCatching { acknowledgePurchase(purchase) }
                            }
                            continue
                        }
                        handle(purchase)
                    }
                }
            }

            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                scope.launchCatching {
                    queryPurchases()
                }
            }

            // Device state (no Google account, no Play Store, offline), not an app bug
            BillingClient.BillingResponseCode.USER_CANCELED,
            BillingClient.BillingResponseCode.SERVICE_DISCONNECTED,
            BillingClient.BillingResponseCode.BILLING_UNAVAILABLE,
            BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE,
            BillingClient.BillingResponseCode.NETWORK_ERROR,
            -> {
                return
            }

            else -> {
                crashReporter.logException(Throwable(result.debugMessage))
            }
        }
    }

    init {
        loadPendingGifts()
        loadDeferredSubscriptionSkus()
        startListening()
    }

    fun startListening() {
        if (billingClient.connectionState == BillingClient.ConnectionState.CONNECTING ||
            billingClient.connectionState == BillingClient.ConnectionState.CONNECTED
        ) {
            // Don't connect again if it's already connected
            return
        }
        billingClient.startConnection(
            object : BillingClientStateListener {
                override fun onBillingSetupFinished(billingResult: BillingResult) {
                    when (billingResult.responseCode) {
                        BillingClient.BillingResponseCode.OK -> {
                            scope.launchCatching {
                                queryPurchases()
                            }
                        }
                    }
                }

                override fun onBillingServiceDisconnected() {
                }
            },
        )
    }

    override fun clear() {
        scope.cancel()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        processedPurchases.clear()
        reactivatedPurchases.clear()
        displayedConfirmations.clear()
    }

    suspend fun queryPurchases() {
        retryUntil {
            billingClient.isReady
        }
        val subResponse =
            billingClient.queryPurchasesAsync(
                QueryPurchasesParams
                    .newBuilder()
                    .setProductType(BillingClient.ProductType.SUBS)
                    .build(),
            )
        Log.d("PurchaseHandler", "Queried subscription purchases, response code: ${subResponse.billingResult.responseCode}")
        Log.d("PurchaseHandler", "Subscription purchases found: ${subResponse.purchasesList.map { it.products.firstOrNull() }}")
        processPurchases(subResponse.billingResult, subResponse.purchasesList)
        val iapResponse =
            billingClient.queryPurchasesAsync(
                QueryPurchasesParams
                    .newBuilder()
                    .setProductType(BillingClient.ProductType.INAPP)
                    .build(),
            )
        processPurchases(iapResponse.billingResult, iapResponse.purchasesList)
        Log.d("PurchaseHandler", "Queried iap purchases, response code: ${iapResponse.billingResult.responseCode}")
        Log.d("PurchaseHandler", "In-app purchases found: ${iapResponse.purchasesList.map { it.products.firstOrNull() }}")
    }

    suspend fun loadGryphatriceProduct() = inventoryManager.loadInAppProduct(HabiticaProduct.JUBILANT_GRYPHATRICE)

    suspend fun loadGemProducts() = inventoryManager.loadGemProducts()

    suspend fun loadSubscriptionProducts() = inventoryManager.loadSubscriptionProducts()

    suspend fun loadInAppProduct(product: HabiticaProduct) = inventoryManager.loadInAppProduct(product)

    suspend fun loadGiftSubscriptionProducts() = inventoryManager.loadGiftSubscriptionProducts()

    private fun isSubscriptionUpgrade(
        oldPurchase: Purchase,
        newSkuDetails: ProductDetails,
    ): Boolean {
        if (oldPurchase.products.firstOrNull() == null) return false
        val oldSku = oldPurchase.products.first()
        val oldProduct = HabiticaProduct.forSku(oldSku) ?: return false
        val newProduct = HabiticaProduct.forSku(newSkuDetails.productId) ?: return false
        if (!HabiticaProduct.allSubscriptionTypes.contains(oldProduct) ||
            !HabiticaProduct.allSubscriptionTypes.contains(newProduct)
        ) {
            return false
        }
        val oldDuration = oldProduct.getSubscriptionDuration()
        val newDuration = newProduct.getSubscriptionDuration()
        return newDuration > oldDuration
    }

    private fun getReplacementMode(
        oldPurchase: Purchase,
        newSkuDetails: ProductDetails,
    ): Int =
        if (isSubscriptionUpgrade(oldPurchase, newSkuDetails)) {
            Log.d("PurchaseHandler", "Subscription Upgrade: ${oldPurchase.products.firstOrNull()} -> ${newSkuDetails.productId}")
            BillingFlowParams.ProductDetailsParams.SubscriptionProductReplacementParams.ReplacementMode.CHARGE_FULL_PRICE
        } else {
            Log.d(
                "PurchaseHandler",
                "Subscription Downgrade or Lateral Change: ${oldPurchase.products.firstOrNull()} -> ${newSkuDetails.productId}",
            )
            BillingFlowParams.ProductDetailsParams.SubscriptionProductReplacementParams.ReplacementMode.DEFERRED
        }

    suspend fun purchase(
        activity: Activity,
        skuDetails: ProductDetails,
        recipient: String? = null,
        recipientUsername: String? = null,
        isSaleGemPurchase: Boolean = false,
    ) {
        this.isSaleGemPurchase = isSaleGemPurchase
        pendingFlowSku = skuDetails.productId
        if (recipient != null) {
            addGift(skuDetails.productId, recipient, recipientUsername ?: recipient)
        } else {
            removeGift(skuDetails.productId)
        }
        var productDetailsParams =
            BillingFlowParams.ProductDetailsParams
                .newBuilder()
                .setProductDetails(skuDetails)
        skuDetails.subscriptionOfferDetails?.firstOrNull()?.offerToken?.let { offerToken ->
            productDetailsParams = productDetailsParams.setOfferToken(offerToken)
        }
        var flowParams =
            BillingFlowParams
                .newBuilder()
                .setObfuscatedAccountId(userViewModel.userID)

        if (skuDetails.productType == BillingClient.ProductType.SUBS) {
            deferredSubscriptionSku = null
            upgradedSubscriptionSku = null
            val existingSub = checkForSubscription()
            if (existingSub != null && existingSub.isAutoRenewing) {
                val replacementMode = getReplacementMode(existingSub, skuDetails)
                if (replacementMode ==
                    BillingFlowParams.ProductDetailsParams.SubscriptionProductReplacementParams.ReplacementMode.DEFERRED
                ) {
                    deferredSubscriptionSku = skuDetails.productId
                } else {
                    upgradedSubscriptionSku = skuDetails.productId
                }
                productDetailsParams =
                    productDetailsParams.setSubscriptionProductReplacementParams(
                        BillingFlowParams.ProductDetailsParams.SubscriptionProductReplacementParams
                            .newBuilder()
                            .setOldProductId(existingSub.products.first())
                            .setReplacementMode(replacementMode)
                            .build(),
                    )
                flowParams =
                    flowParams.setSubscriptionUpdateParams(
                        BillingFlowParams.SubscriptionUpdateParams
                            .newBuilder()
                            .setOldPurchaseToken(existingSub.purchaseToken)
                            .build(),
                    )
            }
        }

        flowParams =
            flowParams.setProductDetailsParamsList(
                listOf(productDetailsParams.build()),
            )
        billingClient.launchBillingFlow(activity, flowParams.build())
    }

    private suspend fun consume(
        purchase: Purchase,
        retries: Int = 4,
    ) {
        retryUntil { billingClient.isReady }
        val params = ConsumeParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()
        val result = billingClient.consumePurchase(params)
        Log.d(
            "PurchaseHandler",
            "Consume purchase ${purchase.products.firstOrNull()} result: ${result.billingResult.responseCode}, retries left: $retries",
        )
        if (result.billingResult.responseCode != BillingClient.BillingResponseCode.OK && retries > 0) {
            delay(500.milliseconds)
            consume(purchase, retries - 1)
        } else if (result.billingResult.responseCode != BillingClient.BillingResponseCode.OK) {
            // Throw an error to continue the flow
            throw Exception("Failed to consume purchase after multiple attempts")
        }
    }

    private var processedPurchases = ConcurrentHashMap.newKeySet<String>()

    private fun handle(purchase: Purchase) {
        val orderId = purchase.orderId ?: return
        if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED ||
            processedPurchases.contains(orderId)
        ) {
            return
        }
        processedPurchases.add(orderId)
        val sku = purchase.products.firstOrNull()
        val product = HabiticaProduct.forSku(sku ?: "") ?: return
        Log.d(
            "PurchaseHandler",
            "Handling purchase: ${purchase.products.firstOrNull()}, orderId: $orderId, autoRenewing: ${purchase.isAutoRenewing}",
        )
        when {
            product == HabiticaProduct.JUBILANT_GRYPHATRICE -> {
                val validationRequest = buildValidationRequest(purchase)
                scope.launchCatching {
                    try {
                        apiClient.validatePurchase(validationRequest)
                        processedPurchase()
                        val gift = removeGift(sku)
                        consume(purchase)
                        displayGryphatriceConfirmationDialog(gift?.third)
                    } catch (throwable: Throwable) {
                        handleError(throwable, purchase)
                    }
                }
            }

            HabiticaProduct.allGemTypes.contains(product) -> {
                val validationRequest = buildValidationRequest(purchase)
                scope.launchCatching {
                    try {
                        val response = apiClient.validatePurchase(validationRequest)
                        Log.d("PurchaseHandler", "Purchase validation response for ${purchase.products.firstOrNull()}: $response")
                        processedPurchase()
                        val gift = removeGift(sku)
                        consume(purchase)
                        if (response != null) {
                            displayConfirmationDialog(purchase, gift?.second, gift?.third)
                        }
                    } catch (throwable: Throwable) {
                        handleError(throwable, purchase)
                    }
                }
            }

            HabiticaProduct.allSubscriptionNoRenewTypes.contains(product) -> {
                val validationRequest = buildValidationRequest(purchase)
                scope.launchCatching {
                    try {
                        // Returns no data, failures throw
                        apiClient.validateNoRenewSubscription(validationRequest)
                        processedPurchase()
                        val gift = removeGift(sku)
                        consume(purchase)
                        displayConfirmationDialog(purchase, gift?.second, gift?.third)
                    } catch (throwable: Throwable) {
                        handleError(throwable, purchase)
                    }
                }
            }

            HabiticaProduct.allSubscriptionTypes.contains(product) -> {
                val validationRequest = buildValidationRequest(purchase)
                if (deferredSubscriptionSku != null) {
                    validationRequest.deferredSku = deferredSubscriptionSku
                }
                scope.launchCatching {
                    try {
                        // Returns no data, failures throw
                        apiClient.validateSubscription(validationRequest)
                        acknowledgePurchase(purchase)
                        processedPurchase()
                        displayConfirmationDialog(purchase)
                    } catch (throwable: Throwable) {
                        handleError(throwable, purchase)
                    }
                }
            }
        }
    }

    private val reactivatedPurchases = ConcurrentHashMap.newKeySet<String>()

    private fun reactivateSubscription(purchase: Purchase) {
        if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED ||
            !reactivatedPurchases.add(purchase.purchaseToken)
        ) {
            return
        }
        Log.d("PurchaseHandler", "Reactivating subscription: ${purchase.products.firstOrNull()}, orderId: ${purchase.orderId}")
        scope.launchCatching {
            try {
                apiClient.validateSubscription(buildValidationRequest(purchase))
                processedPurchase()
            } catch (throwable: Throwable) {
                reactivatedPurchases.remove(purchase.purchaseToken)
                crashReporter.logException(throwable)
            }
        }
    }

    private suspend fun acknowledgePurchase(
        purchase: Purchase,
        retries: Int = 4,
    ) {
        if (retries == 0) {
            return
        }
        val params =
            AcknowledgePurchaseParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()
        val response = billingClient.acknowledgePurchase(params)
        Log.d(
            "PurchaseHandler",
            "Acknowledge purchase ${purchase.products.firstOrNull()} result: ${response.responseCode}, retries left: $retries",
        )
        if (response.responseCode != BillingClient.BillingResponseCode.OK) {
            delay(500.milliseconds)
            acknowledgePurchase(purchase, retries - 1)
        }
    }

    private suspend fun processedPurchase() {
        userViewModel.userRepository.retrieveUser(
            withTasks = false,
            forced = true,
        )
    }

    private fun buildValidationRequest(purchase: Purchase): PurchaseValidationRequest {
        val validationRequest = PurchaseValidationRequest()
        validationRequest.sku = purchase.products.firstOrNull()
        validationRequest.transaction = Transaction()
        validationRequest.transaction?.receipt = purchase.originalJson
        validationRequest.transaction?.signature = purchase.signature
        pendingGifts[validationRequest.sku]?.let { gift ->
            // If the gift and the purchase happened within 5 minutes, we consider them to match.
            // Otherwise the gift is probably an old one that wasn't cleared out correctly
            if (kotlin.math.abs(gift.first.time - purchase.purchaseTime) < 5.toDuration(DurationUnit.MINUTES).inWholeMilliseconds) {
                validationRequest.gift = IAPGift(gift.second)
            } else {
                removeGift(validationRequest.sku ?: "")
            }
        }
        Log.d("PurchaseHandler", "Built validation request: ${validationRequest.sku}, gift: ${validationRequest.gift?.uuid}")
        return validationRequest
    }

    private fun handleError(
        throwable: Throwable,
        purchase: Purchase,
    ) {
        when (throwable) {
            is HttpException -> {
                if (throwable.code() == 401) {
                    val res = apiClient.getErrorResponse(throwable)
                    if (res.message != null && res.message == "RECEIPT_ALREADY_USED") {
                        scope.launchCatching {
                            processedPurchase()
                        }
                        val sku = purchase.products.firstOrNull()
                        removeGift(sku)
                        scope.launchCatching {
                            if (HabiticaProduct.allSubscriptionTypes.contains(HabiticaProduct.forSku(sku ?: ""))) {
                                if (!purchase.isAcknowledged) acknowledgePurchase(purchase)
                            } else {
                                consume(purchase)
                            }
                        }
                        return
                    }
                }
            }
        }
        purchase.orderId?.let { processedPurchases.remove(it) }
        crashReporter.logException(throwable)
    }

    suspend fun checkForSubscription(onlyAcknowledged: Boolean = true): Purchase? {
        val result =
            withContext(ioDispatcher) {
                val params =
                    QueryPurchasesParams
                        .newBuilder()
                        .setProductType(BillingClient.ProductType.SUBS)
                        .build()
                billingClient.queryPurchasesAsync(params)
            }
        if (result.billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
            return findMostRecentSubscription(result.purchasesList, onlyAcknowledged)
        }
        throw Exception("Failed to query purchases")
    }

    private fun findMostRecentSubscription(
        purchasesList: List<Purchase>,
        onlyAcknowledged: Boolean = true,
    ): Purchase? {
        var purchases = purchasesList
        if (onlyAcknowledged) {
            purchases = purchases.filter { it.isAcknowledged }
        }
        purchases = purchases.sortedByDescending { it.purchaseTime }
        var fallback: Purchase? = null
        // If there is a subscription that is still active, prioritise that. Otherwise return the most recent one.
        for (purchase in purchases) {
            if (purchase.isAutoRenewing) {
                Log.d("PurchaseHandler", "Found active subscription: ${purchase.products.firstOrNull()}, orderId: ${purchase.orderId}")
                return purchase
            } else if (!purchase.isAutoRenewing && fallback == null) {
                fallback = purchase
            }
        }
        Log.d(
            "PurchaseHandler",
            "No active subscription found, returning most recent one: ${fallback?.products?.firstOrNull()}, orderId: ${fallback?.orderId}",
        )
        return fallback
    }

    private var alreadyTriedCancellation = false

    suspend fun cancelSubscription(): User? {
        if (alreadyTriedCancellation) return null
        alreadyTriedCancellation = true
        Log.d("PurchaseHandler", "Attempting to cancel subscription on server side")
        try {
            apiClient.cancelSubscription()
        } finally {
            alreadyTriedCancellation = false
        }
        return userViewModel.userRepository.retrieveUser(false, true)
    }

    private var isSaleGemPurchase = false
    private var pendingFlowSku: String? = null

    private val displayedConfirmations = ConcurrentHashMap.newKeySet<String>()

    private fun displayConfirmationDialog(
        purchase: Purchase,
        giftedToID: String? = null,
        giftedTo: String? = null,
    ) {
        val orderId = purchase.orderId ?: return
        if (displayedConfirmations.contains(orderId)) {
            return
        }
        displayedConfirmations.add(orderId)
        scope.launchCatching {
            val application =
                (context as? HabiticaBaseApplication)
                    ?: (context.applicationContext as? HabiticaBaseApplication) ?: return@launchCatching
            val sku = purchase.products.firstOrNull() ?: return@launchCatching
            val (title, message) = confirmationText(sku, giftedToID, giftedTo) ?: return@launchCatching
            application.currentActivity?.get()?.let { activity ->
                val alert = HabiticaAlertDialog(activity)
                alert.setTitle(title)
                message?.let { alert.setMessage(it) }
                alert.addOkButton { dialog, _ ->
                    dialog.dismiss()
                    if (giftedTo != null) {
                        if (activity is PurchaseActivity) {
                            activity.finish()
                        }
                    }
                }
                alert.enqueue()
            }
        }
    }

    /** Title and message for a purchase confirmation. Clears the pending up/downgrade marker it reports on. */
    @VisibleForTesting
    internal fun confirmationText(
        sku: String,
        giftedToID: String? = null,
        giftedTo: String? = null,
    ): Pair<String, String?>? {
        val product = HabiticaProduct.forSku(sku) ?: return null
        var title = context.getString(R.string.successful_purchase_generic)
        val message =
            when {
                HabiticaProduct.allSubscriptionNoRenewTypes.contains(product) -> {
                    title = context.getString(R.string.gift_confirmation_title)
                    context.getString(
                        if (configManager.activePromo()?.identifier == "g1g1" && giftedToID != userViewModel.user.value?.id) {
                            R.string.gift_confirmation_text_sub_g1g1
                        } else {
                            R.string.gift_confirmation_text_sub
                        },
                        giftedTo,
                        product.getSubscriptionDuration().toString(),
                    )
                }

                HabiticaProduct.allSubscriptionTypes.contains(product) -> {
                    if (deferredSubscriptionSku != null) {
                        deferredSubscriptionSku = null
                        context.getString(R.string.subscription_downgraded_confirmation)
                    } else if (upgradedSubscriptionSku != null) {
                        upgradedSubscriptionSku = null
                        context.getString(R.string.subscription_upgraded_confirmation)
                    } else {
                        if (sku == HabiticaProduct.SUBSCRIPTION_1_MONTH.sku) {
                            context.getString(R.string.subscription_confirmation)
                        } else {
                            context.getString(
                                R.string.subscription_confirmation_multiple,
                                product.getSubscriptionDuration().toString(),
                            )
                        }
                    }
                }

                HabiticaProduct.allGemTypes.contains(product) && giftedTo != null -> {
                    title = context.getString(R.string.gift_confirmation_title)
                    context.getString(
                        R.string.gift_confirmation_text_gems_new,
                        giftedTo,
                        product.getGemAmount(isSaleGemPurchase).toString(),
                    )
                }

                HabiticaProduct.allGemTypes.contains(product) && giftedTo == null -> {
                    context.getString(R.string.gem_purchase_confirmation, product.getGemAmount(isSaleGemPurchase).toString())
                }

                else -> {
                    null
                }
            }
        return title to message
    }

    private fun displayGryphatriceConfirmationDialog(giftedTo: String? = null) {
        scope.launch(ExceptionHandler.coroutine()) {
            val application =
                (context as? HabiticaBaseApplication)
                    ?: (context.applicationContext as? HabiticaBaseApplication) ?: return@launch
            val title = context.getString(R.string.successful_purchase_generic)
            val message =
                if (giftedTo != null) {
                    context.getString(R.string.jubilant_gryphatrice_confirmation_gift)
                } else {
                    context.getString(R.string.jubilant_gryphatrice_confirmation)
                }
            application.currentActivity?.get()?.let { activity ->
                val alert = HabiticaAlertDialog(activity)
                alert.setTitle(title)
                alert.setMessage(message)
                alert.addOkButton { dialog, _ ->
                    dialog.dismiss()
                }
                alert.enqueue()
            }
        }
    }

    suspend fun updateSubscriptionPlan(purchase: Purchase?) {
        purchase?.let {
            apiClient.validateSubscription(buildValidationRequest(it))
            withContext(ioDispatcher) {
                processedPurchase()
                acknowledgePurchase(purchase)
            }
            displayConfirmationDialog(purchase)
        }
    }

    private fun loadDeferredSubscriptionSkus() {
        deferredSubscriptionSku = preferences.getString(DEFERRED_SUBSCRIPTION_SKU_KEY, null)
        upgradedSubscriptionSku = preferences.getString(UPGRADED_SUBSCRIPTION_SKU_KEY, null)
    }

    private fun addGift(
        sku: String,
        userID: String,
        username: String,
    ) {
        pendingGifts[sku] = Triple(Date(), userID, username)
        savePendingGifts()
    }

    private fun removeGift(sku: String?): Triple<Date, String, String>? {
        if (sku == null) {
            return null
        }
        val gift = pendingGifts.remove(sku) ?: return null
        savePendingGifts()
        return gift
    }

    private fun loadPendingGifts() {
        val jsonString = preferences.getString(PENDING_GIFTS_KEY, null) ?: return
        try {
            val jsonObject = JSONObject(jsonString)
            val keys = jsonObject.keys()
            while (keys.hasNext()) {
                val sku = keys.next()
                val giftJson = jsonObject.optJSONObject(sku) ?: continue
                val dateLong = giftJson.optLong("date")
                val userID = giftJson.optString("userID") ?: ""
                val username = giftJson.optString("username") ?: ""
                pendingGifts[sku] = Triple(Date(dateLong), userID, username)
            }
        } catch (_: Exception) {
        }
    }

    private fun savePendingGifts() {
        val jsonObject = JSONObject()
        pendingGifts.forEach { (sku, triple) ->
            val giftJson = JSONObject()
            giftJson.put("date", triple.first.time)
            giftJson.put("userID", triple.second)
            giftJson.put("username", triple.third)
            jsonObject.put(sku, giftJson)
        }
        val jsonString = jsonObject.toString()
        preferences.edit {
            putString(PENDING_GIFTS_KEY, jsonString)
        }
    }

    private companion object {
        const val PENDING_GIFTS_KEY = "PENDING_GIFTS_DATED"
        const val DEFERRED_SUBSCRIPTION_SKU_KEY = "DEFERRED_SUBSCRIPTION_SKU"
        const val UPGRADED_SUBSCRIPTION_SKU_KEY = "UPGRADED_SUBSCRIPTION_SKU"
    }
}

suspend fun retryUntil(
    times: Int = Int.MAX_VALUE,
    initialDelay: Long = 100, // 0.1 second
    maxDelay: Long = 1000, // 1 second
    factor: Double = 2.0,
    block: suspend () -> Boolean,
) {
    var currentDelay = initialDelay
    for (i in 0 until times) {
        if (block()) return
        if (i < times - 1) {
            delay(currentDelay.milliseconds)
            currentDelay = (currentDelay * factor).toLong().coerceAtMost(maxDelay)
        }
    }
}
