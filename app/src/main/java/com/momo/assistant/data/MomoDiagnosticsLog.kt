package com.momo.assistant.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Lightweight in-memory local execution & error trace buffer (inspired by OpenJarvis local trace data).
 * Redacts any API keys or secrets before storing so it is safe for UI display and optional bug reports.
 */
object MomoDiagnosticsLog {
    private const val MAX_ENTRIES = 30
    private val entries = CopyOnWriteArrayList<String>()
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)

    private val secretRegex = Regex(
        "(sk_[A-Za-z0-9_-]{8,}|AIza[A-Za-z0-9_-]{10,}|gsk_[A-Za-z0-9]{10,}|ghp_[A-Za-z0-9]{10,}|Bearer\\s+\\S+)",
        RegexOption.IGNORE_CASE
    )

    fun redact(text: String): String = secretRegex.replace(text, "[REDACTED]")

    fun record(tag: String, message: String) {
        val ts = synchronized(timeFormat) { timeFormat.format(Date()) }
        val clean = redact(message).replace('\n', ' ').take(180)
        entries.add("[$ts][$tag] $clean")
        while (entries.size > MAX_ENTRIES) {
            entries.removeAt(0)
        }
    }

    fun recent(limit: Int = 15): List<String> =
        entries.toList().takeLast(limit).reversed()

    fun exportSummary(limit: Int = 12): String =
        recent(limit).joinToString("\n").ifBlank { "No recent trace events." }

    fun clear() {
        entries.clear()
    }
}
