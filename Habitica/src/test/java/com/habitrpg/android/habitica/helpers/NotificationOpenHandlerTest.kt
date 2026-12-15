package com.habitrpg.android.habitica.helpers

import android.content.Intent
import android.os.Bundle
import android.os.Looper
import com.habitrpg.android.habitica.R
import com.habitrpg.android.habitica.helpers.notifications.PushNotificationManager
import com.habitrpg.common.habitica.helpers.MainNavigationController
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
class NotificationOpenHandlerTest {
    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    private val navigations = mutableListOf<Pair<Int, Bundle?>>()
    private val links = mutableListOf<String>()

    @Before
    fun setUp() {
        mockkObject(MainNavigationController)
        every { MainNavigationController.navigate(any<Int>(), any()) } answers { navigations += firstArg<Int>() to secondArg() }
        every { MainNavigationController.navigate(any<String>()) } answers { links += firstArg<String>() }
    }

    @After
    fun tearDown() = unmockkObject(MainNavigationController)

    private fun open(
        identifier: String,
        vararg extras: Pair<String, String>,
    ): Pair<Int, Bundle?>? {
        navigations.clear()
        val intent = Intent()
        extras.forEach { (key, value) -> intent.putExtra(key, value) }
        NotificationOpenHandler.handleOpenedByNotification(identifier, intent)
        shadowOf(Looper.getMainLooper()).idle()
        return navigations.singleOrNull()
    }

    @Test
    fun opensTheScreenForSimpleNotifications() {
        mapOf(
            PushNotificationManager.PARTY_INVITE_PUSH_NOTIFICATION_KEY to R.id.noPartyFragment,
            PushNotificationManager.CHANGE_USERNAME_PUSH_NOTIFICATION_KEY to R.id.prefsActivity,
            PushNotificationManager.GIFT_ONE_GET_ONE_PUSH_NOTIFICATION_KEY to R.id.subscriptionPurchaseFragment,
            PushNotificationManager.G1G1_PROMO_KEY to R.id.subscriptionPurchaseFragment,
        ).forEach { (identifier, destination) -> open(identifier)?.first shouldBe destination }
    }

    @Test
    fun opensThePartyDetailsForQuests() {
        listOf(
            PushNotificationManager.QUEST_BEGUN_PUSH_NOTIFICATION_KEY,
            PushNotificationManager.QUEST_INVITE_PUSH_NOTIFICATION_KEY,
        ).forEach {
            val navigation = open(it)
            navigation?.first shouldBe R.id.partyFragment
            navigation?.second?.getInt("tabToOpen", -1) shouldBe 0
        }
    }

    @Test
    fun opensTheConversationOfAPrivateMessage() {
        val key = PushNotificationManager.RECEIVED_PRIVATE_MESSAGE_PUSH_NOTIFICATION_KEY
        val navigation = open(key, "replyToUUID" to "user-2", "replyToUsername" to "tester")
        navigation?.first shouldBe R.id.inboxMessageListFragment
        navigation?.second?.getString("userID") shouldBe "user-2"
        navigation?.second?.getString("username") shouldBe "tester"
    }

    @Test
    fun opensTheInboxWhenTheSenderIsUnknown() {
        open(PushNotificationManager.RECEIVED_PRIVATE_MESSAGE_PUSH_NOTIFICATION_KEY, "replyToUUID" to "user-2")?.first shouldBe
            R.id.inboxFragment
    }

    @Test
    fun opensTheChatOfTheRightGroup() {
        listOf(PushNotificationManager.CHAT_MENTION_NOTIFICATION_KEY, PushNotificationManager.GROUP_ACTIVITY_NOTIFICATION_KEY).forEach {
            val guild = open(it, "type" to "guild", "groupID" to "guild-1")
            guild?.first shouldBe R.id.guildFragment
            guild?.second?.getString("groupID") shouldBe "guild-1"

            val party = open(it, "type" to "party")
            party?.first shouldBe R.id.partyFragment
            party?.second?.getInt("tabToOpen") shouldBe 1
        }
    }

    @Test
    fun opensTheGuildOfAnInvitation() {
        val navigation = open(PushNotificationManager.GUILD_INVITE_PUSH_NOTIFICATION_KEY, "groupID" to "guild-1")
        navigation?.first shouldBe R.id.guildFragment
        navigation?.second?.getString("groupID") shouldBe "guild-1"
    }

    @Test
    fun followsTheLinkOfOtherNotifications() {
        open("somethingNew", "openURL" to "/user/settings")
        open("somethingNew")
        links shouldBe listOf("/user/settings")
        navigations shouldBe emptyList()
    }
}
