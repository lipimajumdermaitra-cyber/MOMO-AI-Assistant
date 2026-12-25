package com.momo.assistant.memory

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Persistent short-term, long-term, and workflow memory for MOMO AI.
 * Automatically blocks passwords, OTPs, and API tokens from being stored.
 */
object MemoryStore {
    private const val PREFS_NAME = "momo_memory_v1"
    private const val KEY_MEMORIES = "memories_json"
    private const val KEY_TASK_HISTORY = "task_history_json"

    enum class MemoryKind { LONG_TERM, WORKFLOW, PREFERENCE }

    data class MemoryEntry(
        val id: String,
        val kind: MemoryKind,
        val title: String,
        val content: String,
        val createdAt: Long,
        val updatedAt: Long
    )

    private val secretPattern = Regex(
        "(otp|password|passwd|pin|cvv|secret|api[_\\s-]?key|bearer|sk_[A-Za-z0-9_-]{8,}|AIza[A-Za-z0-9_-]{10,}|ghp_[A-Za-z0-9]{10,})",
        RegexOption.IGNORE_CASE
    )

    fun containsSensitiveSecret(text: String): Boolean = secretPattern.containsMatchIn(text)

    fun listMemories(context: Context): List<MemoryEntry> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_MEMORIES, "[]") ?: "[]"
        return parseMemoriesJson(raw)
    }

    fun storeMemory(
        context: Context,
        title: String,
        content: String,
        kind: MemoryKind = MemoryKind.LONG_TERM
    ): Result<MemoryEntry> {
        val cleanTitle = title.trim()
        val cleanContent = content.trim()
        if (cleanTitle.isBlank() || cleanContent.isBlank()) {
            return Result.failure(IllegalArgumentException("Memory title and content cannot be empty."))
        }
        if (containsSensitiveSecret("$cleanTitle $cleanContent")) {
            return Result.failure(SecurityException("Blocked: passwords, OTPs, or API secrets cannot be stored in memory."))
        }
        val now = System.currentTimeMillis()
        val entry = MemoryEntry(
            id = UUID.randomUUID().toString(),
            kind = kind,
            title = cleanTitle.take(120),
            content = cleanContent.take(1200),
            createdAt = now,
            updatedAt = now
        )
        val updated = (listMemories(context) + entry).takeLast(120)
        saveMemories(context, updated)
        return Result.success(entry)
    }

    fun updateMemory(context: Context, id: String, newTitle: String, newContent: String): Boolean {
        if (containsSensitiveSecret("$newTitle $newContent")) return false
        val list = listMemories(context).map { item ->
            if (item.id == id) {
                item.copy(
                    title = newTitle.trim().take(120),
                    content = newContent.trim().take(1200),
                    updatedAt = System.currentTimeMillis()
                )
            } else item
        }
        saveMemories(context, list)
        return true
    }

    fun deleteMemory(context: Context, id: String) {
        saveMemories(context, listMemories(context).filterNot { it.id == id })
    }

    fun searchMemories(context: Context, query: String): List<MemoryEntry> {
        val q = query.trim().lowercase()
        if (q.isBlank()) return listMemories(context)
        return listMemories(context).filter {
            it.title.lowercase().contains(q) || it.content.lowercase().contains(q)
        }
    }

    fun recordTaskHistory(context: Context, summary: String) {
        if (summary.isBlank() || containsSensitiveSecret(summary)) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val arr = runCatching { JSONArray(prefs.getString(KEY_TASK_HISTORY, "[]") ?: "[]") }.getOrElse { JSONArray() }
        arr.put(JSONObject().put("ts", System.currentTimeMillis()).put("summary", summary.take(300)))
        val trimmed = JSONArray()
        val start = (arr.length() - 40).coerceAtLeast(0)
        for (i in start until arr.length()) trimmed.put(arr.get(i))
        prefs.edit().putString(KEY_TASK_HISTORY, trimmed.toString()).apply()
    }

    fun getTaskHistory(context: Context): List<String> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_TASK_HISTORY, "[]") ?: "[]"
        val arr = runCatching { JSONArray(raw) }.getOrElse { JSONArray() }
        return buildList {
            for (i in arr.length() - 1 downTo 0) {
                val obj = arr.optJSONObject(i) ?: continue
                add(obj.optString("summary"))
            }
        }
    }

    private fun saveMemories(context: Context, list: List<MemoryEntry>) {
        val arr = JSONArray()
        list.forEach { m ->
            arr.put(
                JSONObject()
                    .put("id", m.id)
                    .put("kind", m.kind.name)
                    .put("title", m.title)
                    .put("content", m.content)
                    .put("createdAt", m.createdAt)
                    .put("updatedAt", m.updatedAt)
            )
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_MEMORIES, arr.toString()).apply()
    }

    fun parseMemoriesJson(raw: String): List<MemoryEntry> = runCatching {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val kind = runCatching { MemoryKind.valueOf(obj.optString("kind")) }.getOrDefault(MemoryKind.LONG_TERM)
                add(
                    MemoryEntry(
                        id = obj.optString("id"),
                        kind = kind,
                        title = obj.optString("title"),
                        content = obj.optString("content"),
                        createdAt = obj.optLong("createdAt"),
                        updatedAt = obj.optLong("updatedAt")
                    )
                )
            }
        }
    }.getOrDefault(emptyList())
}
