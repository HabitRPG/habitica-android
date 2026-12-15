package com.habitrpg.wearos.habitica.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.habitrpg.common.habitica.api.HostConfig
import com.habitrpg.shared.habitica.models.auth.UserAuthSocial
import com.habitrpg.wearos.habitica.managers.AppStateManager
import com.habitrpg.wearos.habitica.models.NetworkResult
import com.habitrpg.wearos.habitica.models.tasks.Task
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.WordSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.every
import io.mockk.mockk
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import java.nio.file.Files
import java.util.concurrent.TimeUnit

class ApiClientTest :
    WordSpec({
        lateinit var server: MockWebServer
        lateinit var apiClient: ApiClient
        lateinit var hostConfig: HostConfig
        lateinit var appStateManager: AppStateManager
        val connectivityManager = mockk<ConnectivityManager>()
        val cacheDir = Files.createTempDirectory("wear-api-client-test").toFile()
        val context = mockk<Context>()

        fun enqueue(
            body: String,
            code: Int = 200,
        ) = server.enqueue(
            MockResponse
                .Builder()
                .code(code)
                .body(body)
                .build(),
        )

        fun takeRequest() = server.takeRequest(1, TimeUnit.SECONDS)!!

        beforeEach {
            server = MockWebServer()
            server.start()
            every { context.cacheDir } returns cacheDir
            every { context.getSystemService(Context.CONNECTIVITY_SERVICE) } returns connectivityManager
            every { connectivityManager.activeNetwork } returns mockk()
            every { connectivityManager.getNetworkCapabilities(any()) } returns
                mockk { every { hasTransport(any()) } answers { firstArg<Int>() == NetworkCapabilities.TRANSPORT_WIFI } }
            hostConfig = HostConfig(server.url("/").toString(), "", "api-key", "user-1")
            appStateManager = AppStateManager()
            apiClient = ApiClient(HabiticaConverterFactory(), hostConfig, appStateManager, context)
        }
        afterEach { server.close() }
        afterSpec { cacheDir.deleteRecursively() }

        "requests" should {
            "send the credentials" {
                enqueue("""{"data":{"_id":"user-1"}}""")
                apiClient.getUser(true).shouldBeInstanceOf<NetworkResult.Success<*>>()
                val request = takeRequest()
                request.headers["x-api-key"] shouldBe "api-key"
                request.headers["x-api-user"] shouldBe "user-1"
                request.headers["x-client"] shouldBe "habitica-android"
            }

            "not send credentials after logging out" {
                apiClient.updateAuthenticationCredentials(null, null)
                apiClient.hasAuthentication() shouldBe false
                apiClient.userID shouldBe ""
                enqueue("""{"data":true}""")
                apiClient.sleep()
                takeRequest().headers["x-api-key"] shouldBe null
            }

            val endpoints: Map<String, suspend ApiClient.() -> NetworkResult<*>> =
                mapOf(
                    "POST user/sleep" to { sleep() },
                    "POST user/revive" to { revive() },
                    "POST user/auth/social" to { loginSocial(UserAuthSocial()) },
                    "POST cron" to { runCron() },
                    "GET tasks/user" to { getTasks() },
                    "POST tasks/1/score/up" to { scoreTask("1", "up") },
                    "POST tasks/user" to { createTask(Task()) },
                )
            endpoints.forEach { (route, call) ->
                "call $route" {
                    enqueue("""{"data":null}""")
                    apiClient.call()
                    val request = takeRequest()
                    "${request.method} ${request.url.encodedPath.substringAfter("/api/v4/")}" shouldBe route
                }
            }
        }

        "responses" should {
            "be fresh when they come from the server and mark the app as connected" {
                appStateManager.isAppConnected.value = false
                enqueue("""{"data":true}""")
                val result = apiClient.sleep()
                result.responseData shouldBe true
                result.isResponseFresh shouldBe true
                appStateManager.isAppConnected.value shouldBe true
            }

            "be an error without data" {
                enqueue("""{"data":null}""")
                apiClient.sleep().isError shouldBe true
            }

            "throw the message of the server" {
                enqueue("""{"message":"Not enough mana"}""", 400)
                shouldThrow<Exception> { apiClient.sleep() }.message shouldBe "Not enough mana"
                appStateManager.isAppConnected.value shouldBe false
            }

            "return an error on gateway timeouts" {
                enqueue("", 504)
                apiClient.sleep().isError shouldBe true
            }
        }

        "missing network" should {
            "mark the app as disconnected" {
                every { connectivityManager.activeNetwork } returns null
                enqueue("""{"data":null}""")
                apiClient.sleep()
                appStateManager.isAppConnected.value shouldBe false
            }
        }
    })
