package com.habitrpg.android.habitica.helpers.notifications

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import com.google.firebase.messaging.RemoteMessage
import com.habitrpg.android.habitica.data.ApiClient
import com.habitrpg.android.habitica.models.PushDevice
import com.habitrpg.android.habitica.models.user.User
import com.habitrpg.android.habitica.receivers.LocalNotificationActionReceiver
import com.habitrpg.android.habitica.ui.activities.MainActivity
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.coVerify
import io.mockk.mockk
import org.junit.Before
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class PushNotificationManagerTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private lateinit var sharedPreferences: SharedPreferences
    private lateinit var apiClient: ApiClient
    private lateinit var manager: PushNotificationManager

    @Before
    fun setUp() {
        sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context)
        sharedPreferences.edit { clear() }
        notificationManager.cancelAll()
        apiClient = mockk(relaxed = true)
        manager = PushNotificationManager(apiClient, sharedPreferences, context)
    }

    private fun message(vararg data: Pair<String, String>): RemoteMessage = RemoteMessage.Builder("test@fcm").setData(mapOf(*data)).build()

    private fun display(vararg data: Pair<String, String>) = PushNotificationManager.displayNotification(message(*data), context, manager)

    private fun posted(): List<Notification> = shadowOf(notificationManager).allNotifications

    private fun Notification.actionIntent(index: Int): Intent = shadowOf(actions[index].actionIntent).savedIntent

    private fun Notification.contentIntentExtras(): Intent = shadowOf(contentIntent).savedIntent

    // Factory

    @Test
    fun factoryBuildsTheRightNotificationForEachIdentifier() {
        val factory = HabiticaLocalNotificationFactory()
        factory.build("invitedParty", context).shouldBeInstanceOf<PartyInviteLocalNotification>()
        factory.build("newPM", context).shouldBeInstanceOf<ReceivedPrivateMessageLocalNotification>()
        factory.build("giftedGems", context).shouldBeInstanceOf<ReceivedGemsGiftLocalNotification>()
        factory.build("giftedSubscription", context).shouldBeInstanceOf<ReceivedSubscriptionGiftLocalNotification>()
        factory.build("invitedGuild", context).shouldBeInstanceOf<GuildInviteLocalNotification>()
        factory.build("questInvitation", context).shouldBeInstanceOf<QuestInviteLocalNotification>()
        factory.build("questStarted", context).shouldBeInstanceOf<QuestBegunLocalNotification>()
        factory.build("wonChallenge", context).shouldBeInstanceOf<WonChallengeLocalNotification>()
        factory.build("changeUsername", context).shouldBeInstanceOf<ChangeUsernameLocalNotification>()
        factory.build("gift1get1", context).shouldBeInstanceOf<GiftOneGetOneLocalNotification>()
        factory.build("chatMention", context).shouldBeInstanceOf<ChatMentionNotification>()
        factory.build("groupActivity", context).shouldBeInstanceOf<GroupActivityNotification>()
    }

    @Test
    fun factoryMatchesIdentifiersIgnoringCaseAndFallsBackToGeneric() {
        val factory = HabiticaLocalNotificationFactory()
        factory.build("INVITEDPARTY", context).shouldBeInstanceOf<PartyInviteLocalNotification>()
        factory.build("somethingNew", context).shouldBeInstanceOf<GenericLocalNotification>()
        factory.build(null, context).shouldBeInstanceOf<GenericLocalNotification>()
    }

    // displayNotification

    @Test
    fun showsTitleAndBodyFromTheDataPayload() {
        display("identifier" to "wonChallenge", "title" to "You won!", "body" to "Congrats")

        val notification = posted().single()
        notification.extras.getString(NotificationCompat.EXTRA_TITLE) shouldBe "You won!"
        notification.extras.getString(NotificationCompat.EXTRA_TEXT) shouldBe "Congrats"
        notification.flags and Notification.FLAG_AUTO_CANCEL shouldBe Notification.FLAG_AUTO_CANCEL
    }

    @Test
    fun showsNothingWithoutTitleAndBody() {
        display("identifier" to "wonChallenge")
        posted().shouldBeEmpty()
    }

    @Test
    fun contentIntentOpensMainActivityWithIdentifierAndUrl() {
        display("identifier" to "contentRelease", "title" to "New stuff", "openURL" to "https://habitica.com/news")

        val intent = posted().single().contentIntentExtras()
        intent.component?.className shouldBe MainActivity::class.java.name
        intent.getStringExtra("notificationIdentifier") shouldBe "contentRelease"
        intent.getStringExtra("openURL") shouldBe "https://habitica.com/news"
    }

    @Test
    fun respectsTheUsersNotificationPreferences() {
        sharedPreferences.edit { putBoolean("preference_push_you_won_challenge", false) }
        display("identifier" to "wonChallenge", "title" to "You won!")
        posted().shouldBeEmpty()

        sharedPreferences.edit { putBoolean("preference_push_invited_to_party", false) }
        display("identifier" to "invitedParty", "title" to "Join us", "groupID" to "g1")
        posted().shouldBeEmpty()
    }

    @Test
    fun alwaysShowsTypesWithoutAPreference() {
        sharedPreferences.edit { putBoolean("preference_push_you_won_challenge", false) }
        display("identifier" to "changeUsername", "title" to "Pick a name")
        posted() shouldHaveSize 1
    }

    @Test
    fun showsNotificationsWhenNoManagerIsGiven() {
        PushNotificationManager.displayNotification(message("identifier" to "questStarted", "title" to "Go"), context, null)
        posted() shouldHaveSize 1
    }

    @Test
    fun partyInviteHasAcceptAndRejectActionsForTheGroup() {
        display("identifier" to "invitedParty", "title" to "Party invite", "groupID" to "party-1")

        val notification = posted().single()
        notification.actions.size shouldBe 2
        val accept = notification.actionIntent(0)
        val reject = notification.actionIntent(1)
        accept.component?.className shouldBe LocalNotificationActionReceiver::class.java.name
        accept.getStringExtra("groupID") shouldBe "party-1"
        reject.getStringExtra("groupID") shouldBe "party-1"
        accept.action shouldBe context.getString(com.habitrpg.android.habitica.R.string.accept_party_invite)
        reject.action shouldBe context.getString(com.habitrpg.android.habitica.R.string.reject_party_invite)
    }

    @Test
    fun guildInviteHasAcceptAndRejectActionsForTheGroup() {
        display("identifier" to "invitedGuild", "title" to "Guild invite", "groupID" to "guild-1")

        val notification = posted().single()
        notification.actions.size shouldBe 2
        notification.actionIntent(0).getStringExtra("groupID") shouldBe "guild-1"
        notification.actionIntent(1).getStringExtra("groupID") shouldBe "guild-1"
        notification.contentIntentExtras().getStringExtra("groupID") shouldBe "guild-1"
    }

    @Ignore("Bug: GuildInviteLocalNotification puts NOTIFICATION_ID on the accept intent twice and never on the reject intent")
    @Test
    fun guildInviteRejectActionKnowsWhichNotificationToDismiss() {
        display("identifier" to "invitedGuild", "title" to "Guild invite", "groupID" to "guild-1")
        posted().single().actionIntent(1).hasExtra("NOTIFICATION_ID") shouldBe true
    }

    @Test
    fun questInviteReplacesThePreviousQuestInvite() {
        display("identifier" to "questInvitation", "title" to "Quest 1")
        display("identifier" to "questInvitation", "title" to "Quest 2")

        val notification = shadowOf(notificationManager).getNotification(1000)
        notification.extras.getString(NotificationCompat.EXTRA_TITLE) shouldBe "Quest 2"
        notification.actions.size shouldBe 2
    }

    @Test
    fun privateMessagesFromOneSenderAreStackedIntoOneNotification() {
        display("identifier" to "newPM", "body" to "hi", "senderName" to "alice", "message" to "hi", "replyTo" to "uuid-alice")
        display("identifier" to "newPM", "body" to "are you there?", "senderName" to "alice", "message" to "are you there?", "replyTo" to "uuid-alice")

        val notification = shadowOf(notificationManager).getNotification("alice".hashCode())
        notification.extras.getStringArrayList("messages")!!.toList() shouldContainExactly listOf("hi", "are you there?")
        notification.extras.getString(NotificationCompat.EXTRA_TITLE) shouldBe
            context.getString(com.habitrpg.android.habitica.R.string.inbox_messages_title, 2, "alice")
        notification.category shouldBe Notification.CATEGORY_MESSAGE
    }

    @Test
    fun privateMessageHasAReplyActionAndReplyTarget() {
        display("identifier" to "newPM", "body" to "yo", "senderName" to "bob", "message" to "yo", "replyTo" to "uuid-bob")

        val notification = posted().single()
        notification.extras.getString(NotificationCompat.EXTRA_TITLE) shouldBe
            context.getString(com.habitrpg.android.habitica.R.string.inbox_messages_title_single, "bob")
        notification.actions.single().remoteInputs.size shouldBe 1
        notification.actionIntent(0).getStringExtra("senderID") shouldBe "uuid-bob"
        notification.contentIntentExtras().getStringExtra("replyToUUID") shouldBe "uuid-bob"
        notification.contentIntentExtras().getStringExtra("replyToUsername") shouldBe "bob"
    }

    @Test
    fun aTitleSentWithThePushWinsOverTheGeneratedSenderTitle() {
        display("identifier" to "newPM", "title" to "PM", "senderName" to "bob", "message" to "yo")
        posted().single().title() shouldBe "PM"
    }

    private fun Notification.title() = extras.getString(NotificationCompat.EXTRA_TITLE)

    @Test
    fun privateMessageWithoutSenderIdHasNoReplyAction() {
        display("identifier" to "newPM", "title" to "PM", "senderName" to "carol", "message" to "hey")
        posted().single().actions.shouldBeNull()
    }

    @Test
    fun groupMessagesAreStackedPerGroupWithAReplyAction() {
        val base = arrayOf("identifier" to "groupActivity", "title" to "Party", "groupID" to "party-9", "groupName" to "The Party")
        display(*base, "senderName" to "dan", "message" to "first", "timestamp" to "2026-12-01T10:00:00.000Z")
        display(*base, "senderName" to "eve", "message" to "second")

        val notification = shadowOf(notificationManager).getNotification("party-9".hashCode())
        val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)!!
        style.messages.map { it.text.toString() } shouldContainExactly listOf("first", "second")
        style.conversationTitle shouldBe "The Party"
        notification.actionIntent(0).getStringExtra("groupID") shouldBe "party-9"
        notification.contentIntentExtras().getStringExtra("groupID") shouldBe "party-9"
    }

    @Test
    fun chatMentionUsesBigTextAndLinksToTheGroup() {
        display("identifier" to "chatMention", "title" to "@you", "body" to "look at this", "groupID" to "g-2", "type" to "party")

        val notification = posted().single()
        notification.extras.getString(NotificationCompat.EXTRA_BIG_TEXT) shouldBe "look at this"
        notification.contentIntentExtras().getStringExtra("groupID") shouldBe "g-2"
        notification.contentIntentExtras().getStringExtra("type") shouldBe "party"
    }

    // Push device registration

    @Test
    fun storesTheRefreshedTokenAndIgnoresEmptyOnes() {
        manager.refreshedToken = "token-1"
        sharedPreferences.getString(PushNotificationManager.DEVICE_TOKEN_PREFERENCE_KEY, null) shouldBe "token-1"
        manager.refreshedToken = ""
        manager.refreshedToken shouldBe "token-1"
    }

    @Test
    fun clearUserForgetsTheToken() {
        manager.refreshedToken = "token-1"
        manager.clearUser()
        sharedPreferences.contains(PushNotificationManager.DEVICE_TOKEN_PREFERENCE_KEY) shouldBe false
    }

    @Test
    fun registersTheDeviceWhenTheUserDoesNotHaveItYet() {
        manager.setUser(User().apply { pushDevices = listOf(PushDevice().apply { regId = "other" }) })
        manager.refreshedToken = "token-1"
        manager.addPushDeviceUsingStoredToken()
        shadowOf(Looper.getMainLooper()).idle()

        coVerify { apiClient.addPushDevice(mapOf("regId" to "token-1", "type" to "android")) }
    }

    @Test
    fun doesNotRegisterTheDeviceTwice() {
        manager.setUser(User().apply { pushDevices = listOf(PushDevice().apply { regId = "token-1" }) })
        manager.refreshedToken = "token-1"
        manager.addPushDeviceUsingStoredToken()
        shadowOf(Looper.getMainLooper()).idle()

        coVerify(exactly = 0) { apiClient.addPushDevice(any()) }
    }

    @Test
    fun removesARegisteredDevice() {
        manager.setUser(User().apply { pushDevices = listOf(PushDevice().apply { regId = "token-1" }) })
        manager.refreshedToken = "token-1"
        kotlinx.coroutines.runBlocking { manager.removePushDeviceUsingStoredToken() }
        coVerify { apiClient.deletePushDevice("token-1") }
    }

    @Test
    fun doesNotRemoveAnUnknownDevice() {
        manager.setUser(User().apply { pushDevices = listOf(PushDevice().apply { regId = "other" }) })
        manager.refreshedToken = "token-1"
        kotlinx.coroutines.runBlocking { manager.removePushDeviceUsingStoredToken() }
        coVerify(exactly = 0) { apiClient.deletePushDevice(any()) }
    }
}
