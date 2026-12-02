package com.habitrpg.android.habitica.data.local.implementation

import com.habitrpg.android.habitica.models.inventory.QuestProgress
import com.habitrpg.android.habitica.models.tasks.ChecklistItem
import com.habitrpg.android.habitica.models.tasks.GroupAssignedDetails
import com.habitrpg.android.habitica.models.tasks.RemindersItem
import com.habitrpg.android.habitica.models.tasks.Task
import com.habitrpg.android.habitica.models.tasks.TaskGroupPlan
import com.habitrpg.android.habitica.models.tasks.TaskList
import com.habitrpg.shared.habitica.models.responses.TaskDirectionData
import com.habitrpg.shared.habitica.models.responses.TaskDirectionDataDrop
import com.habitrpg.shared.habitica.models.responses.TaskDirectionDataQuest
import com.habitrpg.shared.habitica.models.responses.TaskDirectionDataTemp
import com.habitrpg.shared.habitica.models.tasks.TaskType
import com.habitrpg.shared.habitica.models.tasks.TasksOrder
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.realm.RealmList
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import org.junit.Test

class RealmTaskLocalRepositoryTest : RealmTestCase() {
    private val repo get() = RealmTaskLocalRepository(realm)

    private fun Task.withChecklist(vararg ids: String) =
        apply { checklist = RealmList(*ids.map { ChecklistItem().apply { id = it } }.toTypedArray()) }

    @Test
    fun getTasksFiltersByTypeAndOwnerAndSortsByPosition() =
        realmTest {
            insert(
                task("h2", position = 1),
                task("h1", position = 0),
                task("d1", type = TaskType.DAILY),
                task("other", owner = OTHER_USER_ID),
            )
            repo.getTasks(TaskType.HABIT, USER_ID, emptyArray()).first().map { it.id } shouldContainExactly listOf("h1", "h2")
            repo.getTasks(USER_ID).first().map { it.id } shouldContainExactlyInAnyOrder listOf("h1", "h2", "d1")
            repo.getTasks(OTHER_USER_ID).first().map { it.id } shouldContainExactly listOf("other")
        }

    @Test
    fun getTasksWithTaskIdReturnsAllOwnersCopies() =
        realmTest {
            insert(task("t", owner = USER_ID), task("t", owner = "group"), task("x"))
            repo.getTasksWithTaskId("t").map { it.ownerID } shouldContainExactlyInAnyOrder listOf(USER_ID, "group")
            repo.getTasksWithTaskId("missing").shouldBeEmpty()
        }

    @Test
    fun saveTasksOrdersByTasksOrderAndAppendsUnorderedTasks() =
        realmTest {
            val list =
                TaskList().apply {
                    listOf(
                        task("h1"),
                        task("h2"),
                        task("extra"),
                        task("d1", type = TaskType.DAILY),
                        task("t1", type = TaskType.TODO),
                        task("r1", type = TaskType.REWARD),
                    ).forEach { tasks[it.id!!] = it }
                }
            val order =
                TasksOrder().apply {
                    habits = listOf("h2", "h1", "unknown")
                    dailys = listOf("d1")
                    todos = listOf("t1")
                    rewards = listOf("r1")
                }
            repo.saveTasks(USER_ID, order, list)

            repo.getTasks(TaskType.HABIT, USER_ID, emptyArray()).first().map { it.id to it.position } shouldContainExactly
                listOf("h2" to 0, "h1" to 1, "extra" to 2)
            liveTask("d1").position shouldBe 0
            liveTask("t1").position shouldBe 0
            liveTask("r1").position shouldBe 0
        }

    @Test
    fun saveTasksFillsBlankOwner() =
        realmTest {
            val list = TaskList().apply { tasks["h1"] = task("h1", owner = "") }
            repo.saveTasks(USER_ID, TasksOrder(), list)
            liveTask("h1").ownerID shouldBe USER_ID
        }

    @Test
    fun saveTasksRemovesStaleTasksButKeepsCompletedTodosOtherOwnersAndErroredTasks() =
        realmTest {
            insert(
                task("stale"),
                task("staleTodo", type = TaskType.TODO),
                task("doneTodo", type = TaskType.TODO, completed = true),
                task("foreign", owner = OTHER_USER_ID),
                task("errored", text = "local").apply { hasErrored = true },
            )
            val list =
                TaskList().apply {
                    tasks["h1"] = task("h1")
                    tasks["errored"] = task("errored", text = "server")
                }
            repo.saveTasks(USER_ID, TasksOrder().apply { habits = listOf("h1", "errored") }, list)

            repo.getTasks(USER_ID).first().map { it.id } shouldContainExactlyInAnyOrder listOf("h1", "doneTodo", "errored")
            repo.getTasks(OTHER_USER_ID).first().map { it.id } shouldContainExactly listOf("foreign")
            // the locally errored version must not be overwritten by the server copy
            liveTask("errored").text shouldBe "local"
        }

    @Test
    fun saveTasksRemovesOrphanedChecklistItemsAndReminders() =
        realmTest {
            insert(
                task("h1").withChecklist("old-item").apply { reminders = RealmList(RemindersItem().apply { id = "old-rem" }) },
                task("errored").withChecklist("errored-item").apply { hasErrored = true },
            )
            val list =
                TaskList().apply {
                    tasks["h1"] =
                        task("h1").withChecklist("new-item").apply { reminders = RealmList(RemindersItem().apply { id = "new-rem" }) }
                }
            repo.saveTasks(USER_ID, TasksOrder().apply { habits = listOf("h1") }, list)

            realm.where(ChecklistItem::class.java).findAll().map { it.id } shouldContainExactlyInAnyOrder listOf("new-item", "errored-item")
            realm.where(RemindersItem::class.java).findAll().map { it.id } shouldContainExactly listOf("new-rem")
        }

    @Test
    fun saveTasksKeepsChecklistItemsOfOtherOwners() =
        realmTest {
            insert(task("challengeTask", owner = "challenge-1").withChecklist("challenge-item"))
            repo.saveTasks(USER_ID, TasksOrder(), TaskList())
            realm.where(ChecklistItem::class.java).findAll().map { it.id } shouldContainExactly listOf("challenge-item")
        }

    @Test
    fun saveCompletedTodosReplacesOnlyCompletedTodosOfUser() =
        realmTest {
            insert(
                task("oldDone", type = TaskType.TODO, completed = true),
                task("openTodo", type = TaskType.TODO),
                task("foreignDone", owner = OTHER_USER_ID, type = TaskType.TODO, completed = true),
            )
            repo.saveCompletedTodos(USER_ID, mutableListOf(task("newDone", type = TaskType.TODO, completed = true)))
            repo.getTasks(USER_ID).first().map { it.id } shouldContainExactlyInAnyOrder listOf("openTodo", "newDone")
            repo.getTasks(OTHER_USER_ID).first().map { it.id } shouldContainExactly listOf("foreignDone")
        }

    @Test
    fun deleteTaskRemovesTaskAndIgnoresUnknownId() =
        realmTest {
            insert(task("a"), task("b"))
            repo.deleteTask("a")
            repo.deleteTask("does-not-exist")
            repo.getTasks(USER_ID).first().map { it.id } shouldContainExactly listOf("b")
        }

    @Test
    fun getTaskAndCopy() =
        realmTest {
            insert(task("a", text = "hello"))
            repo.getTask("a").first().text shouldBe "hello"
            val copy = repo.getTaskCopy("a").first()
            copy.isManaged shouldBe false
            copy.text shouldBe "hello"
        }

    @Test
    fun getTaskAtPosition() =
        realmTest {
            insert(task("a", position = 0), task("b", position = 1), task("d", type = TaskType.DAILY, position = 1))
            repo.getTaskAtPosition(TaskType.HABIT.value, 1).first().id shouldBe "b"
        }

    @Test
    fun updateIsdueOnlyTouchesDailiesInList() =
        realmTest {
            insert(task("d1", type = TaskType.DAILY), task("d2", type = TaskType.DAILY))
            val daily = TaskList().apply { tasks["d1"] = task("d1", type = TaskType.DAILY).apply { isDue = true } }
            repo.updateIsdue(daily) shouldBe daily
            liveTask("d1").isDue shouldBe true
            liveTask("d2").isDue.shouldBeNull()
        }

    @Test
    fun updateTaskPositions() =
        realmTest {
            insert(task("a", position = 0), task("b", position = 1), task("c", position = 2))
            repo.updateTaskPositions(listOf("c", "a"))
            liveTask("c").position shouldBe 0
            liveTask("a").position shouldBe 1
            liveTask("b").position shouldBe 1
            repo.updateTaskPositions(emptyList())
            liveTask("c").position shouldBe 0
        }

    @Test
    fun getErroredTasksAndTasksForChallenge() =
        realmTest {
            insert(
                task("e2", position = 2).apply { hasErrored = true },
                task("e1", position = 1).apply { hasErrored = true },
                task("ok"),
                task("c1").apply { challengeID = "ch" },
                task("c2", owner = OTHER_USER_ID).apply { challengeID = "ch" },
            )
            repo.getErroredTasks(USER_ID).first().map { it.id } shouldContainExactly listOf("e1", "e2")
            repo.getTasksForChallenge("ch", USER_ID).first().map { it.id } shouldContainExactly listOf("c1")
        }

    @Test
    fun getUser() =
        realmTest {
            insert(user())
            repo.getUser(USER_ID).first().id shouldBe USER_ID
        }

    private fun response(
        delta: Float,
        drop: TaskDirectionDataDrop? = null,
        progressDelta: Double = 0.0,
    ) = TaskDirectionData().apply {
        this.delta = delta
        hp = 40.0
        exp = 10.0
        mp = 5.0
        gp = 3.0
        lvl = 4
        _tmp =
            TaskDirectionDataTemp().apply {
                this.drop = drop
                quest = TaskDirectionDataQuest().apply { this.progressDelta = progressDelta }
            }
    }

    @Test
    fun handleTaskResponseHabitUpdatesValueCountersAndStats() =
        realmTest {
            insert(user(), task("h").apply { value = 1.0 })
            repo.handleTaskResponse(liveUser(), response(2f), liveTask("h"), true, 0f)
            liveTask("h").value shouldBe 3.0
            liveTask("h").counterUp shouldBe 1
            repo.handleTaskResponse(liveUser(), response(-1f), liveTask("h"), false, 0f)
            liveTask("h").value shouldBe 2.0
            liveTask("h").counterDown shouldBe 1
            liveUser().stats!!.apply {
                hp shouldBe 40.0
                exp shouldBe 10.0
                mp shouldBe 5.0
                gp shouldBe 3.0
                lvl shouldBe 4
            }
        }

    @Test
    fun handleTaskResponseSkipsValueUpdateWhenLocalDeltaAlreadyApplied() =
        realmTest {
            insert(user(), task("h").apply { value = 3.0 })
            repo.handleTaskResponse(liveUser(), response(2f), liveTask("h"), true, 2f)
            liveTask("h").value shouldBe 3.0
            liveTask("h").counterUp shouldBe 0
        }

    @Test
    fun handleTaskResponseDailyUpdatesStreakAndCompletion() =
        realmTest {
            insert(user(), task("d", type = TaskType.DAILY).apply { streak = 2 })
            repo.handleTaskResponse(liveUser(), response(1f), liveTask("d"), true, 0f)
            liveTask("d").streak shouldBe 3
            liveTask("d").completed shouldBe true
            repo.handleTaskResponse(liveUser(), response(-1f), liveTask("d"), false, 0f)
            liveTask("d").streak shouldBe 2
            liveTask("d").completed shouldBe false
        }

    @Test
    fun handleTaskResponseRewardKeepsValue() =
        realmTest {
            insert(user(), task("r", type = TaskType.REWARD).apply { value = 10.0 })
            repo.handleTaskResponse(liveUser(), response(-10f), liveTask("r"), true, 0f)
            liveTask("r").value shouldBe 10.0
        }

    @Test
    fun handleTaskResponseGroupTodoUpdatesAssignmentAndSiblings() =
        realmTest {
            fun groupTodo(owner: String) =
                task("g", owner = owner, type = TaskType.TODO).apply {
                    group =
                        TaskGroupPlan().apply {
                            groupID = "party"
                            assignedUsersDetail =
                                RealmList(
                                    GroupAssignedDetails().apply { assignedUserID = USER_ID },
                                    GroupAssignedDetails().apply { assignedUserID = OTHER_USER_ID },
                                )
                        }
                }
            insert(user(), groupTodo(USER_ID), groupTodo("party"))
            repo.handleTaskResponse(liveUser(), response(1f), liveTask("g"), true, 0f)

            val mine = liveTask("g").group!!.assignedUsersDetail.first { it.assignedUserID == USER_ID }
            mine.completed shouldBe true
            mine.completedDate.shouldNotBeNull()
            // not every assignee is done, so the task itself stays open
            liveTask("g").completed shouldBe false
            val sibling = liveTask("g", "party")
            sibling.value shouldBe liveTask("g").value
            sibling.group!!.assignedUsersDetail.first { it.assignedUserID == USER_ID }.completed shouldBe true

            repo.handleTaskResponse(liveUser(), response(-1f), liveTask("g"), false, 0f)
            liveTask("g").group!!.assignedUsersDetail.first { it.assignedUserID == USER_ID }.completedDate.shouldBeNull()
            liveTask("g", "party").group!!.assignedUsersDetail.first { it.assignedUserID == USER_ID }.completed shouldBe false
        }

    @Test
    fun handleTaskResponseAddsQuestProgress() =
        realmTest {
            insert(user().apply { party!!.quest = questWithProgress("party").apply { progress = QuestProgress().apply { up = 1f } } })
            insert(task("h"))
            repo.handleTaskResponse(liveUser(), response(1f, progressDelta = 2.5), liveTask("h"), true, 0f)
            liveUser().party!!.quest!!.progress!!.up shouldBe 3.5f
        }

    @Test
    fun handleTaskResponseAddsNewDropToInventory() =
        realmTest {
            insert(user(), task("h"))
            repo.handleTaskResponse(liveUser(), response(1f, TaskDirectionDataDrop(key = "Wolf", type = "Egg")), liveTask("h"), true, 0f)
            repo.handleTaskResponse(
                liveUser(),
                response(1f, TaskDirectionDataDrop(key = "Red", type = "HatchingPotion")),
                liveTask("h"),
                true,
                0f,
            )
            repo.handleTaskResponse(liveUser(), response(1f, TaskDirectionDataDrop(key = "Meat", type = "Food")), liveTask("h"), true, 0f)
            liveUser().items!!.eggs!!.map { it.key to it.numberOwned } shouldContainExactly listOf("Wolf" to 1)
            liveUser().items!!.hatchingPotions!!.map { it.key to it.numberOwned } shouldContainExactly listOf("Red" to 1)
            liveUser().items!!.food!!.map { it.key to it.numberOwned } shouldContainExactly listOf("Meat" to 1)
        }

    @Test
    fun handleTaskResponseIncrementsExistingDrop() =
        realmTest {
            insert(user().apply { items!!.eggs!!.add(ownedItem("Wolf", "eggs", 2)) }, task("h"))
            repo.handleTaskResponse(liveUser(), response(1f, TaskDirectionDataDrop(key = "Wolf", type = "egg")), liveTask("h"), true, 0f)
            liveUser().items!!.eggs!!.map { it.key to it.numberOwned } shouldContainExactly listOf("Wolf" to 3)
        }

    @Test
    fun closedRepositoryReturnsEmptyResults() =
        realmTest {
            insert(task("a"))
            val closed = RealmTaskLocalRepository(realm)
            closed.isClosed shouldBe false
            realm.close()
            closed.isClosed shouldBe true
            closed.getTasks(USER_ID).toList().shouldBeEmpty()
            closed.getTasksWithTaskId("a").shouldBeEmpty()
            closed.getTask("a").toList().shouldBeEmpty()
        }
}
