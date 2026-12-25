package com.momo.assistant.tasks

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Reusable parameterized workflow routines inspired by Buddy Android & Mika AI.
 * Supports `{variable}` blanks (e.g. `{handle}`, `{contact}`, `{message}`) so finished
 * multi-step commands can be replayed in one tap with confirmation guards intact.
 */
object RoutinesManager {
    private const val PREFS_NAME = "momo_routines_v1"
    private const val KEY_ROUTINES = "routines_json"

    data class Routine(
        val id: String,
        val title: String,
        val commandTemplate: String,
        val variables: List<String> = extractVariables(commandTemplate),
        val runCount: Int = 0
    )

    val builtInSamples: List<Routine> = listOf(
        Routine(
            id = "builtin_insta_engage",
            title = "Instagram Follow & Like Latest Reel",
            commandTemplate = "open instagram search {handle} click on profile follow and like latest reel"
        ),
        Routine(
            id = "builtin_whatsapp_ping",
            title = "WhatsApp Quick Check-In",
            commandTemplate = "send whatsapp to {contact} saying {message}"
        ),
        Routine(
            id = "builtin_morning_brief",
            title = "Morning Notifications & Weather",
            commandTemplate = "read my recent notifications and summarize today's plan"
        )
    )

    fun extractVariables(template: String): List<String> =
        Regex("\\{([A-Za-z0-9_]{1,32})\\}")
            .findAll(template)
            .map { it.groupValues[1] }
            .distinct()
            .toList()

    fun fillTemplate(template: String, values: Map<String, String>): String {
        var result = template
        for ((k, v) in values) {
            result = result.replace("{$k}", v.trim())
        }
        return result.trim()
    }

    fun listRoutines(context: Context): List<Routine> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ROUTINES, null)
        if (raw.isNullOrBlank()) return builtInSamples
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val tpl = o.optString("commandTemplate")
                    add(
                        Routine(
                            id = o.optString("id"),
                            title = o.optString("title"),
                            commandTemplate = tpl,
                            variables = extractVariables(tpl),
                            runCount = o.optInt("runCount", 0)
                        )
                    )
                }
            }
        }.getOrDefault(builtInSamples)
    }

    fun saveRoutine(context: Context, title: String, commandTemplate: String): Result<Routine> {
        val cleanTitle = title.trim()
        val cleanTpl = commandTemplate.trim()
        if (cleanTitle.isBlank() || cleanTpl.isBlank()) {
            return Result.failure(IllegalArgumentException("Title and command template are required."))
        }
        val routine = Routine(
            id = "rt_${UUID.randomUUID().toString().take(8)}",
            title = cleanTitle.take(80),
            commandTemplate = cleanTpl.take(500)
        )
        val updated = (listRoutines(context) + routine).takeLast(40)
        persist(context, updated)
        return Result.success(routine)
    }

    fun incrementRunCount(context: Context, routineId: String) {
        val updated = listRoutines(context).map {
            if (it.id == routineId) it.copy(runCount = it.runCount + 1) else it
        }
        persist(context, updated)
    }

    fun deleteRoutine(context: Context, routineId: String) {
        persist(context, listRoutines(context).filterNot { it.id == routineId })
    }

    private fun persist(context: Context, list: List<Routine>) {
        val arr = JSONArray()
        list.forEach { r ->
            arr.put(
                JSONObject()
                    .put("id", r.id)
                    .put("title", r.title)
                    .put("commandTemplate", r.commandTemplate)
                    .put("runCount", r.runCount)
            )
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_ROUTINES, arr.toString()).apply()
    }
}
