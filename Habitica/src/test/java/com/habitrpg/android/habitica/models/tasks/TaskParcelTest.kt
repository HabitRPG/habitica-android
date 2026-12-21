package com.habitrpg.android.habitica.models.tasks

import android.os.Parcel
import com.habitrpg.shared.habitica.models.tasks.Attribute
import com.habitrpg.shared.habitica.models.tasks.Frequency
import com.habitrpg.shared.habitica.models.tasks.TaskType
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import io.kotest.matchers.shouldBe
import io.realm.RealmList
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Date

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
class TaskParcelTest {
    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    private fun roundTrip(task: Task): Task {
        val parcel = Parcel.obtain()
        try {
            task.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)
            return Task.createFromParcel(parcel)
        } finally {
            parcel.recycle()
        }
    }

    @Test
    fun keepsTheFields() {
        val task =
            Task().apply {
                id = "task-1"
                ownerID = "user-1"
                text = "Text"
                notes = "Notes"
                type = TaskType.DAILY
                attribute = Attribute.PERCEPTION
                priority = 1.5f
                value = -3.5
                position = 4
                up = true
                down = false
                completed = true
                frequency = Frequency.MONTHLY
                everyX = 2
                streak = 9
                counterUp = 5
                counterDown = 6
                dateCreated = Date(1)
                startDate = Date(2)
                dueDate = Date(3)
                repeat = Days(m = false, su = false)
                checklist = RealmList(ChecklistItem("item-1", "Item", true).apply { position = 2 })
                reminders =
                    RealmList(
                        RemindersItem().apply {
                            id = "reminder-1"
                            time = "2024-03-05T10:00:00"
                        },
                    )
                setDaysOfMonth(listOf(5))
            }

        val copy = roundTrip(task)

        copy.id shouldBe "task-1"
        copy.ownerID shouldBe "user-1"
        listOf(copy.text, copy.notes) shouldBe listOf("Text", "Notes")
        copy.attribute shouldBe Attribute.PERCEPTION
        copy.priority shouldBe 1.5f
        copy.frequency shouldBe Frequency.MONTHLY
        copy.everyX shouldBe 2
        copy.type shouldBe TaskType.DAILY
        copy.value shouldBe -3.5
        copy.position shouldBe 4
        copy.completed shouldBe true
        copy.up shouldBe true
        copy.down shouldBe false
        copy.streak shouldBe 9
        copy.counterUp shouldBe 5
        copy.counterDown shouldBe 6
        listOf(copy.dateCreated, copy.startDate, copy.dueDate) shouldBe listOf(Date(1), Date(2), Date(3))
        copy.repeat?.m shouldBe false
        copy.repeat?.t shouldBe true
        copy.repeat?.su shouldBe false
        copy.checklist?.single()?.let { listOf(it.id, it.text, it.completed, it.position) } shouldBe listOf("item-1", "Item", true, 2)
        copy.reminders?.single()?.time shouldBe "2024-03-05T10:00:00"
        copy.getDaysOfMonth() shouldBe listOf(5)
        copy.getWeeksOfMonth() shouldBe emptyList()
    }

    @Test
    fun keepsMissingValues() {
        val copy = roundTrip(Task().apply { type = TaskType.TODO })
        copy.id shouldBe null
        copy.dueDate shouldBe null
        copy.startDate shouldBe null
        copy.repeat shouldBe null
        copy.checklist?.size shouldBe 0
    }
}
