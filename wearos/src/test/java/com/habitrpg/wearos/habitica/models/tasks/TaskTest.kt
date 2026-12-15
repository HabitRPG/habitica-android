package com.habitrpg.wearos.habitica.models.tasks

import com.habitrpg.android.habitica.R
import com.habitrpg.shared.habitica.models.tasks.Attribute
import com.habitrpg.shared.habitica.models.tasks.Frequency
import com.habitrpg.shared.habitica.models.tasks.TaskType
import io.kotest.core.spec.style.WordSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import java.util.Date

class TaskTest :
    WordSpec({
        fun task(
            type: TaskType? = TaskType.HABIT,
            block: Task.() -> Unit = {},
        ) = Task().apply {
            id = "task-1"
            text = "Task"
            this.type = type
            block()
        }

        "task colors" should {
            listOf(
                -20.1 to Triple(R.color.watch_maroon_200, R.color.watch_maroon_100, R.color.watch_maroon_10),
                -20.0 to Triple(R.color.watch_red_200, R.color.watch_red_100, R.color.watch_red_10),
                -10.0 to Triple(R.color.watch_orange_200, R.color.watch_orange_100, R.color.watch_orange_10),
                -1.0 to Triple(R.color.watch_yellow_200, R.color.watch_yellow_100, R.color.watch_yellow_10),
                1.0 to Triple(R.color.watch_green_200, R.color.watch_green_100, R.color.watch_green_10),
                5.0 to Triple(R.color.watch_teal_200, R.color.watch_teal_100, R.color.watch_teal_10),
                10.0 to Triple(R.color.watch_blue_200, R.color.watch_blue_100, R.color.watch_blue_10),
                null to Triple(R.color.watch_yellow_200, R.color.watch_yellow_100, R.color.watch_yellow_10),
            ).forEach { (value, colors) ->
                "match a value of $value" {
                    val task = task { this.value = value }
                    Triple(task.extraLightTaskColor, task.lightTaskColor, task.mediumTaskColor) shouldBe colors
                }
            }
        }

        "completedChecklistCount" should {
            "count only completed items" {
                task { checklist = listOf(ChecklistItem("1", "a", true), ChecklistItem("2", "b", false)) }.completedChecklistCount shouldBe
                    1
                task { checklist = null }.completedChecklistCount shouldBe 0
            }
        }

        "equality" should {
            "only depend on the id" {
                task { text = "One" } shouldBe task { text = "Two" }
                task { text = "One" }.hashCode() shouldBe task { text = "Two" }.hashCode()
                task() shouldNotBe task { id = "task-2" }
                task().equals(null) shouldBe false
                task().equals("task-1") shouldBe false
            }
        }

        "isBeingEdited" should {
            "be false for identical tasks" {
                (TaskType.entries + null).forEach { task(it).isBeingEdited(task(it)) shouldBe false }
            }

            val sharedChanges: Map<String, Task.() -> Unit> =
                mapOf(
                    "text" to { text = "Other" },
                    "notes" to { notes = "Other" },
                    "reminders" to { reminders = listOf(RemindersItem().apply { id = "r" }) },
                    "checklist" to { checklist = listOf(ChecklistItem("1")) },
                    "priority" to { priority = 2f },
                    "attribute" to { attribute = Attribute.INTELLIGENCE },
                )
            val changes: Map<TaskType, Map<String, Task.() -> Unit>> =
                mapOf(
                    TaskType.HABIT to
                        mapOf(
                            "up" to { up = true },
                            "down" to { down = true },
                            "frequency" to { frequency = Frequency.WEEKLY },
                            "counterUp" to { counterUp = 1 },
                            "counterDown" to { counterDown = 1 },
                        ),
                    TaskType.DAILY to
                        mapOf(
                            "startDate" to { startDate = Date(1) },
                            "everyX" to { everyX = 3 },
                            "frequency" to { frequency = Frequency.WEEKLY },
                            "repeat" to { repeat = Days() },
                            "streak" to { streak = 4 },
                        ),
                    TaskType.TODO to mapOf("dueDate" to { dueDate = Date(1) }),
                    TaskType.REWARD to mapOf("value" to { value = 10.0 }),
                )
            TaskType.entries.forEach { type ->
                (sharedChanges + changes.getValue(type)).forEach { (name, change) ->
                    "detect a changed $name of a ${type.value}" {
                        task(type, change).isBeingEdited(task(type)) shouldBe true
                    }
                }
            }

            "ignore fields that do not apply to the type" {
                task(TaskType.TODO) { streak = 4 }.isBeingEdited(task(TaskType.TODO)) shouldBe false
            }
        }

        "repeat rules" should {
            "keep days and weeks of the month exclusive" {
                val task = task(TaskType.DAILY)
                task.setWeeksOfMonth(listOf(1, 2))
                task.weeksOfMonthString shouldBe "[1, 2]"
                task.daysOfMonthString shouldBe "[]"

                task.setDaysOfMonth(listOf(15))
                task.getDaysOfMonth() shouldBe listOf(15)
                task.daysOfMonthString shouldBe "[15]"
                task.weeksOfMonthString shouldBe "[]"
            }

            "store empty lists" {
                val task = task(TaskType.DAILY)
                task.setWeeksOfMonth(emptyList())
                task.setDaysOfMonth(null)
                task.weeksOfMonthString shouldBe "[]"
                task.daysOfMonthString shouldBe "[]"
                task.getWeeksOfMonth() shouldBe emptyList()
            }

            "be empty if nothing was set" {
                task(TaskType.DAILY).getDaysOfMonth() shouldBe emptyList()
                task(TaskType.DAILY).getWeeksOfMonth() shouldBe emptyList()
            }
        }
    })
