package com.habitrpg.android.habitica.helpers

import android.app.Activity
import android.content.Context
import androidx.core.content.edit
import androidx.lifecycle.MutableLiveData
import androidx.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import com.android.billingclient.api.AcknowledgePurchaseResponseListener
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeResponseListener
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesResponseListener
import com.habitrpg.android.habitica.R
import com.habitrpg.android.habitica.data.ApiClient
import com.habitrpg.android.habitica.data.UserRepository
import com.habitrpg.android.habitica.models.promotions.HabiticaPromotion
import com.habitrpg.android.habitica.models.user.Purchases
import com.habitrpg.android.habitica.models.user.SubscriptionPlan
import com.habitrpg.android.habitica.models.user.User
import com.habitrpg.android.habitica.ui.viewmodels.MainUserViewModel
import com.habitrpg.shared.habitica.models.PurchaseValidationRequest
import com.habitrpg.shared.habitica.models.PurchaseValidationResult
import com.habitrpg.shared.habitica.models.responses.ErrorResponse
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException
import java.util.Date

@OptIn(ExperimentalCoroutinesApi::class)
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
class PurchaseHandlerTest {
    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val prefs = PreferenceManager.getDefaultSharedPreferences(context)
    private val dispatcher = StandardTestDispatcher()

    private val apiClient = mockk<ApiClient>(relaxed = true)
    private val userRepository = mockk<UserRepository>(relaxed = true)
    private val userViewModel = mockk<MainUserViewModel>()
    private val configManager = mockk<AppConfigManager>(relaxed = true)
    private val crashReporter = mockk<CrashReporter>(relaxed = true)
    private val billingClient = mockk<BillingClient>(relaxed = true)

    private val user = User().apply { id = "user-1" }

    /** What Play reports as owned when the handler queries purchases. */
    private var ownedPurchases = listOf<Purchase>()
    private var queryResponseCode = BillingResponseCode.OK

    /** Response codes for consecutive consume/acknowledge calls; OK once a list runs out. */
    private val consumeCodes = ArrayDeque<Int>()
    private val acknowledgeCodes = ArrayDeque<Int>()

    @Before
    fun setUp() {
        hiltRule.inject()
        Dispatchers.setMain(dispatcher)
        prefs.edit { clear() }

        every { userViewModel.user } returns MutableLiveData(user)
        every { userViewModel.userID } returns "user-1"
        every { userViewModel.userRepository } returns userRepository
        coEvery { userRepository.retrieveUser(any(), any(), any()) } returns null
        coEvery { apiClient.validatePurchase(any()) } returns PurchaseValidationResult()
        every { configManager.activePromo() } returns null

        every { billingClient.isReady } returns true
        every { billingClient.connectionState } returns BillingClient.ConnectionState.CONNECTED
        every { billingClient.launchBillingFlow(any(), any()) } returns result(BillingResponseCode.OK)
        every { billingClient.queryPurchasesAsync(any(), any()) } answers {
            secondArg<PurchasesResponseListener>().onQueryPurchasesResponse(result(queryResponseCode), ownedPurchases.toMutableList())
        }
        every { billingClient.consumeAsync(any(), any()) } answers {
            secondArg<ConsumeResponseListener>().onConsumeResponse(
                result(consumeCodes.removeFirstOrNull() ?: BillingResponseCode.OK),
                "token",
            )
        }
        every { billingClient.acknowledgePurchase(any(), any()) } answers {
            secondArg<AcknowledgePurchaseResponseListener>().onAcknowledgePurchaseResponse(
                result(acknowledgeCodes.removeFirstOrNull() ?: BillingResponseCode.OK),
            )
        }
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun newHandler() =
        PurchaseHandler(
            context,
            apiClient,
            userViewModel,
            configManager,
            crashReporter,
            billingClientFactory = { billingClient },
            ioDispatcher = dispatcher,
        )

    private fun result(code: Int) = BillingResult.newBuilder().setResponseCode(code).build()

    private fun purchase(
        product: HabiticaProduct,
        orderId: String? = "GPA.1",
        token: String = "token-1",
        pending: Boolean = false,
        acknowledged: Boolean = false,
        autoRenewing: Boolean = false,
        time: Long = System.currentTimeMillis(),
    ): Purchase {
        val json =
            JSONObject()
                .put("packageName", "com.habitrpg.android.habitica")
                .put("productId", product.sku)
                .put("purchaseTime", time)
                .put("purchaseState", if (pending) 4 else 0)
                .put("purchaseToken", token)
                .put("acknowledged", acknowledged)
                .put("autoRenewing", autoRenewing)
        orderId?.let { json.put("orderId", it) }
        return Purchase(json.toString(), "signature")
    }

    private fun deliver(
        vararg purchases: Purchase,
        handler: PurchaseHandler,
    ) {
        handler.onPurchasesUpdated(result(BillingResponseCode.OK), purchases.toMutableList())
        dispatcher.scheduler.advanceUntilIdle()
    }

    private fun seedGift(
        product: HabiticaProduct,
        recipientID: String,
        date: Long,
    ) = prefs.edit {
        putString(
            "PENDING_GIFTS_DATED",
            JSONObject()
                .put(product.sku, JSONObject().put("date", date).put("userID", recipientID).put("username", "friend"))
                .toString(),
        )
    }

    private fun storedGifts() = prefs.getString("PENDING_GIFTS_DATED", null) ?: ""

    private fun httpError(code: Int) = HttpException(Response.error<Any>(code, "".toResponseBody()))

    private fun receiptAlreadyUsed() {
        every { apiClient.getErrorResponse(any()) } returns ErrorResponse().apply { message = "RECEIPT_ALREADY_USED" }
    }

    private fun activePlan(
        customerId: String,
        terminated: Boolean = false,
    ) {
        user.purchased =
            Purchases().apply {
                plan =
                    SubscriptionPlan().apply {
                        this.customerId = customerId
                        dateTerminated = if (terminated) Date(System.currentTimeMillis() + 86_400_000) else null
                    }
            }
    }

    private fun productDetails(product: HabiticaProduct): ProductDetails {
        val isSub = product in HabiticaProduct.allSubscriptionTypes
        val json =
            JSONObject()
                .put("productId", product.sku)
                .put("type", if (isSub) "subs" else "inapp")
                .put("title", "title")
                .put("name", "name")
                .put("description", "description")
        if (isSub) {
            json.put(
                "subscriptionOfferDetails",
                org.json.JSONArray().put(
                    JSONObject()
                        .put("basePlanId", "base")
                        .put("offerIdToken", "offer-token")
                        .put("offerTags", org.json.JSONArray())
                        .put(
                            "pricingPhases",
                            org.json.JSONArray().put(
                                JSONObject()
                                    .put("formattedPrice", "$1")
                                    .put("priceAmountMicros", 1_000_000)
                                    .put("priceCurrencyCode", "USD")
                                    .put("billingPeriod", "P1M")
                                    .put("billingCycleCount", 0)
                                    .put("recurrenceMode", 1),
                            ),
                        ),
                ),
            )
        } else {
            json.put(
                "oneTimePurchaseOfferDetails",
                JSONObject().put("priceAmountMicros", 1_000_000).put("priceCurrencyCode", "USD").put("formattedPrice", "$1"),
            )
        }
        return ProductDetails::class.java
            .getDeclaredConstructor(String::class.java)
            .apply { isAccessible = true }
            .newInstance(json.toString())
    }

    // Gems

    @Test
    fun gemPurchaseIsValidatedThenConsumed() {
        val handler = newHandler()
        val gems = purchase(HabiticaProduct.PURCHASE_21_GEMS)
        val request = slot<PurchaseValidationRequest>()

        deliver(gems, handler = handler)

        coVerify(exactly = 1) { apiClient.validatePurchase(capture(request)) }
        request.captured.sku shouldBe HabiticaProduct.PURCHASE_21_GEMS.sku
        request.captured.transaction?.receipt shouldBe gems.originalJson
        request.captured.transaction?.signature shouldBe "signature"
        request.captured.gift.shouldBeNull()
        verify(exactly = 1) { billingClient.consumeAsync(any(), any()) }
        coVerify { userRepository.retrieveUser(false, true) }
        verify(exactly = 0) { crashReporter.logException(any()) }
    }

    @Test
    fun pendingPurchaseIsNotValidatedYet() {
        deliver(purchase(HabiticaProduct.PURCHASE_4_GEMS, pending = true), handler = newHandler())

        coVerify(exactly = 0) { apiClient.validatePurchase(any()) }
        verify(exactly = 0) { billingClient.consumeAsync(any(), any()) }
    }

    @Test
    fun purchaseWithoutOrderIdIsIgnored() {
        deliver(purchase(HabiticaProduct.PURCHASE_4_GEMS, orderId = null), handler = newHandler())

        coVerify(exactly = 0) { apiClient.validatePurchase(any()) }
    }

    @Test
    fun unknownProductIsIgnored() {
        val handler = newHandler()
        val json = JSONObject().put("orderId", "GPA.9").put("productId", "some.other.sku").put("purchaseState", 0)

        deliver(Purchase(json.toString(), "signature"), handler = handler)

        coVerify(exactly = 0) { apiClient.validatePurchase(any()) }
        coVerify(exactly = 0) { apiClient.validateSubscription(any()) }
    }

    @Test
    fun samePurchaseDeliveredTwiceIsValidatedOnce() {
        val handler = newHandler()
        val gems = purchase(HabiticaProduct.PURCHASE_4_GEMS)

        deliver(gems, handler = handler)
        deliver(gems, handler = handler)

        coVerify(exactly = 1) { apiClient.validatePurchase(any()) }
    }

    @Test
    fun failedValidationIsReportedAndRetriedOnTheNextDelivery() {
        val handler = newHandler()
        val gems = purchase(HabiticaProduct.PURCHASE_4_GEMS)
        coEvery { apiClient.validatePurchase(any()) } throws IOException("offline")

        deliver(gems, handler = handler)

        verify(exactly = 0) { billingClient.consumeAsync(any(), any()) }
        verify(exactly = 1) { crashReporter.logException(any()) }

        coEvery { apiClient.validatePurchase(any()) } returns PurchaseValidationResult()
        deliver(gems, handler = handler)

        coVerify(exactly = 2) { apiClient.validatePurchase(any()) }
        verify(exactly = 1) { billingClient.consumeAsync(any(), any()) }
    }

    @Test
    fun receiptAlreadyUsedConsumesTheGemPurchaseWithoutReportingAnError() {
        val handler = newHandler()
        receiptAlreadyUsed()
        coEvery { apiClient.validatePurchase(any()) } throws httpError(401)

        deliver(purchase(HabiticaProduct.PURCHASE_4_GEMS), handler = handler)

        coVerify(exactly = 1) { apiClient.validatePurchase(any()) }
        verify(exactly = 1) { billingClient.consumeAsync(any(), any()) }
        coVerify { userRepository.retrieveUser(false, true) }
        verify(exactly = 0) { crashReporter.logException(any()) }
    }

    @Test
    fun otherUnauthorizedErrorsAreReportedAndNotConsumed() {
        val handler = newHandler()
        every { apiClient.getErrorResponse(any()) } returns ErrorResponse().apply { message = "INVALID_RECEIPT" }
        coEvery { apiClient.validatePurchase(any()) } throws httpError(401)

        deliver(purchase(HabiticaProduct.PURCHASE_4_GEMS), handler = handler)

        verify(exactly = 0) { billingClient.consumeAsync(any(), any()) }
        verify(exactly = 1) { crashReporter.logException(any()) }
    }

    @Test
    fun serverErrorIsReportedAndNotConsumed() {
        val handler = newHandler()
        coEvery { apiClient.validatePurchase(any()) } throws httpError(500)

        deliver(purchase(HabiticaProduct.PURCHASE_4_GEMS), handler = handler)

        verify(exactly = 0) { billingClient.consumeAsync(any(), any()) }
        verify(exactly = 0) { apiClient.getErrorResponse(any()) }
        verify(exactly = 1) { crashReporter.logException(any()) }
    }

    @Test
    fun consumeIsRetriedAfterABriefFailure() {
        val handler = newHandler()
        consumeCodes.addAll(listOf(BillingResponseCode.SERVICE_UNAVAILABLE, BillingResponseCode.ERROR))

        deliver(purchase(HabiticaProduct.PURCHASE_4_GEMS), handler = handler)

        verify(exactly = 3) { billingClient.consumeAsync(any(), any()) }
        verify(exactly = 0) { crashReporter.logException(any()) }
    }

    @Test
    fun consumeGivesUpAfterFourRetriesAndAllowsTheNextDeliveryToTryAgain() {
        val handler = newHandler()
        val gems = purchase(HabiticaProduct.PURCHASE_4_GEMS)
        consumeCodes.addAll(List(5) { BillingResponseCode.ERROR })

        deliver(gems, handler = handler)

        verify(exactly = 5) { billingClient.consumeAsync(any(), any()) }
        verify(exactly = 1) { crashReporter.logException(any()) }

        deliver(gems, handler = handler)
        coVerify(exactly = 2) { apiClient.validatePurchase(any()) }
    }

    @Test
    fun gryphatriceIsValidatedAndConsumed() {
        deliver(purchase(HabiticaProduct.JUBILANT_GRYPHATRICE), handler = newHandler())

        coVerify(exactly = 1) { apiClient.validatePurchase(any()) }
        verify(exactly = 1) { billingClient.consumeAsync(any(), any()) }
    }

    // Subscriptions

    @Test
    fun subscriptionIsValidatedAndAcknowledgedButNotConsumed() {
        deliver(purchase(HabiticaProduct.SUBSCRIPTION_3_MONTH, autoRenewing = true), handler = newHandler())

        coVerify(exactly = 1) { apiClient.validateSubscription(any()) }
        verify(exactly = 1) { billingClient.acknowledgePurchase(any(), any()) }
        verify(exactly = 0) { billingClient.consumeAsync(any(), any()) }
        coVerify(exactly = 0) { apiClient.validatePurchase(any()) }
    }

    @Test
    fun acknowledgeGivesUpSilentlyAfterFourAttempts() {
        acknowledgeCodes.addAll(List(10) { BillingResponseCode.ERROR })

        deliver(purchase(HabiticaProduct.SUBSCRIPTION_1_MONTH), handler = newHandler())

        verify(exactly = 4) { billingClient.acknowledgePurchase(any(), any()) }
        verify(exactly = 0) { crashReporter.logException(any()) }
    }

    @Test
    fun receiptAlreadyUsedAcknowledgesAnUnacknowledgedSubscription() {
        val handler = newHandler()
        receiptAlreadyUsed()
        coEvery { apiClient.validateSubscription(any()) } throws httpError(401)

        deliver(purchase(HabiticaProduct.SUBSCRIPTION_1_MONTH), handler = handler)

        verify(exactly = 1) { billingClient.acknowledgePurchase(any(), any()) }
        verify(exactly = 0) { billingClient.consumeAsync(any(), any()) }
        verify(exactly = 0) { crashReporter.logException(any()) }
    }

    @Test
    fun receiptAlreadyUsedLeavesAnAcknowledgedSubscriptionAlone() {
        val handler = newHandler()
        receiptAlreadyUsed()
        coEvery { apiClient.validateSubscription(any()) } throws httpError(401)

        deliver(purchase(HabiticaProduct.SUBSCRIPTION_1_MONTH, acknowledged = true), handler = handler)

        verify(exactly = 0) { billingClient.acknowledgePurchase(any(), any()) }
        verify(exactly = 0) { billingClient.consumeAsync(any(), any()) }
    }

    @Test
    fun noRenewSubscriptionIsValidatedAndConsumed() {
        deliver(purchase(HabiticaProduct.SUBSCRIPTION_6_MONTH_NORENEW), handler = newHandler())

        coVerify(exactly = 1) { apiClient.validateNoRenewSubscription(any()) }
        verify(exactly = 1) { billingClient.consumeAsync(any(), any()) }
        verify(exactly = 0) { billingClient.acknowledgePurchase(any(), any()) }
    }

    @Test
    fun purchaseBehindTheActivePlanIsNotValidatedAgain() {
        activePlan(customerId = "token-1")

        deliver(purchase(HabiticaProduct.SUBSCRIPTION_1_MONTH, acknowledged = true, autoRenewing = true), handler = newHandler())

        coVerify(exactly = 0) { apiClient.validateSubscription(any()) }
        verify(exactly = 0) { billingClient.acknowledgePurchase(any(), any()) }
    }

    @Test
    fun purchaseBehindTheActivePlanIsAcknowledgedIfItWasNot() {
        activePlan(customerId = "token-1")

        deliver(purchase(HabiticaProduct.SUBSCRIPTION_1_MONTH, autoRenewing = true), handler = newHandler())

        coVerify(exactly = 0) { apiClient.validateSubscription(any()) }
        verify(exactly = 1) { billingClient.acknowledgePurchase(any(), any()) }
    }

    @Test
    fun cancelledPlanThatRenewsAgainIsReactivatedOnce() {
        val handler = newHandler()
        activePlan(customerId = "token-1", terminated = true)
        val sub = purchase(HabiticaProduct.SUBSCRIPTION_1_MONTH, acknowledged = true, autoRenewing = true)

        deliver(sub, handler = handler)
        deliver(sub, handler = handler)

        coVerify(exactly = 1) { apiClient.validateSubscription(any()) }
        coVerify { userRepository.retrieveUser(false, true) }
    }

    @Test
    fun failedReactivationIsTriedAgainOnTheNextDelivery() {
        val handler = newHandler()
        activePlan(customerId = "token-1", terminated = true)
        coEvery { apiClient.validateSubscription(any()) } throws IOException("offline")
        val sub = purchase(HabiticaProduct.SUBSCRIPTION_1_MONTH, acknowledged = true, autoRenewing = true)

        deliver(sub, handler = handler)
        deliver(sub, handler = handler)

        coVerify(exactly = 2) { apiClient.validateSubscription(any()) }
        verify(exactly = 2) { crashReporter.logException(any()) }
    }

    @Test
    fun cancelledPlanThatDoesNotRenewIsNotReactivated() {
        activePlan(customerId = "token-1", terminated = true)

        deliver(purchase(HabiticaProduct.SUBSCRIPTION_1_MONTH, acknowledged = true), handler = newHandler())

        coVerify(exactly = 0) { apiClient.validateSubscription(any()) }
    }

    @Test
    fun subscriptionWithAnotherTokenThanThePlanIsValidated() {
        activePlan(customerId = "old-token")

        deliver(purchase(HabiticaProduct.SUBSCRIPTION_12_MONTH, autoRenewing = true), handler = newHandler())

        coVerify(exactly = 1) { apiClient.validateSubscription(any()) }
    }

    @Test
    fun storedDowngradeIsSentWithTheSubscriptionValidation() {
        prefs.edit { putString("DEFERRED_SUBSCRIPTION_SKU", HabiticaProduct.SUBSCRIPTION_1_MONTH.sku) }
        val request = slot<PurchaseValidationRequest>()

        deliver(purchase(HabiticaProduct.SUBSCRIPTION_12_MONTH, autoRenewing = true), handler = newHandler())

        coVerify { apiClient.validateSubscription(capture(request)) }
        request.captured.deferredSku shouldBe HabiticaProduct.SUBSCRIPTION_1_MONTH.sku
    }

    // Gifts

    @Test
    fun recentGiftIsAttachedAndClearedAfterSuccess() {
        seedGift(HabiticaProduct.PURCHASE_42_GEMS, "friend-id", System.currentTimeMillis())
        val request = slot<PurchaseValidationRequest>()

        deliver(purchase(HabiticaProduct.PURCHASE_42_GEMS), handler = newHandler())

        coVerify { apiClient.validatePurchase(capture(request)) }
        request.captured.gift?.uuid shouldBe "friend-id"
        storedGifts() shouldNotContain HabiticaProduct.PURCHASE_42_GEMS.sku
    }

    @Test
    fun giftOlderThanFiveMinutesIsDroppedAndNotSent() {
        val now = System.currentTimeMillis()
        seedGift(HabiticaProduct.PURCHASE_42_GEMS, "friend-id", now - 6 * 60_000)
        val request = slot<PurchaseValidationRequest>()

        deliver(purchase(HabiticaProduct.PURCHASE_42_GEMS, time = now), handler = newHandler())

        coVerify { apiClient.validatePurchase(capture(request)) }
        request.captured.gift.shouldBeNull()
        storedGifts() shouldNotContain HabiticaProduct.PURCHASE_42_GEMS.sku
    }

    @Test
    fun giftForAnotherProductIsKept() {
        seedGift(HabiticaProduct.PURCHASE_84_GEMS, "friend-id", System.currentTimeMillis())
        val request = slot<PurchaseValidationRequest>()

        deliver(purchase(HabiticaProduct.PURCHASE_4_GEMS), handler = newHandler())

        coVerify { apiClient.validatePurchase(capture(request)) }
        request.captured.gift.shouldBeNull()
        storedGifts() shouldContain HabiticaProduct.PURCHASE_84_GEMS.sku
    }

    @Test
    fun giftIsKeptWhenValidationFailsSoARetryStillSendsIt() {
        seedGift(HabiticaProduct.PURCHASE_4_GEMS, "friend-id", System.currentTimeMillis())
        val handler = newHandler()
        coEvery { apiClient.validatePurchase(any()) } throws IOException("offline")
        val gems = purchase(HabiticaProduct.PURCHASE_4_GEMS)

        deliver(gems, handler = handler)
        storedGifts() shouldContain HabiticaProduct.PURCHASE_4_GEMS.sku

        val request = slot<PurchaseValidationRequest>()
        coEvery { apiClient.validatePurchase(capture(request)) } returns PurchaseValidationResult()
        deliver(gems, handler = handler)
        request.captured.gift?.uuid shouldBe "friend-id"
        storedGifts() shouldNotContain HabiticaProduct.PURCHASE_4_GEMS.sku
    }

    @Test
    fun brokenStoredGiftsAreIgnored() {
        prefs.edit { putString("PENDING_GIFTS_DATED", "not json") }
        val request = slot<PurchaseValidationRequest>()

        deliver(purchase(HabiticaProduct.PURCHASE_4_GEMS), handler = newHandler())

        coVerify { apiClient.validatePurchase(capture(request)) }
        request.captured.gift.shouldBeNull()
    }

    @Test
    fun startingAGiftPurchaseStoresTheRecipient() =
        runTest(dispatcher) {
            newHandler().purchase(mockk<Activity>(), productDetails(HabiticaProduct.PURCHASE_21_GEMS), "friend-id", "friend")

            storedGifts() shouldContain "friend-id"
            verify(exactly = 1) { billingClient.launchBillingFlow(any(), any()) }
        }

    @Test
    fun cancelledGiftPurchaseForgetsTheRecipient() =
        runTest(dispatcher) {
            val handler = newHandler()
            handler.purchase(mockk<Activity>(), productDetails(HabiticaProduct.PURCHASE_21_GEMS), "friend-id", "friend")

            handler.onPurchasesUpdated(result(BillingResponseCode.USER_CANCELED), null)

            storedGifts() shouldNotContain "friend-id"
        }

    @Test
    fun buyingForYourselfClearsAnEarlierGiftForThatProduct() =
        runTest(dispatcher) {
            seedGift(HabiticaProduct.PURCHASE_21_GEMS, "friend-id", System.currentTimeMillis())

            newHandler().purchase(mockk<Activity>(), productDetails(HabiticaProduct.PURCHASE_21_GEMS))

            storedGifts() shouldNotContain "friend-id"
        }

    // Changing an existing subscription

    @Test
    fun longerSubscriptionIsAnUpgrade() =
        runTest(dispatcher) {
            ownedPurchases = listOf(purchase(HabiticaProduct.SUBSCRIPTION_1_MONTH, acknowledged = true, autoRenewing = true))

            newHandler().purchase(mockk<Activity>(), productDetails(HabiticaProduct.SUBSCRIPTION_12_MONTH))

            prefs.getString("UPGRADED_SUBSCRIPTION_SKU", null) shouldBe HabiticaProduct.SUBSCRIPTION_12_MONTH.sku
            prefs.getString("DEFERRED_SUBSCRIPTION_SKU", null).shouldBeNull()
        }

    @Test
    fun shorterSubscriptionIsADeferredDowngrade() =
        runTest(dispatcher) {
            ownedPurchases = listOf(purchase(HabiticaProduct.SUBSCRIPTION_12_MONTH, acknowledged = true, autoRenewing = true))

            newHandler().purchase(mockk<Activity>(), productDetails(HabiticaProduct.SUBSCRIPTION_3_MONTH))

            prefs.getString("DEFERRED_SUBSCRIPTION_SKU", null) shouldBe HabiticaProduct.SUBSCRIPTION_3_MONTH.sku
            prefs.getString("UPGRADED_SUBSCRIPTION_SKU", null).shouldBeNull()
        }

    @Test
    fun sameLengthSubscriptionIsTreatedAsADowngrade() =
        runTest(dispatcher) {
            ownedPurchases = listOf(purchase(HabiticaProduct.SUBSCRIPTION_3_MONTH, acknowledged = true, autoRenewing = true))

            newHandler().purchase(mockk<Activity>(), productDetails(HabiticaProduct.SUBSCRIPTION_3_MONTH))

            prefs.getString("DEFERRED_SUBSCRIPTION_SKU", null) shouldBe HabiticaProduct.SUBSCRIPTION_3_MONTH.sku
        }

    @Test
    fun subscriptionThatNoLongerRenewsIsNotReplaced() =
        runTest(dispatcher) {
            ownedPurchases = listOf(purchase(HabiticaProduct.SUBSCRIPTION_1_MONTH, acknowledged = true))

            newHandler().purchase(mockk<Activity>(), productDetails(HabiticaProduct.SUBSCRIPTION_12_MONTH))

            prefs.getString("UPGRADED_SUBSCRIPTION_SKU", null).shouldBeNull()
            prefs.getString("DEFERRED_SUBSCRIPTION_SKU", null).shouldBeNull()
        }

    @Test
    fun newSubscriptionPurchaseClearsAnOldDowngradeMarker() =
        runTest(dispatcher) {
            prefs.edit { putString("DEFERRED_SUBSCRIPTION_SKU", HabiticaProduct.SUBSCRIPTION_1_MONTH.sku) }

            newHandler().purchase(mockk<Activity>(), productDetails(HabiticaProduct.SUBSCRIPTION_12_MONTH))

            prefs.getString("DEFERRED_SUBSCRIPTION_SKU", null).shouldBeNull()
        }

    // Looking up the current subscription

    @Test
    fun currentSubscriptionPrefersOneThatRenews() =
        runTest(dispatcher) {
            val renewing =
                purchase(HabiticaProduct.SUBSCRIPTION_1_MONTH, token = "renewing", acknowledged = true, autoRenewing = true, time = 1_000)
            val newerEnded = purchase(HabiticaProduct.SUBSCRIPTION_3_MONTH, token = "ended", acknowledged = true, time = 2_000)
            ownedPurchases = listOf(newerEnded, renewing)

            newHandler().checkForSubscription()?.purchaseToken shouldBe "renewing"
        }

    @Test
    fun currentSubscriptionFallsBackToTheNewest() =
        runTest(dispatcher) {
            ownedPurchases =
                listOf(
                    purchase(HabiticaProduct.SUBSCRIPTION_1_MONTH, token = "old", acknowledged = true, time = 1_000),
                    purchase(HabiticaProduct.SUBSCRIPTION_3_MONTH, token = "new", acknowledged = true, time = 2_000),
                )

            newHandler().checkForSubscription()?.purchaseToken shouldBe "new"
        }

    @Test
    fun currentSubscriptionSkipsUnacknowledgedUnlessAsked() =
        runTest(dispatcher) {
            ownedPurchases = listOf(purchase(HabiticaProduct.SUBSCRIPTION_1_MONTH, autoRenewing = true))
            val handler = newHandler()

            handler.checkForSubscription().shouldBeNull()
            handler.checkForSubscription(onlyAcknowledged = false).shouldNotBeNull()
        }

    @Test
    fun currentSubscriptionLookupFailsWhenPlayFails() =
        runTest(dispatcher) {
            queryResponseCode = BillingResponseCode.SERVICE_UNAVAILABLE

            shouldThrow<Exception> { newHandler().checkForSubscription() }
        }

    @Test
    fun alreadyOwnedQueriesAndProcessesTheOwnedPurchases() {
        val handler = newHandler()
        ownedPurchases = listOf(purchase(HabiticaProduct.PURCHASE_4_GEMS))

        handler.onPurchasesUpdated(result(BillingResponseCode.ITEM_ALREADY_OWNED), null)
        dispatcher.scheduler.advanceUntilIdle()

        coVerify(exactly = 1) { apiClient.validatePurchase(any()) }
    }

    @Test
    fun unexpectedBillingErrorIsReported() {
        newHandler().onPurchasesUpdated(result(BillingResponseCode.DEVELOPER_ERROR), null)

        verify(exactly = 1) { crashReporter.logException(any()) }
    }

    @Test
    fun cancelledOrDisconnectedFlowIsNotReported() {
        val handler = newHandler()
        handler.onPurchasesUpdated(result(BillingResponseCode.USER_CANCELED), null)
        handler.onPurchasesUpdated(result(BillingResponseCode.SERVICE_DISCONNECTED), null)

        verify(exactly = 0) { crashReporter.logException(any()) }
    }

    // Cancelling

    @Test
    fun cancelSubscriptionRefreshesTheUser() =
        runTest(dispatcher) {
            newHandler().cancelSubscription()

            coVerify(exactly = 1) { apiClient.cancelSubscription() }
            coVerify { userRepository.retrieveUser(false, true) }
        }

    @Test
    fun failedCancellationCanBeTriedAgain() =
        runTest(dispatcher) {
            val handler = newHandler()
            coEvery { apiClient.cancelSubscription() } throws IOException("offline")

            shouldThrow<IOException> { handler.cancelSubscription() }
            shouldThrow<IOException> { handler.cancelSubscription() }

            coVerify(exactly = 2) { apiClient.cancelSubscription() }
        }

    // Confirmation text

    private fun text(
        product: HabiticaProduct,
        giftedToID: String? = null,
        giftedTo: String? = null,
        handler: PurchaseHandler = newHandler(),
    ) = handler.confirmationText(product.sku, giftedToID, giftedTo)

    @Test
    fun gemConfirmation() {
        text(HabiticaProduct.PURCHASE_21_GEMS) shouldBe
            (context.getString(R.string.successful_purchase_generic) to context.getString(R.string.gem_purchase_confirmation, "21"))
    }

    @Test
    fun giftedGemConfirmation() {
        text(HabiticaProduct.PURCHASE_42_GEMS, "friend-id", "friend") shouldBe
            (
                context.getString(R.string.gift_confirmation_title) to
                    context.getString(R.string.gift_confirmation_text_gems_new, "friend", "42")
            )
    }

    @Test
    fun oneMonthSubscriptionConfirmation() {
        text(HabiticaProduct.SUBSCRIPTION_1_MONTH)?.second shouldBe context.getString(R.string.subscription_confirmation)
    }

    @Test
    fun multiMonthSubscriptionConfirmation() {
        text(HabiticaProduct.SUBSCRIPTION_6_MONTH)?.second shouldBe context.getString(R.string.subscription_confirmation_multiple, "6")
    }

    @Test
    fun downgradeConfirmationIsShownOnceAndClearsTheMarker() {
        prefs.edit { putString("DEFERRED_SUBSCRIPTION_SKU", HabiticaProduct.SUBSCRIPTION_1_MONTH.sku) }
        val handler = newHandler()

        text(HabiticaProduct.SUBSCRIPTION_1_MONTH, handler = handler)?.second shouldBe
            context.getString(R.string.subscription_downgraded_confirmation)
        prefs.getString("DEFERRED_SUBSCRIPTION_SKU", null).shouldBeNull()
        text(HabiticaProduct.SUBSCRIPTION_1_MONTH, handler = handler)?.second shouldBe context.getString(R.string.subscription_confirmation)
    }

    @Test
    fun upgradeConfirmationIsShownOnceAndClearsTheMarker() {
        prefs.edit { putString("UPGRADED_SUBSCRIPTION_SKU", HabiticaProduct.SUBSCRIPTION_12_MONTH.sku) }
        val handler = newHandler()

        text(HabiticaProduct.SUBSCRIPTION_12_MONTH, handler = handler)?.second shouldBe
            context.getString(R.string.subscription_upgraded_confirmation)
        prefs.getString("UPGRADED_SUBSCRIPTION_SKU", null).shouldBeNull()
    }

    @Test
    fun giftedSubscriptionConfirmation() {
        text(HabiticaProduct.SUBSCRIPTION_3_MONTH_NORENEW, "friend-id", "friend") shouldBe
            (context.getString(R.string.gift_confirmation_title) to context.getString(R.string.gift_confirmation_text_sub, "friend", "3"))
    }

    @Test
    fun giftedSubscriptionDuringGiftOneGetOneMentionsThePromo() {
        every { configManager.activePromo() } returns mockk<HabiticaPromotion> { every { identifier } returns "g1g1" }

        text(HabiticaProduct.SUBSCRIPTION_3_MONTH_NORENEW, "friend-id", "friend")?.second shouldBe
            context.getString(R.string.gift_confirmation_text_sub_g1g1, "friend", "3")
    }

    @Test
    fun giftOneGetOneTextIsNotUsedWhenGiftingYourself() {
        every { configManager.activePromo() } returns mockk<HabiticaPromotion> { every { identifier } returns "g1g1" }

        text(HabiticaProduct.SUBSCRIPTION_3_MONTH_NORENEW, "user-1", "me")?.second shouldBe
            context.getString(R.string.gift_confirmation_text_sub, "me", "3")
    }

    @Test
    fun gryphatriceHasNoGenericMessage() {
        text(HabiticaProduct.JUBILANT_GRYPHATRICE) shouldBe (context.getString(R.string.successful_purchase_generic) to null)
    }

    @Test
    fun unknownProductHasNoConfirmation() {
        newHandler().confirmationText("some.other.sku").shouldBeNull()
    }

    // retryUntil

    @Test
    fun retryUntilStopsOnceTheConditionHolds() =
        runTest {
            var calls = 0
            retryUntil { ++calls == 3 }
            calls shouldBe 3
        }

    @Test
    fun retryUntilGivesUpAfterTheGivenTimes() =
        runTest {
            var calls = 0
            retryUntil(times = 4) {
                calls++
                false
            }
            calls shouldBe 4
        }
}
