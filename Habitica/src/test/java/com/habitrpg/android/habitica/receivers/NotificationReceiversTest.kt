package com.habitrpg.android.habitica.receivers

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import com.habitrpg.android.habitica.R
import com.habitrpg.android.habitica.data.SocialRepository
import com.habitrpg.android.habitica.data.TaskRepository
import com.habitrpg.android.habitica.data.UserRepository
import com.habitrpg.android.habitica.helpers.TaskAlarmManager
import com.habitrpg.android.habitica.models.tasks.Task
import com.habitrpg.android.habitica.models.user.Authentication
import com.habitrpg.android.habitica.models.user.AuthenticationTimestamps
import com.habitrpg.android.habitica.models.user.User
import com.habitrpg.shared.habitica.models.tasks.TaskType
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotBeEmpty
import io.mockk.coVerify
import io.mockk.every
import kotlinx.coroutines.flow.flowOf
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.util.Date
import javax.inject.Inject

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
class NotificationReceiversTest {
    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var taskRepository: TaskRepository

    @Inject
    lateinit var userRepository: UserRepository

    @Inject
    lateinit var socialRepository: SocialRepository

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val prefs = PreferenceManager.getDefaultSharedPreferences(context)

    @Before
    fun setUp() {
        hiltRule.inject()
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        notificationManager.cancelAll()
        prefs.edit { clear() }
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun posted(): List<Notification> = shadowOf(notificationManager).allNotifications

    private fun Notification.title() = extras.getString(NotificationCompat.EXTRA_TITLE)

    // TaskReceiver: a task reminder fires

    private fun fireReminder(task: Task) {
        every { taskRepository.getTask(task.id!!) } returns flowOf(task)
        every { taskRepository.getTaskCopy(task.id!!) } returns flowOf(task)
        TaskReceiver().onReceive(context, Intent().putExtra(TaskAlarmManager.TASK_ID_INTENT_KEY, task.id))
        idle()
    }

    @Test
    fun taskReminderShowsTheTaskTitleAndNotes() {
        fireReminder(Task().apply { id = "t1"; text = "Water plants"; notes = "The big ones"; type = TaskType.TODO })

        val notification = shadowOf(notificationManager).getNotification("t1".hashCode())
        notification.title() shouldBe "Water plants"
        notification.extras.getString(NotificationCompat.EXTRA_BIG_TEXT) shouldBe "The big ones"
        notification.category shouldBe Notification.CATEGORY_REMINDER
    }

    @Test
    fun taskReminderIsSkippedWhenTheTaskWasCompletedToday() {
        fireReminder(Task().apply { id = "t2"; text = "Done"; type = TaskType.DAILY; completed = true; updatedAt = Date() })
        posted().shouldBeEmpty()
    }

    @Test
    fun taskReminderStillFiresForATaskCompletedOnAnEarlierDay() {
        val twoDaysAgo = Date(System.currentTimeMillis() - 2 * 24 * 60 * 60 * 1000L)
        fireReminder(Task().apply { id = "t3"; text = "Again"; type = TaskType.DAILY; completed = true; updatedAt = twoDaysAgo })
        posted().single().title() shouldBe "Again"
    }

    @Test
    fun taskReminderIsNotShownWithoutNotificationPermission() {
        shadowOf(context as Application).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        fireReminder(Task().apply { id = "t4"; text = "Quiet"; type = TaskType.TODO })
        posted().shouldBeEmpty()
    }

    @Test
    fun taskReceiverIgnoresIntentsWithoutExtras() {
        TaskReceiver().onReceive(context, Intent())
        idle()
        posted().shouldBeEmpty()
    }

    // NotificationPublisher: the daily "check your dailies" reminder

    private fun publish(checkDailies: Boolean = false) {
        NotificationPublisher().onReceive(
            context,
            Intent().putExtra(NotificationPublisher.NOTIFICATION_ID, 7).putExtra(NotificationPublisher.CHECK_DAILIES, checkDailies),
        )
        idle()
    }

    private fun givenDailies(vararg due: Boolean, createdAt: Date? = null) {
        every { taskRepository.getTasks(TaskType.DAILY, null, any()) } returns
            flowOf(due.map { isDue -> Task().apply { type = TaskType.DAILY; this.isDue = isDue } })
        every { userRepository.getUser() } returns
            flowOf(User().apply { authentication = Authentication().apply { timestamps = AuthenticationTimestamps().apply { this.createdAt = createdAt } } })
    }

    @Test
    fun dailyReminderShowsATip() {
        prefs.edit { putLong("lastAppLaunch", Date().time) }
        publish()

        val notification = shadowOf(notificationManager).getNotification(7)
        notification.title() shouldBe context.getString(R.string.reminder_title)
        notification.extras.getString(NotificationCompat.EXTRA_BIG_TEXT)!!.shouldNotBeEmpty()
        prefs.getBoolean("preventDailyReminder", false) shouldBe false
    }

    @Test
    fun dailyReminderUsesTheComeBackTextAfterAWeekAway() {
        prefs.edit { putLong("lastAppLaunch", Date().time - 8L * 24 * 60 * 60 * 1000) }
        publish()

        val notification = shadowOf(notificationManager).getNotification(7)
        notification.extras.getString(NotificationCompat.EXTRA_BIG_TEXT) shouldBe context.getString(R.string.week_reminder_text)
        prefs.getBoolean("preventDailyReminder", false) shouldBe true
    }

    @Test
    fun dailyCheckIsSilentWhenNothingIsDue() {
        givenDailies(false, false)
        publish(checkDailies = true)
        posted().shouldBeEmpty()
    }

    @Test
    fun dailyCheckNotifiesWhenADailyIsDue() {
        givenDailies(false, true)
        publish(checkDailies = true)
        shadowOf(notificationManager).getNotification(7).title() shouldBe context.getString(R.string.reminder_title)
    }

    @Test
    fun dailyCheckWelcomesUsersWhoRegisteredToday() {
        givenDailies(true, createdAt = Date())
        publish(checkDailies = true)

        val notification = shadowOf(notificationManager).getNotification(7)
        notification.title() shouldBe context.getString(R.string.same_day_reminder_title)
        notification.extras.getString(NotificationCompat.EXTRA_BIG_TEXT) shouldBe context.getString(R.string.same_day_reminder_text)
    }

    @Test
    fun dailyCheckHasNextDayTextForUsersWhoRegisteredYesterday() {
        givenDailies(true, createdAt = Date(System.currentTimeMillis() - 24 * 60 * 60 * 1000L))
        publish(checkDailies = true)
        shadowOf(notificationManager).getNotification(7).title() shouldBe context.getString(R.string.next_day_reminder_title)
    }

    // LocalNotificationActionReceiver: buttons on notifications

    private fun tapAction(
        actionRes: Int,
        extras: Bundle = Bundle(),
        reply: Pair<Int, String>? = null,
    ) {
        val intent = Intent(context.getString(actionRes)).putExtras(extras)
        if (reply != null) {
            val key = context.getString(reply.first)
            RemoteInput.addResultsToIntent(
                arrayOf(RemoteInput.Builder(key).build()),
                intent,
                Bundle().apply { putCharSequence(key, reply.second) },
            )
        }
        LocalNotificationActionReceiver().onReceive(context, intent)
        idle()
    }

    @Test
    fun acceptingAPartyInviteJoinsTheGroupAndDismissesTheNotification() {
        notificationManager.notify(42, NotificationCompat.Builder(context, "default").setSmallIcon(R.drawable.ic_gryphon_white).build())
        tapAction(R.string.accept_party_invite, Bundle().apply { putString("groupID", "party-1"); putInt("NOTIFICATION_ID", 42) })

        coVerify { socialRepository.joinGroup("party-1") }
        posted().shouldBeEmpty()
    }

    @Test
    fun rejectingInvitesRejectsTheRightGroup() {
        tapAction(R.string.reject_party_invite, Bundle().apply { putString("groupID", "party-1") })
        tapAction(R.string.reject_guild_invite, Bundle().apply { putString("groupID", "guild-1") })
        tapAction(R.string.accept_guild_invite, Bundle().apply { putString("groupID", "guild-2") })

        coVerify { socialRepository.rejectGroupInvite("party-1") }
        coVerify { socialRepository.rejectGroupInvite("guild-1") }
        coVerify { socialRepository.joinGroup("guild-2") }
    }

    @Test
    fun questInviteButtonsAcceptOrRejectForTheCurrentUser() {
        val user = User()
        every { userRepository.getUser() } returns flowOf(user)
        tapAction(R.string.accept_quest_invite)
        tapAction(R.string.reject_quest_invite)

        coVerify { socialRepository.acceptQuest(user, any()) }
        coVerify { socialRepository.rejectQuest(user, any()) }
    }

    @Test
    fun replyingToAGroupMessagePostsTheTypedText() {
        tapAction(R.string.group_message_reply, Bundle().apply { putString("groupID", "party-9") }, R.string.group_message_reply to "on my way")
        coVerify { socialRepository.postGroupChat("party-9", "on my way") }
    }

    @Test
    fun replyingToAPrivateMessageSendsItToTheSender() {
        tapAction(R.string.inbox_message_reply, Bundle().apply { putString("senderID", "uuid-alice") }, R.string.inbox_message_reply to "hi back")
        coVerify { socialRepository.postPrivateMessage("uuid-alice", "hi back") }
    }

    @Test
    fun replyWithoutTextPostsNothing() {
        tapAction(R.string.inbox_message_reply, Bundle().apply { putString("senderID", "uuid-alice") })
        coVerify(exactly = 0) { socialRepository.postPrivateMessage(any(), any<String>()) }
    }
}
