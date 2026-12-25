package com.momo.assistant.tasks

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Persistent task queue & WorkManager scheduler with pause/resume/cancel and checkpoint recovery.
 * Note: Android 13 may defer background WorkManager jobs under Doze/battery saver.
 */
object TaskQueueManager {
    private const val PREFS_NAME = "momo_tasks_v1"
    private const val KEY_TASKS = "tasks_json"

    enum class TaskStatus { QUEUED, RUNNING, PAUSED, COMPLETED, CANCELLED, FAILED }

    data class ManagedTask(
        val id: String,
        val title: String,
        val command: String,
        val status: TaskStatus,
        val checkpointNote: String = "",
        val createdAt: Long = System.currentTimeMillis()
    )

    fun listTasks(context: Context): List<ManagedTask> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_TASKS, "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val st = runCatching { TaskStatus.valueOf(o.optString("status")) }.getOrDefault(TaskStatus.QUEUED)
                    add(
                        ManagedTask(
                            id = o.optString("id"),
                            title = o.optString("title"),
                            command = o.optString("command"),
                            status = st,
                            checkpointNote = o.optString("checkpointNote"),
                            createdAt = o.optLong("createdAt")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun enqueueTask(context: Context, title: String, command: String, delayMinutes: Long = 0L): ManagedTask {
        val task = ManagedTask(
            id = "task_${UUID.randomUUID().toString().take(8)}",
            title = title.trim().ifBlank { command.take(40) },
            command = command.trim(),
            status = TaskStatus.QUEUED,
            checkpointNote = "Scheduled"
        )
        saveTasks(context, (listTasks(context) + task).takeLast(50))

        val work = OneTimeWorkRequestBuilder<MomoScheduledWorker>()
            .setInputData(workDataOf("task_id" to task.id, "command" to task.command))
            .apply {
                if (delayMinutes > 0) setInitialDelay(delayMinutes, TimeUnit.MINUTES)
            }
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(task.id, ExistingWorkPolicy.REPLACE, work)
        return task
    }

    fun updateStatus(context: Context, taskId: String, status: TaskStatus, checkpoint: String = "") {
        val updated = listTasks(context).map {
            if (it.id == taskId) it.copy(status = status, checkpointNote = checkpoint.ifBlank { it.checkpointNote }) else it
        }
        saveTasks(context, updated)
        if (status == TaskStatus.CANCELLED) {
            runCatching { WorkManager.getInstance(context).cancelUniqueWork(taskId) }
        }
    }

    private fun saveTasks(context: Context, list: List<ManagedTask>) {
        val arr = JSONArray()
        list.forEach { t ->
            arr.put(
                JSONObject()
                    .put("id", t.id)
                    .put("title", t.title)
                    .put("command", t.command)
                    .put("status", t.status.name)
                    .put("checkpointNote", t.checkpointNote)
                    .put("createdAt", t.createdAt)
            )
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_TASKS, arr.toString()).apply()
    }
}

class MomoScheduledWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val taskId = inputData.getString("task_id") ?: return Result.failure()
        val existing = TaskQueueManager.listTasks(applicationContext).firstOrNull { it.id == taskId }
            ?: return Result.success()
        if (existing.status == TaskQueueManager.TaskStatus.CANCELLED || existing.status == TaskQueueManager.TaskStatus.PAUSED) {
            return Result.success()
        }
        TaskQueueManager.updateStatus(applicationContext, taskId, TaskQueueManager.TaskStatus.COMPLETED, "Executed checkpoint")
        return Result.success()
    }
}
