package com.habitrpg.wearos.habitica.data.repositories

import com.habitrpg.shared.habitica.models.responses.TaskDirection
import com.habitrpg.shared.habitica.models.responses.TaskDirectionData
import com.habitrpg.shared.habitica.models.tasks.TaskType
import com.habitrpg.shared.habitica.models.tasks.TasksOrder
import com.habitrpg.wearos.habitica.data.ApiClient
import com.habitrpg.wearos.habitica.models.NetworkResult
import com.habitrpg.wearos.habitica.models.tasks.Task
import com.habitrpg.wearos.habitica.models.tasks.TaskList
import com.habitrpg.wearos.habitica.models.user.Stats
import com.habitrpg.wearos.habitica.models.user.User
import io.kotest.core.spec.style.WordSpec
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList

class TaskRepositoryTest :
    WordSpec({
        lateinit var apiClient: ApiClient
        lateinit var userLocalRepository: UserLocalRepository
        lateinit var repository: TaskRepository

        fun task(
            id: String,
            type: TaskType = TaskType.HABIT,
        ) = Task().apply {
            this.id = id
            this.type = type
        }

        fun tasks(vararg tasks: Task) = TaskList(tasks.associateByTo(mutableMapOf()) { it.id ?: "" })

        beforeEach {
            apiClient = mockk()
            userLocalRepository = UserLocalRepository()
            repository = TaskRepository(apiClient, TaskLocalRepository(), userLocalRepository)
        }

        "retrieveTasks" should {
            "save the tasks in the given order" {
                coEvery { apiClient.getTasks() } returns NetworkResult.Success(tasks(task("1"), task("2")), true)
                val order = mockk<TasksOrder>(relaxed = true) { io.mockk.every { habits } returns listOf("2", "1") }
                repository.retrieveTasks(order)
                repository.getTasks(TaskType.HABIT).first().map { it.id } shouldBe listOf("2", "1")
            }

            "load again if fresh tasks are needed but the response was cached" {
                coEvery { apiClient.getTasks() } returns NetworkResult.Success(tasks(task("old")), false)
                coEvery { apiClient.getTasks(true) } returns NetworkResult.Success(tasks(task("new")), true)
                repository.retrieveTasks(null, true)
                repository.getTasks(TaskType.HABIT).first().map { it.id } shouldBe listOf("new")
            }

            "use the cached response if it does not have to be fresh" {
                coEvery { apiClient.getTasks() } returns NetworkResult.Success(tasks(task("old")), false)
                repository.retrieveTasks(null)
                coVerify(exactly = 0) { apiClient.getTasks(true) }
            }

            "return nothing on errors" {
                coEvery { apiClient.getTasks() } returns NetworkResult.Error(Exception(), true)
                repository.retrieveTasks(null) shouldBe null
            }
        }

        "scoreTask" should {
            fun respond(direction: String) {
                coEvery { apiClient.scoreTask("1", direction) } returns
                    NetworkResult.Success(
                        TaskDirectionData().apply {
                            delta = 1.5f
                            hp = 40.0
                            exp = 12.0
                            mp = 5.0
                            gp = 7.0
                            lvl = 3
                        },
                        true,
                    )
            }

            "count up and down on habits" {
                respond("up")
                respond("down")
                val habit = task("1").apply { value = 1.0 }
                repository.scoreTask(null, habit, TaskDirection.UP)
                habit.counterUp shouldBe 1
                habit.value shouldBe 2.5
                repository.scoreTask(null, habit, TaskDirection.DOWN)
                habit.counterDown shouldBe 1
                habit.counterUp shouldBe 1
            }

            "update completion and streak of dailies" {
                respond("up")
                respond("down")
                val daily = task("1", TaskType.DAILY).apply { streak = 4 }
                repository.scoreTask(null, daily, TaskDirection.UP)
                daily.completed shouldBe true
                daily.streak shouldBe 5
                repository.scoreTask(null, daily, TaskDirection.DOWN)
                daily.completed shouldBe false
                daily.streak shouldBe 4
            }

            "return the difference and save the new stats" {
                respond("up")
                val user =
                    User().apply {
                        stats =
                            Stats().apply {
                                hp = 50.0
                                exp = 10.0
                                mp = 5.0
                                gp = 3.0
                                lvl = 3
                            }
                    }
                val result = repository.scoreTask(user, task("1"), TaskDirection.UP)
                result?.healthDelta shouldBe -10.0
                result?.experienceDelta shouldBe 2.0
                result?.goldDelta shouldBe 4.0
                result?.hasLeveledUp shouldBe false
                val savedStats = userLocalRepository.getUser().value?.stats
                savedStats?.hp shouldBe 40.0
                savedStats?.gp shouldBe 7.0
            }

            "not change the task if scoring failed" {
                coEvery { apiClient.scoreTask("1", "up") } returns NetworkResult.Error(Exception(), true)
                val daily = task("1", TaskType.DAILY).apply { streak = 4 }
                repository.scoreTask(null, daily, TaskDirection.UP) shouldBe null
                daily.completed shouldBe false
                daily.streak shouldBe 4
            }

            "skip tasks that were never saved" {
                repository.scoreTask(null, Task(), TaskDirection.UP) shouldBe null
                coVerify(exactly = 0) { apiClient.scoreTask(any(), any()) }
            }
        }

        "createTask" should {
            "add the task from the server at the top" {
                coEvery { apiClient.getTasks() } returns NetworkResult.Success(tasks(task("1")), true)
                repository.retrieveTasks(null)
                val draft = Task()
                coEvery { apiClient.createTask(draft) } returns NetworkResult.Success(task("2"), true)
                repository.createTask(draft)
                repository.getTasks(TaskType.HABIT).first().map { it.id } shouldBe listOf("2", "1")
            }
        }

        "getTask" should {
            "find tasks by id and return nothing without one" {
                coEvery { apiClient.getTasks() } returns NetworkResult.Success(tasks(task("1")), true)
                repository.retrieveTasks(null)
                repository.getTask("1").first()?.id shouldBe "1"
                repository.getTask(null).toList() shouldBe emptyList()
            }
        }

        "task counts" should {
            "only include open tasks in the active counts and reset when cleared" {
                val done = task("2", TaskType.TODO).apply { completed = true }
                coEvery { apiClient.getTasks() } returns NetworkResult.Success(tasks(task("1", TaskType.TODO), done), true)
                repository.retrieveTasks(null)
                repository.getTaskCounts().first()["todo"] shouldBe 2
                repository.getActiveTaskCounts().first()["todo"] shouldBe 1
                repository.clearData()
                repository.getTaskCounts().first()["todo"] shouldBe 0
            }
        }
    })
