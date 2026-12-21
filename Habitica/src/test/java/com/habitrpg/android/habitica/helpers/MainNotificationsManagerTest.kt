package com.habitrpg.android.habitica.helpers

import app.cash.turbine.test
import com.habitrpg.android.habitica.data.ApiClient
import com.habitrpg.shared.habitica.models.Notification
import io.kotest.core.spec.style.WordSpec
import io.kotest.matchers.shouldBe
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.lang.ref.WeakReference

@OptIn(ExperimentalCoroutinesApi::class)
class MainNotificationsManagerTest :
    WordSpec({
        lateinit var manager: MainNotificationsManager
        lateinit var apiClient: ApiClient

        fun notification(
            id: String,
            type: Notification.Type,
        ) = Notification().apply {
            this.id = id
            this.type = type.type
        }

        beforeEach {
            Dispatchers.setMain(UnconfinedTestDispatcher())
            apiClient = mockk(relaxed = true)
            manager = MainNotificationsManager()
            manager.apiClient = WeakReference(apiClient)
        }
        afterEach {
            manager.clear()
            Dispatchers.resetMain()
        }

        "notifications" should {
            "be available after they were set" {
                val notification = notification("1", Notification.Type.NEW_STUFF)
                manager.setNotifications(listOf(notification))
                manager.getNotifications().first() shouldBe listOf(notification)
                manager.getNotification("1") shouldBe notification
                manager.getNotification("2") shouldBe null
            }

            "be gone after clearing" {
                manager.setNotifications(listOf(notification("1", Notification.Type.NEW_STUFF)))
                manager.clear()
                manager.getNotification("1") shouldBe null
            }
        }

        "displayNotificationEvents" should {
            "show popups once and mark them as read" {
                manager.displayNotificationEvents.test {
                    val notification = notification("1", Notification.Type.LOGIN_INCENTIVE)
                    manager.setNotifications(listOf(notification))
                    awaitItem() shouldBe notification
                    coVerify(exactly = 1) { apiClient.readNotification("1") }

                    // Notifications are ignored for 300ms after the last ones
                    Thread.sleep(310)
                    val next = notification("2", Notification.Type.FIRST_DROP)
                    manager.setNotifications(listOf(notification, next))
                    awaitItem() shouldBe next
                    coVerify(exactly = 1) { apiClient.readNotification("1") }
                    expectNoEvents()
                }
            }

            "not show notifications that belong into the list" {
                manager.displayNotificationEvents.test {
                    manager.setNotifications(
                        listOf(
                            notification("1", Notification.Type.NEW_STUFF),
                            notification("2", Notification.Type.NEW_CHAT_MESSAGE),
                        ),
                    )
                    expectNoEvents()
                }
                coVerify(exactly = 0) { apiClient.readNotification(any()) }
            }
        }
    })
