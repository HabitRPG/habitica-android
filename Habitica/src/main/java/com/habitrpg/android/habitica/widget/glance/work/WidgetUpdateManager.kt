package com.habitrpg.android.habitica.widget.glance.work

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import com.habitrpg.android.habitica.widget.AvatarWidgetProvider
import com.habitrpg.android.habitica.widget.glance.data.HabitButtonWidgetCache
import com.habitrpg.android.habitica.widget.glance.data.WidgetAuth
import com.habitrpg.android.habitica.widget.glance.data.WidgetStateStore
import com.habitrpg.android.habitica.widget.glance.data.loadDailiesCountStateOrNull
import com.habitrpg.android.habitica.widget.glance.data.loadStatsStateOrNull
import com.habitrpg.android.habitica.widget.glance.data.loadTaskListStateOrNull
import com.habitrpg.android.habitica.widget.glance.data.widgetEntryPoint
import com.habitrpg.android.habitica.widget.glance.state.WidgetStateWriter
import com.habitrpg.android.habitica.widget.glance.widgets.AvatarStatsGlanceWidget
import com.habitrpg.android.habitica.widget.glance.widgets.DailiesCountGlanceWidget
import com.habitrpg.android.habitica.widget.glance.widgets.DailyTaskListGlanceWidget
import com.habitrpg.android.habitica.widget.glance.widgets.HabitButtonGlanceWidget
import com.habitrpg.android.habitica.widget.glance.widgets.TodoTaskListGlanceWidget
import com.habitrpg.common.habitica.helpers.ExceptionHandler
import com.habitrpg.shared.habitica.models.tasks.TaskType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object WidgetUpdateManager {
    private const val DEBOUNCE_MS = 250L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null

    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    fun start(context: Context) {
        if (job?.isActive == true) return
        val appContext = context.applicationContext
        job =
            scope.launch(ExceptionHandler.coroutine()) {
                val entry = widgetEntryPoint(appContext)
                entry
                    .userRepository()
                    .getUser()
                    .flatMapLatest { user ->
                        if (user == null) {
                            flowOf(Unit)
                        } else {
                            val repo = entry.taskRepository()
                            val flows =
                                listOf(
                                    repo.getTasks(TaskType.DAILY, user.id, emptyArray()),
                                    repo.getTasks(TaskType.TODO, user.id, emptyArray()),
                                    repo.getTasks(TaskType.HABIT, user.id, emptyArray()),
                                )
                            combine(flows) { Unit }
                        }
                    }.debounce(DEBOUNCE_MS)
                    .collectLatest {
                        if (WidgetAuth.isLoggedIn(appContext)) {
                            runCatching { updateWidgets(appContext) }
                        }
                    }
            }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    suspend fun updateWidgets(context: Context) {
        updateStats(context)
        updateTaskLists(context)
        updateDailiesCount(context)
        updateHabitButtons(context)
        AvatarWidgetProvider.renderAll(context)
    }

    suspend fun updateHabitButtons(context: Context) {
        val widget = HabitButtonGlanceWidget()
        val manager = GlanceAppWidgetManager(context)
        val entry = widgetEntryPoint(context)
        val config = WidgetStateStore.renderConfig(context)
        manager.getGlanceIds(widget.javaClass).forEach { id ->
            val taskId =
                getAppWidgetState(context, PreferencesGlanceStateDefinition, id)[HabitButtonWidgetCache.KEY_TASK_ID]
                    ?.takeIf { it.isNotEmpty() } ?: return@forEach
            val task =
                withContext(Dispatchers.Main) {
                    entry.taskRepository().getTask(taskId).firstOrNull()
                } ?: return@forEach
            val up = task.up == true
            val down = task.down == true
            withContext(NonCancellable) {
                var changed = false
                WidgetStateWriter.edit(context, id) { prefs ->
                    if (prefs[HabitButtonWidgetCache.KEY_TEXT] != task.text ||
                        prefs[HabitButtonWidgetCache.KEY_VALUE] != task.value ||
                        prefs[HabitButtonWidgetCache.KEY_UP] != up ||
                        prefs[HabitButtonWidgetCache.KEY_DOWN] != down
                    ) {
                        prefs[HabitButtonWidgetCache.KEY_TASK_ID] = task.id ?: taskId
                        prefs[HabitButtonWidgetCache.KEY_TEXT] = task.text
                        prefs[HabitButtonWidgetCache.KEY_VALUE] = task.value
                        prefs[HabitButtonWidgetCache.KEY_UP] = up
                        prefs[HabitButtonWidgetCache.KEY_DOWN] = down
                        changed = true
                    }
                    if (prefs[WidgetStateStore.renderConfigKey] != config) {
                        prefs[WidgetStateStore.renderConfigKey] = config
                        changed = true
                    }
                }
                if (changed) widget.update(context, id)
            }
        }
    }

    suspend fun updateStats(context: Context) {
        val state = loadStatsStateOrNull(context) ?: return
        commit(
            context,
            AvatarStatsGlanceWidget(),
            WidgetStateStore.statsKey,
            WidgetStateStore.encodeStats(state),
        )
    }

    suspend fun updateTaskLists(context: Context) {
        loadTaskListStateOrNull(context, TaskType.DAILY)?.let {
            commit(
                context,
                DailyTaskListGlanceWidget(),
                WidgetStateStore.taskListKey,
                WidgetStateStore.encodeTaskList(it),
            )
        }
        loadTaskListStateOrNull(context, TaskType.TODO)?.let {
            commit(
                context,
                TodoTaskListGlanceWidget(),
                WidgetStateStore.taskListKey,
                WidgetStateStore.encodeTaskList(it),
            )
        }
    }

    suspend fun updateDailiesCount(context: Context) {
        val state = loadDailiesCountStateOrNull(context) ?: return
        commit(
            context,
            DailiesCountGlanceWidget(),
            WidgetStateStore.dailiesCountKey,
            WidgetStateStore.encodeDailiesCount(state),
        )
    }

    suspend fun markTaskCompleted(
        context: Context,
        taskId: String,
    ) {
        val wasDaily = removeFromList(context, DailyTaskListGlanceWidget(), taskId)
        removeFromList(context, TodoTaskListGlanceWidget(), taskId)
        if (wasDaily) incrementDailiesCompleted(context)
    }

    private suspend fun commit(
        context: Context,
        widget: GlanceAppWidget,
        key: Preferences.Key<String>,
        json: String,
    ) {
        val manager = GlanceAppWidgetManager(context)
        val config = WidgetStateStore.renderConfig(context)
        manager.getGlanceIds(widget.javaClass).forEach { id ->
            withContext(NonCancellable) {
                var changed = false
                WidgetStateWriter.edit(context, id) { prefs ->
                    if (prefs[key] != json) {
                        prefs[key] = json
                        changed = true
                    }
                    if (prefs[WidgetStateStore.renderConfigKey] != config) {
                        prefs[WidgetStateStore.renderConfigKey] = config
                        changed = true
                    }
                }
                if (changed) widget.update(context, id)
            }
        }
    }

    private suspend fun removeFromList(
        context: Context,
        widget: GlanceAppWidget,
        taskId: String,
    ): Boolean {
        val manager = GlanceAppWidgetManager(context)
        var removedAny = false
        manager.getGlanceIds(widget.javaClass).forEach { id ->
            withContext(NonCancellable) {
                var changed = false
                WidgetStateWriter.edit(context, id) { prefs ->
                    val current = WidgetStateStore.taskListFrom(prefs) ?: return@edit
                    if (current.tasks.any { it.id == taskId }) {
                        val next = current.copy(tasks = current.tasks.filterNot { it.id == taskId })
                        prefs[WidgetStateStore.taskListKey] = WidgetStateStore.encodeTaskList(next)
                        changed = true
                    }
                }
                if (changed) {
                    removedAny = true
                    widget.update(context, id)
                }
            }
        }
        return removedAny
    }

    private suspend fun incrementDailiesCompleted(context: Context) {
        val widget = DailiesCountGlanceWidget()
        val manager = GlanceAppWidgetManager(context)
        manager.getGlanceIds(widget.javaClass).forEach { id ->
            withContext(NonCancellable) {
                var changed = false
                WidgetStateWriter.edit(context, id) { prefs ->
                    val current = WidgetStateStore.dailiesCountFrom(prefs) ?: return@edit
                    val nextCompleted = (current.completed + 1).coerceAtMost(current.totalDue)
                    if (nextCompleted != current.completed) {
                        prefs[WidgetStateStore.dailiesCountKey] =
                            WidgetStateStore.encodeDailiesCount(current.copy(completed = nextCompleted))
                        changed = true
                    }
                }
                if (changed) widget.update(context, id)
            }
        }
    }
}
