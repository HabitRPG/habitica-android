package com.habitrpg.android.habitica.helpers

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.habitrpg.android.habitica.data.TaskRepository
import com.habitrpg.android.habitica.models.tasks.RemindersItem
import com.habitrpg.android.habitica.models.tasks.Task
import com.habitrpg.android.habitica.receivers.TaskReceiver
import com.habitrpg.shared.habitica.models.tasks.Frequency
import com.habitrpg.shared.habitica.models.tasks.TaskType
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.mockk.every
import io.mockk.mockk
import io.realm.RealmList
import kotlinx.coroutines.flow.flowOf
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Date

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
class TaskAlarmManagerTest {
    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    private fun scheduledAlarm(
        reminder: RemindersItem,
        occurrenceIndex: Int,
        flags: Int,
    ): PendingIntent? =
        PendingIntent.getBroadcast(
            context,
            reminder.id.hashCode() + occurrenceIndex,
            Intent(context, TaskReceiver::class.java).setAction(reminder.id),
            flags + PendingIntent.FLAG_IMMUTABLE,
        )

    @Test
    fun cancelsEveryUpcomingOccurrenceOfARemovedReminder() {
        val reminder = RemindersItem().apply { id = "reminder-1" }
        (0 until 3).forEach { scheduledAlarm(reminder, it, PendingIntent.FLAG_UPDATE_CURRENT).shouldNotBeNull() }

        TaskAlarmManager(context, mockk(), mockk()).cancelRemovedRemindersAlarms(listOf(reminder), emptyList())

        (0 until 3).forEach { scheduledAlarm(reminder, it, PendingIntent.FLAG_NO_CREATE).shouldBeNull() }
    }

    @Test
    fun reschedulesTheNextDailyReminderWhenOneFires() {
        val reminder =
            RemindersItem().apply {
                id = "reminder-2"
                time = LocalDateTime.now().plusHours(1).format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)
            }
        val daily =
            Task().apply {
                id = "task-1"
                type = TaskType.DAILY
                frequency = Frequency.DAILY
                everyX = 1
                startDate = Date(System.currentTimeMillis() - 2 * 24 * 60 * 60 * 1000L)
                reminders = RealmList(reminder)
            }
        val taskRepository = mockk<TaskRepository> { every { getTaskCopy("task-1") } returns flowOf(daily) }

        TaskAlarmManager(context, taskRepository, mockk()).addAlarmForTaskId("task-1")

        // Scheduling hops between the main looper and the IO dispatcher, so wait for it
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline &&
            (0 until 3).all { scheduledAlarm(reminder, it, PendingIntent.FLAG_NO_CREATE) == null }
        ) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        (0 until 3).firstNotNullOfOrNull { scheduledAlarm(reminder, it, PendingIntent.FLAG_NO_CREATE) }.shouldNotBeNull()
    }
}
