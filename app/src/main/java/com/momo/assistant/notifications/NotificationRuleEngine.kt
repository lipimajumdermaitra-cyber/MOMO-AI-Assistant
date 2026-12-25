package com.momo.assistant.notifications

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Notification automation rules inspired by Buddy Android.
 * Matches incoming notifications (e.g. WhatsApp/Gmail) by app + keyword and prepares a reply
 * with Ask-First (default), Countdown, or Auto mode.
 */
object NotificationRuleEngine {
    private const val PREFS_NAME = "momo_notif_rules_v1"
    private const val KEY_RULES = "rules_json"
    private const val KEY_MATCHES = "recent_matches_json"

    enum class RuleMode { ASK_FIRST, COUNTDOWN, AUTO }

    data class NotificationRule(
        val id: String,
        val name: String,
        val appKeyword: String,
        val textKeyword: String,
        val replyTemplate: String,
        val mode: RuleMode = RuleMode.ASK_FIRST,
        val enabled: Boolean = true
    )

    fun listRules(context: Context): List<NotificationRule> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_RULES, "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val mode = runCatching { RuleMode.valueOf(o.optString("mode")) }.getOrDefault(RuleMode.ASK_FIRST)
                    add(
                        NotificationRule(
                            id = o.optString("id"),
                            name = o.optString("name"),
                            appKeyword = o.optString("appKeyword"),
                            textKeyword = o.optString("textKeyword"),
                            replyTemplate = o.optString("replyTemplate"),
                            mode = mode,
                            enabled = o.optBoolean("enabled", true)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun addRule(
        context: Context,
        name: String,
        appKeyword: String,
        textKeyword: String,
        replyTemplate: String,
        mode: RuleMode = RuleMode.ASK_FIRST
    ): Result<NotificationRule> {
        if (name.isBlank() || textKeyword.isBlank() || replyTemplate.isBlank()) {
            return Result.failure(IllegalArgumentException("Rule name, keyword, and reply template are required."))
        }
        val rule = NotificationRule(
            id = "rule_${UUID.randomUUID().toString().take(8)}",
            name = name.trim().take(80),
            appKeyword = appKeyword.trim().lowercase(),
            textKeyword = textKeyword.trim().lowercase(),
            replyTemplate = replyTemplate.trim().take(300),
            mode = mode,
            enabled = true
        )
        saveRules(context, (listRules(context) + rule).takeLast(30))
        return Result.success(rule)
    }

    fun toggleRule(context: Context, ruleId: String, enabled: Boolean) {
        saveRules(context, listRules(context).map { if (it.id == ruleId) it.copy(enabled = enabled) else it })
    }

    fun deleteRule(context: Context, ruleId: String) {
        saveRules(context, listRules(context).filterNot { it.id == ruleId })
    }

    fun findMatchingRule(
        rules: List<NotificationRule>,
        appLabel: String,
        packageName: String,
        title: String,
        text: String
    ): NotificationRule? {
        val appHay = "$appLabel $packageName".lowercase()
        val textHay = "$title $text".lowercase()
        return rules.firstOrNull { rule ->
            rule.enabled &&
                (rule.appKeyword.isBlank() || appHay.contains(rule.appKeyword.lowercase())) &&
                textHay.contains(rule.textKeyword.lowercase())
        }
    }

    fun recordMatch(context: Context, rule: NotificationRule, sender: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val arr = runCatching { JSONArray(prefs.getString(KEY_MATCHES, "[]") ?: "[]") }.getOrElse { JSONArray() }
        arr.put("Rule '${rule.name}' matched '$sender' (${rule.mode.name})")
        val trimmed = JSONArray()
        val start = (arr.length() - 20).coerceAtLeast(0)
        for (i in start until arr.length()) trimmed.put(arr.get(i))
        prefs.edit().putString(KEY_MATCHES, trimmed.toString()).apply()
    }

    private fun saveRules(context: Context, list: List<NotificationRule>) {
        val arr = JSONArray()
        list.forEach { r ->
            arr.put(
                JSONObject()
                    .put("id", r.id)
                    .put("name", r.name)
                    .put("appKeyword", r.appKeyword)
                    .put("textKeyword", r.textKeyword)
                    .put("replyTemplate", r.replyTemplate)
                    .put("mode", r.mode.name)
                    .put("enabled", r.enabled)
            )
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_RULES, arr.toString()).apply()
    }
}
