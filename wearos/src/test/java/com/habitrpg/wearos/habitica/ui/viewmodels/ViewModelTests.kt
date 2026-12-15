package com.habitrpg.wearos.habitica.ui.viewmodels

import android.content.SharedPreferences
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import com.google.android.gms.wearable.MessageEvent
import com.habitrpg.shared.habitica.models.responses.TaskDirection
import com.habitrpg.shared.habitica.models.responses.TaskScoringResult
import com.habitrpg.shared.habitica.models.tasks.Frequency
import com.habitrpg.shared.habitica.models.tasks.TaskType
import com.habitrpg.wearos.habitica.data.ApiClient
import com.habitrpg.wearos.habitica.data.repositories.TaskRepository
import com.habitrpg.wearos.habitica.data.repositories.UserRepository
import com.habitrpg.wearos.habitica.managers.AppStateManager
import com.habitrpg.wearos.habitica.models.tasks.Task
import com.habitrpg.wearos.habitica.models.user.User
import com.habitrpg.wearos.habitica.util.ExceptionHandlerBuilder
import io.kotest.core.spec.style.WordSpec
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class ViewModelTests :
    WordSpec({
        lateinit var userRepository: UserRepository
        lateinit var taskRepository: TaskRepository
        lateinit var preferences: SharedPreferences
        lateinit var editor: SharedPreferences.Editor
        lateinit var apiClient: ApiClient
        lateinit var appStateManager: AppStateManager
        lateinit var exceptionBuilder: ExceptionHandlerBuilder

        fun task(
            id: String,
            type: TaskType,
            completed: Boolean = false,
            isDue: Boolean? = true,
        ) = Task().apply {
            this.id = id
            this.type = type
            this.completed = completed
            this.isDue = isDue
        }

        beforeEach {
            Dispatchers.setMain(UnconfinedTestDispatcher())
            mockkStatic(Log::class)
            every { Log.e(any(), any(), any()) } returns 0
            userRepository = mockk(relaxed = true) { every { getUser() } returns MutableStateFlow(User()) }
            taskRepository = mockk(relaxed = true)
            editor = mockk(relaxed = true) { every { putString(any(), any()) } returns this }
            preferences =
                mockk {
                    every { edit() } returns editor
                    every { getString(any(), any()) } returns null
                }
            apiClient = mockk(relaxed = true)
            appStateManager = AppStateManager()
            exceptionBuilder = ExceptionHandlerBuilder(appStateManager)
        }
        afterEach {
            unmockkStatic(Log::class)
            Dispatchers.resetMain()
        }

        "TaskListViewModel" should {
            fun viewModel(
                type: TaskType,
                vararg tasks: Task,
            ): TaskListViewModel {
                every { taskRepository.getTasks(type) } returns flowOf(tasks.toList())
                return TaskListViewModel(
                    SavedStateHandle(mapOf("task_type" to type.value)),
                    taskRepository,
                    userRepository,
                    preferences,
                    exceptionBuilder,
                    appStateManager,
                )
            }

            "show all habits" {
                val habits = arrayOf(task("1", TaskType.HABIT), task("2", TaskType.HABIT))
                val viewModel = viewModel(TaskType.HABIT, *habits)
                viewModel.tasks.first() shouldBe habits.toList()
                viewModel.taskCount.value shouldBe 2
            }

            "move completed dailies below a header and hide dailies that are not due" {
                val done = task("1", TaskType.DAILY, completed = true)
                val open = task("2", TaskType.DAILY)
                val notDue = task("3", TaskType.DAILY, isDue = false)
                val viewModel = viewModel(TaskType.DAILY, done, open, notDue)
                viewModel.tasks.first() shouldBe listOf(open, "Done today", done)
                viewModel.taskCount.value shouldBe 1
            }

            "show no header without completed dailies" {
                val open = task("1", TaskType.DAILY)
                viewModel(TaskType.DAILY, open).tasks.first() shouldBe listOf(open)
            }

            "list to dos completed today below a header" {
                val open = task("1", TaskType.TODO)
                val done = task("2", TaskType.TODO)
                val viewModel = viewModel(TaskType.TODO, open)
                coEvery { taskRepository.scoreTask(any(), done, TaskDirection.UP) } returns TaskScoringResult()
                viewModel.scoreTask(done, TaskDirection.UP) {}
                viewModel.tasks.first() shouldBe listOf(open, "Done today", done)
                viewModel.taskCount.value shouldBe 1

                viewModel.scoreTask(done, TaskDirection.DOWN) {}
                viewModel.tasks.first() shouldBe listOf(open)
            }

            "not list a to do as completed if scoring failed" {
                val todo = task("1", TaskType.TODO)
                val viewModel = viewModel(TaskType.TODO, todo)
                coEvery { taskRepository.scoreTask(any(), todo, any()) } throws Exception("offline")
                viewModel.scoreTask(todo, TaskDirection.UP) {}
                viewModel.completedToDos shouldBe emptyList()
                viewModel.errorValues.value?.title shouldBe "offline"
            }

            "reload the user after a level up" {
                val habit = task("1", TaskType.HABIT)
                val viewModel = viewModel(TaskType.HABIT, habit)
                val scoringResult = TaskScoringResult(hasLeveledUp = true)
                coEvery { taskRepository.scoreTask(any(), habit, TaskDirection.UP) } returns scoringResult
                var result: TaskScoringResult? = null
                viewModel.scoreTask(habit, TaskDirection.UP) { result = it }
                result shouldBe scoringResult
                coVerify { userRepository.retrieveUser() }
            }
        }

        "RYAViewModel" should {
            val open = task("1", TaskType.DAILY)

            fun viewModel(): RYAViewModel {
                every { taskRepository.getTasks(TaskType.DAILY) } returns
                    flowOf(listOf(open, task("2", TaskType.DAILY, completed = true), task("3", TaskType.DAILY, isDue = false)))
                return RYAViewModel(userRepository, taskRepository, preferences, exceptionBuilder, appStateManager)
            }

            "only show open dailies that were due" {
                viewModel().tasks.value shouldBe listOf(open)
            }

            "score checked dailies before running cron" {
                val viewModel = viewModel()
                viewModel.tappedTask(open)
                viewModel.areAllTasksCompleted(listOf(open)) shouldBe true
                var finished = false
                viewModel.runCron { finished = it }
                finished shouldBe true
                viewModel.hasRunCron shouldBe true
                appStateManager.isLoading.value shouldBe false
                coVerifyOrder {
                    taskRepository.scoreTask(null, open, TaskDirection.UP)
                    userRepository.runCron()
                    userRepository.retrieveUser(true)
                }
                verify { editor.putString("to_do_tasks", null) }
                open.completed = false
            }

            "not score dailies that were unchecked again" {
                val viewModel = viewModel()
                viewModel.tappedTask(open)
                viewModel.tappedTask(open)
                viewModel.runCron {}
                coVerify(exactly = 0) { taskRepository.scoreTask(any(), any(), any()) }
                coVerify { userRepository.runCron() }
            }
        }

        "TaskFormViewModel" should {
            fun viewModel() = TaskFormViewModel(userRepository, taskRepository, exceptionBuilder, appStateManager)

            "create a task with defaults" {
                val created = slot<Task>()
                coEvery { taskRepository.createTask(capture(created)) } returns Unit
                viewModel().saveTask("Water plants", TaskType.DAILY)
                created.captured.text shouldBe "Water plants"
                created.captured.type shouldBe TaskType.DAILY
                created.captured.frequency shouldBe Frequency.DAILY
                created.captured.everyX shouldBe 1
                created.captured.priority shouldBe 1f
            }

            "ignore blank text and missing types" {
                viewModel().saveTask("  ", TaskType.DAILY)
                viewModel().saveTask(null, TaskType.DAILY)
                viewModel().saveTask("Text", null)
                coVerify(exactly = 0) { taskRepository.createTask(any()) }
            }
        }

        "SettingsViewModel" should {
            fun viewModel() = SettingsViewModel(userRepository, taskRepository, exceptionBuilder, apiClient, preferences, appStateManager)

            "remove all data on logout" {
                viewModel().logout()
                verify {
                    editor.clear()
                    apiClient.updateAuthenticationCredentials(null, null)
                    userRepository.clearData()
                    taskRepository.clearData()
                }
            }

            "reload everything on resync" {
                viewModel().resyncData()
                coVerifyOrder {
                    userRepository.retrieveUser(true)
                    taskRepository.retrieveTasks(any(), true)
                }
                appStateManager.isLoading.value shouldBe false
            }

            "stop loading if the resync fails" {
                coEvery { userRepository.retrieveUser(true) } throws Exception("offline")
                val viewModel = viewModel()
                viewModel.resyncData()
                appStateManager.isLoading.value shouldBe false
                viewModel.errorValues.value?.title shouldBe "offline"
            }
        }

        "MainViewModel" should {
            "refresh the user at most every five minutes" {
                val viewModel = MainViewModel(userRepository, taskRepository, exceptionBuilder, appStateManager)
                viewModel.periodicUserRefresh()
                viewModel.periodicUserRefresh()
                coVerify(exactly = 1) { userRepository.retrieveUser(true) }
            }
        }

        "SplashViewModel" should {
            fun receive(
                data: String,
                path: String = "/auth",
            ): Boolean? {
                val viewModel =
                    SplashViewModel(userRepository, taskRepository, exceptionBuilder, apiClient, preferences, null, appStateManager)
                var result: Boolean? = null
                viewModel.onLoginCompleted = { result = it }
                viewModel.onMessageReceived(
                    mockk<MessageEvent> {
                        every { this@mockk.path } returns path
                        every { this@mockk.data } returns data.toByteArray()
                    },
                )
                return result
            }

            "log in with the credentials from the phone" {
                receive("user-1:api-key") shouldBe true
                verify {
                    apiClient.updateAuthenticationCredentials("user-1", "api-key")
                    editor.putString("UserID", "user-1")
                    editor.putString("APIToken", "api-key")
                }
                coVerify { userRepository.retrieveUser() }
            }

            "fail on malformed credentials" {
                receive("nonsense") shouldBe false
                verify(exactly = 0) { apiClient.updateAuthenticationCredentials(any(), any()) }
            }

            "ignore blank credentials and other messages" {
                receive(":") shouldBe null
                receive("user-1:api-key", "/other") shouldBe null
                verify(exactly = 0) { apiClient.updateAuthenticationCredentials(any(), any()) }
            }
        }
    })
