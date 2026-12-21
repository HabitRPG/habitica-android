package com.habitrpg.android.habitica.data.implementation

import android.content.Context
import com.habitrpg.android.habitica.BuildConfig
import com.habitrpg.android.habitica.HabiticaBaseApplication
import com.habitrpg.android.habitica.R
import com.habitrpg.android.habitica.api.ApiService
import com.habitrpg.android.habitica.data.ApiClient
import com.habitrpg.android.habitica.helpers.AppConfigManager
import com.habitrpg.android.habitica.helpers.ClientConfigKey
import com.habitrpg.android.habitica.helpers.CrashReporter
import com.habitrpg.android.habitica.helpers.NotificationsManager
import com.habitrpg.android.habitica.models.Achievement
import com.habitrpg.android.habitica.models.ContentResult
import com.habitrpg.android.habitica.models.LeaveChallengeBody
import com.habitrpg.android.habitica.models.Tag
import com.habitrpg.android.habitica.models.TeamPlan
import com.habitrpg.android.habitica.models.WorldState
import com.habitrpg.android.habitica.models.inventory.Equipment
import com.habitrpg.android.habitica.models.inventory.Quest
import com.habitrpg.android.habitica.models.invitations.InviteResponse
import com.habitrpg.android.habitica.models.members.Member
import com.habitrpg.android.habitica.models.responses.BulkTaskScoringData
import com.habitrpg.android.habitica.models.responses.BuyResponse
import com.habitrpg.android.habitica.models.responses.PostChatMessageResult
import com.habitrpg.android.habitica.models.responses.SkillResponse
import com.habitrpg.android.habitica.models.responses.UnlockResponse
import com.habitrpg.android.habitica.models.shops.Shop
import com.habitrpg.android.habitica.models.shops.ShopItem
import com.habitrpg.android.habitica.models.social.Challenge
import com.habitrpg.android.habitica.models.social.ChatMessage
import com.habitrpg.android.habitica.models.social.FindUsernameResult
import com.habitrpg.android.habitica.models.social.Group
import com.habitrpg.android.habitica.models.social.InboxConversation
import com.habitrpg.android.habitica.models.tasks.Task
import com.habitrpg.android.habitica.models.tasks.TaskList
import com.habitrpg.android.habitica.models.user.Items
import com.habitrpg.android.habitica.models.user.Stats
import com.habitrpg.android.habitica.models.user.User
import com.habitrpg.common.habitica.api.HostConfig
import com.habitrpg.common.habitica.api.Server
import com.habitrpg.shared.habitica.models.HabitResponse
import com.habitrpg.shared.habitica.models.PurchaseValidationRequest
import com.habitrpg.shared.habitica.models.PurchaseValidationResult
import com.habitrpg.shared.habitica.models.auth.UserAuth
import com.habitrpg.shared.habitica.models.auth.UserAuthResponse
import com.habitrpg.shared.habitica.models.auth.UserAuthSocial
import com.habitrpg.shared.habitica.models.auth.UserAuthSocialTokens
import com.habitrpg.shared.habitica.models.responses.ErrorResponse
import com.habitrpg.shared.habitica.models.responses.FeedResponse
import com.habitrpg.shared.habitica.models.responses.TaskDirectionData
import com.habitrpg.shared.habitica.models.responses.VerifyEmailResponse
import com.habitrpg.shared.habitica.models.responses.VerifyUsernameResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Cache
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Converter
import retrofit2.HttpException
import retrofit2.Response
import retrofit2.Retrofit
import java.io.File
import java.io.IOException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.GregorianCalendar
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Provider
import javax.net.ssl.SSLException

class ApiClientImpl(
    private val converter: Converter.Factory,
    override val hostConfig: HostConfig,
    private val notificationsManager: NotificationsManager,
    private val context: Context,
    private val crashReporter: CrashReporter,
    private val appConfigManager: Provider<AppConfigManager>,
) : ApiClient {
    private lateinit var retrofitAdapter: Retrofit

    private lateinit var apiService: ApiService

    private fun <T> processResponse(response: Response<HabitResponse<T>>): T? {
        val habitResponse = response.body()
        if (habitResponse == null && response.errorBody() != null) {
            throw HttpException(response)
        }
        habitResponse?.statusCode = response.code()
        habitResponse?.notifications?.let {
            notificationsManager.setNotifications(it)
        }
        habitResponse?.clientConfigV?.let { appConfigManager.get().onServerConfigVersion(it) }
        return habitResponse?.data
    }

    private suspend fun <T> process(apiCall: suspend () -> Response<HabitResponse<T>>): T? {
        try {
            return processResponse(apiCall())
        } catch (throwable: Throwable) {
            if (throwable is CancellationException) throw throwable
            accept(throwable)
        }
        return null
    }

    private suspend fun <T> processWithIfSuccess(apiCall: suspend () -> Response<HabitResponse<T>>): Boolean {
        try {
            processResponse(apiCall())
            return true
        } catch (throwable: Throwable) {
            if (throwable is CancellationException) throw throwable
            accept(throwable)
            return false
        }
    }

    override var languageCode: String? = null
    private val isLoggingOut = AtomicBoolean(false)
    private var lastAPICallURL: String? = null

    init {
        buildRetrofit()
    }

    private fun buildRetrofit() {
        val logging = HttpLoggingInterceptor()
        if (BuildConfig.DEBUG) {
            logging.level = HttpLoggingInterceptor.Level.BODY
        }

        val userAgent = System.getProperty("http.agent")

        val calendar = GregorianCalendar()
        val timeZone = calendar.timeZone
        val timezoneOffset =
            -TimeUnit.MINUTES.convert(
                timeZone.getOffset(calendar.timeInMillis).toLong(),
                TimeUnit.MILLISECONDS,
            )

        val cacheSize: Long = 10 * 1024 * 1024 // 10 MB

        val cache = Cache(File(context.cacheDir, "http_cache"), cacheSize)

        val client =
            OkHttpClient
                .Builder()
                .cache(cache)
                .addNetworkInterceptor { chain ->
                    val original = chain.request()
                    var builder: Request.Builder = original.newBuilder()
                    // Widgets, receivers and the wear service can call before the stored key is decrypted
                    if (!hostConfig.isInitialized) runBlocking { hostConfig.awaitReady() }
                    if (this.hostConfig.hasAuthentication()) {
                        builder =
                            builder
                                .header("x-api-key", this.hostConfig.apiKey)
                                .header("x-api-user", this.hostConfig.userID)
                    }
                    builder =
                        builder
                            .header("x-client", "habitica-android")
                            .header("x-client-channel", BuildConfig.TESTING_LEVEL)
                            .header("x-user-timezoneOffset", timezoneOffset.toString())
                    if (userAgent != null) {
                        builder = builder.header("user-agent", userAgent)
                    }
                    if (BuildConfig.STAGING_KEY.isNotEmpty()) {
                        builder = builder.header("Authorization", "Basic " + BuildConfig.STAGING_KEY)
                    }
                    val request =
                        builder
                            .method(original.method, original.body)
                            .build()
                    lastAPICallURL = original.url.toString()
                    val response = chain.proceed(request)
                    if (response.isSuccessful) {
                        hideConnectionProblemDialog()
                        return@addNetworkInterceptor response
                    } else {
                        // Modify cache control for 4xx or 5xx range - effectively "do not cache", preventing caching of 4xx and 5xx responses
                        if (response.code in 400..599) {
                            when (response.code) {
                                401 -> {
                                    val path = response.request.url.encodedPath

                                    if (!path.contains("/user/auth/update-password") && !path.contains("group-plans")) {
                                        val bodyStr = runCatching { response.peekBody(1024).string() }.getOrDefault("")

                                        val errField =
                                            runCatching {
                                                Json.parseToJsonElement(bodyStr).jsonObject["error"]?.jsonPrimitive?.content
                                            }.getOrNull() ?: ""

                                        // logout if language agnostic "invalid_credentials" error is returned
                                        val shouldLogout = errField.equals("invalid_credentials", ignoreCase = true)

                                        // Parallel requests all fail at once, only the first one logs out
                                        if (shouldLogout && isLoggingOut.compareAndSet(false, true)) {
                                            HabiticaBaseApplication.logout(context)
                                        }
                                    }
                                    return@addNetworkInterceptor response
                                }

                                404 -> {
                                    // The server is returning a 404 error, which means the requested resource was not found.
                                    // In this case - we want to actually cache the response, and handle it in the app
                                    // to prevent a niche HttpException/potential network crash
                                    return@addNetworkInterceptor response
                                }

                                else -> {
                                    return@addNetworkInterceptor response
                                        .newBuilder()
                                        .header("Cache-Control", "no-store")
                                        .build()
                                }
                            }
                        } else {
                            return@addNetworkInterceptor response
                        }
                    }
                }.addInterceptor { chain -> proceedWithRetries(chain) }
                .addInterceptor(logging)
                .readTimeout(60, TimeUnit.SECONDS)
                .build()

        var server = Server(this.hostConfig.address)
        if (server.toString().toHttpUrlOrNull() == null) {
            server = Server(context.getString(com.habitrpg.common.habitica.R.string.base_url))
        }

        retrofitAdapter =
            Retrofit
                .Builder()
                .callFactory { request ->
                    // Read per call so a new timeout from the remote config applies without rebuilding the client
                    client.newCall(request).apply {
                        timeout().timeout(
                            appConfigManager.get().value(ClientConfigKey.networkTimeoutSeconds).coerceIn(10, 600),
                            TimeUnit.SECONDS,
                        )
                    }
                }.baseUrl(server.toString())
                .addConverterFactory(converter)
                .build()

        this.apiService = retrofitAdapter.create(ApiService::class.java)
    }

    private fun proceedWithRetries(chain: Interceptor.Chain): okhttp3.Response {
        val request = chain.request()
        val config = appConfigManager.get()
        // Only GETs are safe to repeat, retrying a POST like a task score could apply it twice
        val maxRetries = if (request.method == "GET") config.value(ClientConfigKey.networkMaxRetries).coerceIn(0, 3) else 0
        var backoff = config.value(ClientConfigKey.networkRetryBackoffMillis).coerceIn(0, 5_000)
        var attempt = 0
        while (true) {
            val response =
                try {
                    chain.proceed(request)
                } catch (e: IOException) {
                    if (attempt >= maxRetries || chain.call().isCanceled()) throw e
                    null
                }
            if (response != null && (attempt >= maxRetries || response.code !in RETRYABLE_STATUS_CODES)) return response
            response?.close()
            Thread.sleep(backoff)
            if (chain.call().isCanceled()) throw IOException("Canceled")
            backoff *= 2
            attempt++
        }
    }

    override fun updateServerUrl(newAddress: String?) {
        if (!newAddress.isNullOrBlank()) {
            hostConfig.address = newAddress
            buildRetrofit()
        }
    }

    override suspend fun registerUser(
        username: String,
        email: String,
        password: String,
        confirmPassword: String,
    ): UserAuthResponse? {
        val auth = UserAuth()
        auth.username = username
        auth.password = password
        auth.confirmPassword = confirmPassword
        auth.email = email
        return process { this.apiService.registerUser(auth) }
    }

    override suspend fun connectUser(
        username: String,
        password: String,
    ): UserAuthResponse? {
        val auth = UserAuth()
        auth.username = username
        auth.password = password
        return process { this.apiService.connectLocal(auth) }
    }

    override suspend fun connectSocial(
        network: String,
        userId: String,
        accessToken: String,
        allowRegister: Boolean,
    ): UserAuthResponse? {
        val auth = UserAuthSocial()
        auth.network = network
        val authResponse = UserAuthSocialTokens()
        authResponse.client_id = userId
        authResponse.access_token = accessToken
        auth.authResponse = authResponse
        auth.allowRegister = allowRegister

        return try {
            val response = this.apiService.connectSocial(auth)
            if (response.code() == 404 ||
                response
                    .body()
                    ?.data
                    ?.id
                    ?.isEmpty() == true
            ) {
                UserAuthResponse().apply {
                    userExists = false
                }
            } else {
                processResponse(response)
            }
        } catch (throwable: Throwable) {
            // A failed request says nothing about whether the account exists, so don't send the user into registration
            if (throwable is CancellationException) throw throwable
            accept(throwable)
            null
        }
    }

    override suspend fun disconnectSocial(network: String): Boolean = this.apiService.disconnectSocial(network).code() == 200

    fun accept(throwable: Throwable) {
        val throwableClass = throwable.javaClass
        if (SocketTimeoutException::class.java.isAssignableFrom(throwableClass)) {
            return
        }

        var isUserInputCall = false
        @Suppress("DEPRECATION")
        if (SocketException::class.java.isAssignableFrom(throwableClass) ||
            SSLException::class.java.isAssignableFrom(throwableClass)
        ) {
            this.showConnectionProblemDialog(R.string.internal_error_api, isUserInputCall)
        } else if (throwableClass == SocketTimeoutException::class.java ||
            UnknownHostException::class.java == throwableClass ||
            IOException::class.java == throwableClass
        ) {
            this.showConnectionProblemDialog(
                R.string.network_error_no_network_body,
                isUserInputCall,
            )
        } else if (HttpException::class.java.isAssignableFrom(throwable.javaClass)) {
            val error = throwable as HttpException
            val res = getErrorResponse(error)
            val status = error.code()
            val requestUrl =
                error
                    .response()
                    ?.raw()
                    ?.request
                    ?.url
            val path = requestUrl?.encodedPath?.removePrefix("/api/v4") ?: ""
            isUserInputCall =
                when {
                    path.startsWith("/groups") && path.endsWith("invite") -> true
                    else -> false
                }

            if (res.message != null && res.message == "RECEIPT_ALREADY_USED") {
                return
            }
            if (requestUrl?.toString()?.endsWith("/user/push-devices") == true) {
                // workaround for an error that sometimes displays that the user already has this push device
                return
            }

            if (res.displayMessage.isNotEmpty() && res.displayMessage.contains("Missing authentication headers", ignoreCase = true)) {
                return
            }

            if (status in 400..499) {
                if (res.displayMessage.isNotEmpty()) {
                    showConnectionProblemDialog("", res.displayMessage, isUserInputCall)
                } else if (status == 401) {
                    showConnectionProblemDialog(
                        R.string.authentication_error_title,
                        R.string.authentication_error_body,
                        isUserInputCall,
                    )
                }
            } else if (status in 500..599) {
                this.showConnectionProblemDialog(R.string.internal_error_api, isUserInputCall)
            } else {
                showConnectionProblemDialog(R.string.internal_error_api, isUserInputCall)
            }
        } else if (SerializationException::class.java.isAssignableFrom(throwableClass)) {
            crashReporter.logError("Json Error: " + lastAPICallURL + ",  " + throwable.message)
        } else {
            crashReporter.logException(throwable)
        }
    }

    override suspend fun updateMember(
        memberID: String,
        updateData: Map<String, Map<String, Boolean>>,
    ): Member? = process { apiService.updateUser(memberID, updateData) }

    override fun getErrorResponse(throwable: HttpException): ErrorResponse {
        val errorResponse = throwable.response()?.errorBody() ?: return ErrorResponse()
        val errorConverter =
            converter
                .responseBodyConverter(ErrorResponse::class.java, arrayOfNulls(0), retrofitAdapter)
        return try {
            errorConverter?.convert(errorResponse) as ErrorResponse
        } catch (e: SerializationException) {
            crashReporter.logError("Json Error: " + lastAPICallURL + ",  " + e.message)
            ErrorResponse()
        } catch (e: IOException) {
            crashReporter.logError("Json Error: " + lastAPICallURL + ",  " + e.message)
            ErrorResponse()
        }
    }

    override suspend fun retrieveUser(withTasks: Boolean): User? {
        val user =
            process {
                apiService.getUser(
                    "balance,items,permissions,challenges,lastCron,needsCron,loginIncentives,achievements,backer,contributor,purchased,invitations,party,profile,stats,tasksOrder,pushDevices,tags,pinnedItems,unpinnedItems,pinnedItemsOrder",
                )
            } ?: return null
        if (withTasks) user.tasks = getTasks()
        return user
    }

    override suspend fun retrieveInboxMessages(
        uuid: String,
        page: Int,
    ): List<ChatMessage>? = process { apiService.getInboxMessages(uuid, page) }

    override suspend fun retrieveInboxConversations(): List<InboxConversation>? = process { apiService.getInboxConversations() }

    private fun showConnectionProblemDialog(
        resourceMessageString: Int,
        isFromUserInput: Boolean,
    ) {
        showConnectionProblemDialog(null, context.getString(resourceMessageString), isFromUserInput)
    }

    private fun showConnectionProblemDialog(
        resourceTitleString: Int,
        resourceMessageString: Int,
        isFromUserInput: Boolean,
    ) {
        showConnectionProblemDialog(
            context.getString(resourceTitleString),
            context.getString(resourceMessageString),
            isFromUserInput,
        )
    }

    private var erroredRequestCount = 0

    private fun showConnectionProblemDialog(
        resourceTitleString: String?,
        resourceMessageString: String,
        isFromUserInput: Boolean,
    ) {
        erroredRequestCount += 1
        val application =
            (context as? HabiticaBaseApplication)
                ?: (context.applicationContext as? HabiticaBaseApplication)
        application
            ?.currentActivity
            ?.get()
            ?.showConnectionProblem(
                erroredRequestCount,
                resourceTitleString,
                resourceMessageString,
                isFromUserInput,
            )
    }

    private fun hideConnectionProblemDialog() {
        if (erroredRequestCount == 0) return
        erroredRequestCount = 0
        val application =
            (context as? HabiticaBaseApplication)
                ?: (context.applicationContext as? HabiticaBaseApplication)
        application
            ?.currentActivity
            ?.get()
            ?.hideConnectionProblem()
    }

    /*
     This function is used with Observer.compose to reuse transformers across the application.
     See here for more info: http://blog.danlew.net/2015/03/02/dont-break-the-chain/
     */

    override fun updateAuthenticationCredentials(
        userID: String?,
        apiToken: String?,
    ) {
        this.hostConfig.userID = userID ?: ""
        this.hostConfig.apiKey = apiToken ?: ""
        if (!apiToken.isNullOrEmpty()) isLoggingOut.set(false)
        crashReporter.setUserID(hostConfig.userID)
    }

    override suspend fun syncUserStats(): User? = process { apiService.syncUserStats() }

    override suspend fun reportChallenge(
        challengeid: String,
        updateData: Map<String, String>,
    ): Void? = process { apiService.reportChallenge(challengeid, updateData) }

    override suspend fun getContent(language: String?): ContentResult? = process { apiService.getContent(language ?: this.languageCode) }

    override suspend fun updateUser(updateDictionary: Map<String, Any?>): User? = process { apiService.updateUser(updateDictionary) }

    override suspend fun retrieveInAppRewards(): List<ShopItem>? = process { apiService.retrieveInAppRewards() }

    override suspend fun equipItem(
        type: String,
        itemKey: String,
    ): Items? = process { apiService.equipItem(type, itemKey) }

    override suspend fun buyItem(
        itemKey: String,
        purchaseQuantity: Int,
    ): BuyResponse? = process { apiService.buyItem(itemKey, mapOf(Pair("quantity", purchaseQuantity))) }

    override suspend fun unlinkAllTasks(
        challengeID: String?,
        keepOption: String,
    ): Void? = process { apiService.unlinkAllTasks(challengeID, keepOption) }

    override suspend fun blockMember(userID: String): List<String>? = process { apiService.blockMember(userID) }

    override suspend fun purchaseItem(
        type: String,
        itemKey: String,
        purchaseQuantity: Int,
    ): Void? =
        process {
            apiService.purchaseItem(
                type,
                itemKey,
                mapOf(Pair("quantity", purchaseQuantity)),
            )
        }

    private suspend fun <T> processPurchaseValidation(apiCall: suspend () -> Response<HabitResponse<T>>): T? =
        try {
            processResponse(apiCall())
        } catch (throwable: Throwable) {
            if (throwable !is HttpException && throwable !is CancellationException) {
                accept(throwable)
            }
            throw throwable
        }

    override suspend fun validateSubscription(request: PurchaseValidationRequest): Any? =
        processPurchaseValidation { apiService.validateSubscription(request) }

    override suspend fun getHallMember(userId: String): Member? = process { apiService.getHallMember(userId) }

    override suspend fun validateNoRenewSubscription(request: PurchaseValidationRequest): Any? =
        processPurchaseValidation {
            apiService.validateNoRenewSubscription(request)
        }

    override suspend fun cancelSubscription(): Void? = processResponse(apiService.cancelSubscription())

    override suspend fun purchaseHourglassItem(
        type: String,
        itemKey: String,
    ): Void? = process { apiService.purchaseHourglassItem(type, itemKey) }

    override suspend fun purchaseMysterySet(itemKey: String): Void? = process { apiService.purchaseMysterySet(itemKey) }

    override suspend fun purchaseQuest(key: String): Void? = process { apiService.purchaseQuest(key) }

    override suspend fun sellItem(
        itemType: String,
        itemKey: String,
    ): User? = process { apiService.sellItem(itemType, itemKey) }

    override suspend fun feedPet(
        petKey: String,
        foodKey: String,
    ): FeedResponse? {
        val response = apiService.feedPet(petKey, foodKey)
        response.body()?.data?.message = response.body()?.message
        return process { response }
    }

    override suspend fun hatchPet(
        eggKey: String,
        hatchingPotionKey: String,
    ): Items? = process { apiService.hatchPet(eggKey, hatchingPotionKey) }

    override suspend fun getTasks(): TaskList? = process { apiService.getTasks(false) }

    override suspend fun getTasks(type: String): TaskList? = process { apiService.getTasks(type) }

    override suspend fun getTasks(
        type: String,
        dueDate: String,
    ): TaskList? = process { apiService.getTasks(type, dueDate) }

//    override suspend fun reorderTags(type: String, dueDate: String): {
//        return process { apiService.getTasks(type, dueDate) }
//    }

    override suspend fun unlockPath(path: String): UnlockResponse? = process { apiService.unlockPath(path) }

    override suspend fun getTask(id: String): Task? = process { apiService.getTask(id) }

    override suspend fun postTaskDirection(
        id: String,
        direction: String,
    ): TaskDirectionData? = process { apiService.postTaskDirection(id, direction) }

    override suspend fun bulkScoreTasks(data: List<Map<String, String>>): BulkTaskScoringData? = process { apiService.bulkScoreTasks(data) }

    override suspend fun postTaskNewPosition(
        id: String,
        position: Int,
    ): List<String>? = process { apiService.postTaskNewPosition(id, position) }

    override suspend fun postGroupTaskNewPosition(
        id: String,
        position: Int,
    ): List<String>? = process { apiService.postGroupTaskNewPosition(id, position) }

    override suspend fun scoreChecklistItem(
        taskId: String,
        itemId: String,
    ): Task? = process { apiService.scoreChecklistItem(taskId, itemId) }

    override suspend fun createTask(item: Task): Task? = process { apiService.createTask(item) }

    override suspend fun createGroupTask(
        groupId: String,
        item: Task,
    ): Task? = process { apiService.createGroupTask(groupId, item) }

    override suspend fun createTasks(tasks: List<Task>): List<Task>? = process { apiService.createTasks(tasks) }

    override suspend fun updateTask(
        id: String,
        item: Task,
    ): Task? = process { apiService.updateTask(id, item) }

    override suspend fun deleteTask(id: String): Boolean = processWithIfSuccess { apiService.deleteTask(id) }

    override suspend fun createTag(tag: Tag): Tag? = process { apiService.createTag(tag) }

    override suspend fun updateTag(
        id: String,
        tag: Tag,
    ): Tag? = process { apiService.updateTag(id, tag) }

    override suspend fun deleteTag(id: String): Void? = process { apiService.deleteTag(id) }

    override suspend fun sleep(): Boolean? = process { apiService.sleep() }

    override suspend fun revive(): Items? = process { apiService.revive() }

    override suspend fun useSkill(
        skillName: String,
        targetType: String,
        targetId: String,
    ): SkillResponse? = process { apiService.useSkill(skillName, targetType, targetId) }

    override suspend fun useSkill(
        skillName: String,
        targetType: String,
    ): SkillResponse? = process { apiService.useSkill(skillName, targetType) }

    override suspend fun changeClass(className: String?): User? =
        process {
            if (className != null) {
                apiService.changeClass(className)
            } else {
                apiService.changeClass()
            }
        }

    override suspend fun disableClasses(): User? = process { apiService.disableClasses() }

    override suspend fun markPrivateMessagesRead() {
        apiService.markPrivateMessagesRead()
    }

    override suspend fun getGroup(groupId: String): Group? = processResponse(apiService.getGroup(groupId))

    override suspend fun createGroup(group: Group): Group? = processResponse(apiService.createGroup(group))

    override suspend fun updateGroup(
        id: String,
        item: Group,
    ): Group? = processResponse(apiService.updateGroup(id, item))

    override suspend fun removeMemberFromGroup(
        groupID: String,
        userID: String,
    ): Void? = processResponse(apiService.removeMemberFromGroup(groupID, userID))

    override suspend fun listGroupChat(
        groupId: String,
        limit: Int?,
        before: String?,
    ): List<ChatMessage>? = processResponse(apiService.listGroupChat(groupId, limit, before))

    override suspend fun joinGroup(groupId: String): Group? = processResponse(apiService.joinGroup(groupId))

    override suspend fun leaveGroup(
        groupId: String,
        keepChallenges: String,
    ): Void? = processResponse(apiService.leaveGroup(groupId, keepChallenges))

    override suspend fun postGroupChat(
        groupId: String,
        message: Map<String, String>,
    ): PostChatMessageResult? = process { apiService.postGroupChat(groupId, message) }

    override suspend fun deleteMessage(
        groupId: String,
        messageId: String,
    ): Void? = process { apiService.deleteMessage(groupId, messageId) }

    override suspend fun deleteInboxMessage(id: String): Void? = process { apiService.deleteInboxMessage(id) }

    override suspend fun getGroupMembers(
        groupId: String,
        includeAllPublicFields: Boolean?,
    ): List<Member>? = processResponse(apiService.getGroupMembers(groupId, includeAllPublicFields))

    override suspend fun getGroupMembers(
        groupId: String,
        includeAllPublicFields: Boolean?,
        lastId: String,
    ): List<Member>? = processResponse(apiService.getGroupMembers(groupId, includeAllPublicFields, lastId))

    override suspend fun likeMessage(
        groupId: String,
        mid: String,
    ): ChatMessage? = process { apiService.likeMessage(groupId, mid) }

    override suspend fun reportMember(
        mid: String,
        data: Map<String, String>,
    ): Void? = process { apiService.reportMember(mid, data) }

    override suspend fun flagMessage(
        groupId: String,
        mid: String,
        data: MutableMap<String, String>,
    ): Void? = process { apiService.flagMessage(groupId, mid, data) }

    override suspend fun flagInboxMessage(
        mid: String,
        data: MutableMap<String, String>,
    ): Void? = process { apiService.flagInboxMessage(mid, data) }

    override suspend fun seenMessages(groupId: String): Void? = process { apiService.seenMessages(groupId) }

    override suspend fun inviteToGroup(
        groupId: String,
        inviteData: Map<String, Any>,
    ): List<InviteResponse>? = process { apiService.inviteToGroup(groupId, inviteData) }

    override suspend fun rejectGroupInvite(groupId: String): Void? = process { apiService.rejectGroupInvite(groupId) }

    override suspend fun getGroupInvites(
        groupId: String,
        includeAllPublicFields: Boolean?,
    ): List<Member>? = process { apiService.getGroupInvites(groupId, includeAllPublicFields) }

    override suspend fun acceptQuest(groupId: String): Void? = process { apiService.acceptQuest(groupId) }

    override suspend fun rejectQuest(groupId: String): Void? = process { apiService.rejectQuest(groupId) }

    override suspend fun cancelQuest(groupId: String): Void? = process { apiService.cancelQuest(groupId) }

    override suspend fun forceStartQuest(
        groupId: String,
        group: Group,
    ): Quest? = process { apiService.forceStartQuest(groupId, group) }

    override suspend fun inviteToQuest(
        groupId: String,
        questKey: String,
    ): Quest? = process { apiService.inviteToQuest(groupId, questKey) }

    override suspend fun abortQuest(groupId: String): Quest? = process { apiService.abortQuest(groupId) }

    override suspend fun leaveQuest(groupId: String): Void? = process { apiService.leaveQuest(groupId) }

    override suspend fun validatePurchase(request: PurchaseValidationRequest): PurchaseValidationResult? =
        processPurchaseValidation { apiService.validatePurchase(request) }

    override suspend fun changeCustomDayStart(updateObject: Map<String, Any>): Void? =
        process { apiService.changeCustomDayStart(updateObject) }

    override suspend fun markTaskNeedsWork(
        taskID: String,
        userID: String,
    ): Task? = process { apiService.markTaskNeedsWork(taskID, userID) }

    override suspend fun retrievePartySeekingUsers(page: Int): List<Member>? = process { apiService.retrievePartySeekingUsers(page) }

    override suspend fun getMember(memberId: String) = processResponse(apiService.getMember(memberId))

    override suspend fun getMemberWithUsername(username: String) = processResponse(apiService.getMemberWithUsername(username))

    override suspend fun getMemberAchievements(memberId: String): List<Achievement>? =
        process {
            apiService.getMemberAchievements(memberId, languageCode)
        }

    override suspend fun findUsernames(
        username: String,
        context: String?,
        id: String?,
    ): List<FindUsernameResult>? = process { apiService.findUsernames(username, context, id) }

    override suspend fun postPrivateMessage(messageDetails: Map<String, String>): PostChatMessageResult? =
        process {
            apiService.postPrivateMessage(messageDetails)
        }

    override suspend fun retrieveShopIventory(identifier: String): Shop? =
        process {
            apiService.retrieveShopInventory(identifier, languageCode)
        }

    override suspend fun addPushDevice(pushDeviceData: Map<String, String>): List<Void>? =
        process { apiService.addPushDevice(pushDeviceData) }

    override suspend fun deletePushDevice(regId: String): List<Void>? = process { apiService.deletePushDevice(regId) }

    override suspend fun getUserChallenges(
        page: Int,
        memberOnly: Boolean,
    ): List<Challenge>? =
        if (memberOnly) {
            process { apiService.getUserChallenges(page, memberOnly) }
        } else {
            process { apiService.getUserChallenges(page) }
        }

    override suspend fun getChallengeTasks(challengeId: String): TaskList? = process { apiService.getChallengeTasks(challengeId) }

    override suspend fun getChallenge(challengeId: String): Challenge? = process { apiService.getChallenge(challengeId) }

    override suspend fun joinChallenge(challengeId: String): Challenge? = process { apiService.joinChallenge(challengeId) }

    override suspend fun leaveChallenge(
        challengeId: String,
        body: LeaveChallengeBody,
    ): Void? = process { apiService.leaveChallenge(challengeId, body) }

    override suspend fun createChallenge(challenge: Challenge): Challenge? = process { apiService.createChallenge(challenge) }

    override suspend fun createChallengeTasks(
        challengeId: String,
        tasks: List<Task>,
    ): List<Task>? = process { apiService.createChallengeTasks(challengeId, tasks) }

    override suspend fun createChallengeTask(
        challengeId: String,
        task: Task,
    ): Task? = process { apiService.createChallengeTask(challengeId, task) }

    override suspend fun updateChallenge(challenge: Challenge): Challenge? =
        process {
            apiService.updateChallenge(challenge.id ?: "", challenge)
        }

    override suspend fun getNews(): List<Any>? = process { apiService.getNews() }

    override suspend fun readNotification(notificationId: String): List<Any>? = process { apiService.readNotification(notificationId) }

    override suspend fun readNotifications(notificationIds: Map<String, List<String>>): List<Any>? =
        process {
            apiService.readNotifications(notificationIds)
        }

    override suspend fun seeNotifications(notificationIds: Map<String, List<String>>): List<Any>? =
        process {
            apiService.seeNotifications(notificationIds)
        }

    override suspend fun openMysteryItem(): Equipment? = process { apiService.openMysteryItem() }

    override suspend fun runCron(): Void? = process { apiService.runCron() }

    override suspend fun reroll(): User? = process { apiService.reroll() }

    override suspend fun rebirth(): User? = process { apiService.rebirth() }

    override suspend fun resetAccount(password: String): Boolean {
        val updateObject = HashMap<String, String>()
        updateObject["password"] = password
        return processWithIfSuccess { apiService.resetAccount(updateObject) }
    }

    override suspend fun deleteAccount(password: String): Void? {
        val updateObject = HashMap<String, String>()
        updateObject["password"] = password
        return process { apiService.deleteAccount(updateObject) }
    }

    override suspend fun togglePinnedItem(
        pinType: String,
        path: String,
    ): Void? = process { apiService.togglePinnedItem(pinType, path) }

    override suspend fun sendPasswordResetEmail(email: String): Void? {
        val data = HashMap<String, String>()
        data["email"] = email
        return process { apiService.sendPasswordResetEmail(data) }
    }

    override suspend fun updateLoginName(
        newLoginName: String,
        password: String,
    ): Void? {
        val updateObject = HashMap<String, String>()
        updateObject["username"] = newLoginName
        updateObject["password"] = password
        return process { apiService.updateLoginName(updateObject) }
    }

    override suspend fun updateUsername(newLoginName: String): Void? {
        val updateObject = HashMap<String, String>()
        updateObject["username"] = newLoginName
        return process { apiService.updateLoginName(updateObject) }
    }

    override suspend fun verifyUsername(username: String): VerifyUsernameResponse? {
        val updateObject = HashMap<String, String>()
        updateObject["username"] = username
        return process { this.apiService.verifyUsername(updateObject) }
    }

    override suspend fun verifyEmail(email: String): VerifyEmailResponse? {
        val updateObject = HashMap<String, String>()
        updateObject["email"] = email
        return process { this.apiService.verifyEmail(updateObject) }
    }

    override suspend fun updateEmail(
        newEmail: String,
        password: String,
    ): Void? {
        val updateObject = HashMap<String, String>()
        updateObject["newEmail"] = newEmail
        if (password.isNotBlank()) {
            updateObject["password"] = password
        }
        return process { apiService.updateEmail(updateObject) }
    }

    override suspend fun updatePassword(
        oldPassword: String,
        newPassword: String,
        newPasswordConfirmation: String,
    ): UserAuthResponse? {
        val updateObject = HashMap<String, String>()
        updateObject["password"] = oldPassword
        updateObject["newPassword"] = newPassword
        updateObject["confirmPassword"] = newPasswordConfirmation
        return process { apiService.updatePassword(updateObject) }
    }

    override suspend fun allocatePoint(stat: String): Stats? = process { apiService.allocatePoint(stat) }

    override suspend fun transferGems(
        giftedID: String,
        amount: Int,
    ): Void? =
        process {
            apiService.transferGems(
                mapOf(
                    Pair("toUserId", giftedID),
                    Pair("gemAmount", amount),
                ),
            )
        }

    override suspend fun getTeamPlans(): List<TeamPlan>? = process { apiService.getTeamPlans() }

    override suspend fun getTeamPlanTasks(teamID: String): TaskList? = process { apiService.getTeamPlanTasks(teamID) }

    override suspend fun assignToTask(
        taskId: String,
        ids: List<String>,
    ): Task? = process { apiService.assignToTask(taskId, ids) }

    override suspend fun unassignFromTask(
        taskId: String,
        userID: String,
    ): Task? = process { apiService.unassignFromTask(taskId, userID) }

    override suspend fun bulkAllocatePoints(
        strength: Int,
        intelligence: Int,
        constitution: Int,
        perception: Int,
    ): Stats? {
        val body = HashMap<String, Map<String, Int>>()
        val stats = HashMap<String, Int>()
        stats["str"] = strength
        stats["int"] = intelligence
        stats["con"] = constitution
        stats["per"] = perception
        body["stats"] = stats
        return process { apiService.bulkAllocatePoints(body) }
    }

    override suspend fun retrieveMarketGear(): Shop? = process { apiService.retrieveMarketGear(languageCode) }

    override suspend fun getWorldState(): WorldState? = process { apiService.worldState() }

    // Fails silently: a missing remote config must not show an error dialog
    override suspend fun getClientConfig(): JsonObject? =
        try {
            processResponse(apiService.clientConfig())
        } catch (throwable: Throwable) {
            if (throwable is CancellationException) throw throwable
            null
        }
}

// Gateway errors are usually brief, so these are worth another attempt
private val RETRYABLE_STATUS_CODES = setOf(502, 503, 504)
