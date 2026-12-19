package com.habitrpg.android.habitica.widget.glance.data

import android.content.Context
import com.habitrpg.android.habitica.models.tasks.Task
import com.habitrpg.android.habitica.models.user.User
import com.habitrpg.android.habitica.widget.glance.work.CronBoundaryRefreshWorker
import com.habitrpg.common.habitica.helpers.ExceptionHandler
import com.habitrpg.common.habitica.helpers.NumberAbbreviator
import com.habitrpg.shared.habitica.models.tasks.TaskType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class StatsWidgetState(
    val hp: Float,
    @SerialName("maxHp")
    val maxHealth: Float,
    val exp: Float,
    val toNextLevel: Float,
    val mp: Float,
    @SerialName("maxMp")
    val maxMP: Float,
    @SerialName("level")
    val lvl: Int,
    val goldText: String,
    val gemsText: String,
    val hourglassesText: String,
    val hourglassCount: Int,
    val showMp: Boolean,
    @SerialName("className")
    val habitClass: String? = null,
    val avatarBitmapPath: String? = null,
    @SerialName("userId")
    val userID: String? = null,
) {
    val hpText: String get() = hp.toInt().toString()
    val maxHealthText: String get() = maxHealth.toInt().toString()
    val expText: String get() = exp.toInt().toString()
    val toNextLevelText: String get() = toNextLevel.toInt().toString()
    val mpText: String get() = mp.toInt().toString()
    val maxMPText: String get() = maxMP.toInt().toString()

    companion object {
        fun fromUser(
            context: Context,
            user: User,
            avatarBitmapPath: String? = null,
        ): StatsWidgetState? {
            val s = user.stats ?: return null
            val gold = (s.gp ?: 0.0)
            val gems = ((user.balance) * 4).toInt()
            val hourglasses = user.hourglassCount
            val classesDisabled = user.preferences?.disableClasses == true
            val showMp = !classesDisabled && s.habitClass != null && (s.lvl ?: 0) >= 10
            return StatsWidgetState(
                hp = (s.hp ?: 0.0).toFloat(),
                maxHealth = (s.maxHealth ?: 50).toFloat(),
                exp = (s.exp ?: 0.0).toFloat(),
                toNextLevel = (s.toNextLevel ?: 50).toFloat(),
                mp = (s.mp ?: 0.0).toFloat(),
                maxMP = (s.maxMP ?: 50).toFloat(),
                lvl = s.lvl ?: 0,
                goldText = NumberAbbreviator.abbreviate(context, gold, numberOfDecimals = 0, minForAbbrevation = 1000),
                gemsText = NumberAbbreviator.abbreviate(context, gems.toDouble(), numberOfDecimals = 0, minForAbbrevation = 1000),
                hourglassesText = hourglasses.toString(),
                hourglassCount = hourglasses,
                showMp = showMp,
                habitClass = if (classesDisabled) null else s.habitClass,
                avatarBitmapPath = avatarBitmapPath,
                userID = user.id,
            )
        }
    }
}

@Serializable
data class TaskListWidgetState(
    val tasks: List<TaskWidgetItem>,
    val needsCron: Boolean,
)

@Serializable
data class TaskWidgetItem(
    val id: String,
    val text: String,
    val value: Double,
    val checklistTotal: Int,
    val checklistDone: Int,
)

fun Task.toWidgetItem(): TaskWidgetItem {
    val list = checklist
    return TaskWidgetItem(
        id = id ?: "",
        text = text,
        value = value,
        checklistTotal = list?.size ?: 0,
        checklistDone = list?.count { it.completed } ?: 0,
    )
}

@Serializable
data class DailiesCountWidgetState(
    val totalDue: Int,
    val completed: Int,
    val needsCron: Boolean,
)

fun computeNeedsCron(
    user: User?,
    now: Long = System.currentTimeMillis(),
): Boolean {
    if (user == null) return false
    if (user.needsCron) return true
    val lastCron = user.lastCron ?: return false
    val dayStart = user.preferences?.dayStart ?: 0
    return lastCron.time < CronBoundaryRefreshWorker.lastDayStartMillis(dayStart, now)
}

suspend fun loadTaskListStateOrNull(
    context: Context,
    taskType: TaskType,
): TaskListWidgetState? =
    withContext(Dispatchers.Main) {
        try {
            val entry = widgetEntryPoint(context)
            entry.taskRepository().refreshLocalData()
            val user = entry.userRepository().getUser().firstOrNull() ?: return@withContext null
            val mirroredGroupIds =
                user.preferences
                    ?.tasks
                    ?.mirrorGroupTasks
                    ?.toTypedArray() ?: emptyArray()
            val raw =
                entry
                    .taskRepository()
                    .getTasks(
                        taskType = taskType,
                        userID = user.id,
                        includedGroupIDs = mirroredGroupIds,
                    ).firstOrNull() ?: return@withContext null
            val visible =
                raw.filter {
                    !it.completed(user.id) && (taskType != TaskType.DAILY || it.isDue == true)
                }
            TaskListWidgetState(
                tasks = visible.map { it.toWidgetItem() },
                needsCron = computeNeedsCron(user),
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (throwable: Throwable) {
            ExceptionHandler.reportError(throwable)
            null
        }
    }

suspend fun loadStatsStateOrNull(context: Context): StatsWidgetState? =
    withContext(Dispatchers.Main) {
        try {
            val user =
                widgetEntryPoint(context).userRepository().getUser().firstOrNull()
                    ?: return@withContext null
            AvatarBitmapCache.refreshIfNeeded(context, user)
            StatsWidgetState.fromUser(
                context = context,
                user = user,
                avatarBitmapPath = AvatarBitmapCache.cachedFile(context).absolutePath,
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (throwable: Throwable) {
            ExceptionHandler.reportError(throwable)
            null
        }
    }

suspend fun loadDailiesCountStateOrNull(context: Context): DailiesCountWidgetState? =
    withContext(Dispatchers.Main) {
        try {
            val entry = widgetEntryPoint(context)
            entry.taskRepository().refreshLocalData()
            val user = entry.userRepository().getUser().firstOrNull() ?: return@withContext null
            val mirroredGroupIds =
                user.preferences
                    ?.tasks
                    ?.mirrorGroupTasks
                    ?.toTypedArray() ?: emptyArray()
            val due =
                (
                    entry
                        .taskRepository()
                        .getTasks(
                            taskType = TaskType.DAILY,
                            userID = user.id,
                            includedGroupIDs = mirroredGroupIds,
                        ).firstOrNull() ?: return@withContext null
                ).filter { it.isDue == true }
            DailiesCountWidgetState(
                totalDue = due.size,
                completed = due.count { it.completed(user.id) },
                needsCron = computeNeedsCron(user),
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (throwable: Throwable) {
            ExceptionHandler.reportError(throwable)
            null
        }
    }
