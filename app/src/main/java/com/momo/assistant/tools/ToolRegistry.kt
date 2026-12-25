package com.momo.assistant.tools

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.provider.Settings
import com.momo.assistant.automation.DeviceControl
import com.momo.assistant.automation.engine.AccessibilityController
import com.momo.assistant.automation.engine.UIHierarchyParser
import com.momo.assistant.memory.MemoryStore
import com.momo.assistant.notifications.MomoNotificationListenerService
import com.momo.assistant.tasks.TaskQueueManager

/**
 * Modular, permission-scoped native tool registry for MOMO AI.
 */
object ToolRegistry {
    data class ToolDescriptor(
        val name: String,
        val category: String,
        val description: String,
        val requiresConfirmation: Boolean = false
    )

    data class ToolResult(
        val ok: Boolean,
        val output: String
    )

    val catalog: List<ToolDescriptor> = listOf(
        ToolDescriptor("screen.read", "SCREEN", "Read visible UI text from current app"),
        ToolDescriptor("screen.capture", "SCREEN", "Capture on-demand screenshot (Android 11+)"),
        ToolDescriptor("screen.describe", "SCREEN", "Summarize structured UI elements on screen"),
        ToolDescriptor("screen.find_element", "SCREEN", "Check if an element/text is visible"),
        ToolDescriptor("ui.tap", "GESTURES", "Tap visible UI element by label"),
        ToolDescriptor("ui.type", "GESTURES", "Type text into editable field"),
        ToolDescriptor("ui.swipe", "GESTURES", "Swipe between coordinates"),
        ToolDescriptor("ui.scroll", "GESTURES", "Scroll forward or backward"),
        ToolDescriptor("ui.long_press", "GESTURES", "Long-press a visible element"),
        ToolDescriptor("ui.back", "GESTURES", "Navigate back"),
        ToolDescriptor("app.launch", "APPLICATIONS", "Launch an installed app"),
        ToolDescriptor("app.list", "APPLICATIONS", "List installed launchable apps"),
        ToolDescriptor("app.get_foreground", "APPLICATIONS", "Detect current foreground package"),
        ToolDescriptor("device.settings_read", "DEVICE", "Read basic device/brightness settings"),
        ToolDescriptor("device.battery_status", "DEVICE", "Read battery percentage and charging state"),
        ToolDescriptor("device.connectivity_status", "DEVICE", "Read Wi-Fi / cellular connectivity"),
        ToolDescriptor("calendar.create", "PRODUCTIVITY", "Create a calendar event", requiresConfirmation = true),
        ToolDescriptor("clipboard.read", "PRODUCTIVITY", "Read clipboard text"),
        ToolDescriptor("clipboard.write", "PRODUCTIVITY", "Write text to clipboard"),
        ToolDescriptor("notification.read", "PRODUCTIVITY", "Read recent notifications"),
        ToolDescriptor("browser.open", "WEB", "Open an HTTPS URL"),
        ToolDescriptor("browser.search", "WEB", "Launch Google web search"),
        ToolDescriptor("memory.store", "MEMORY", "Store user-approved memory"),
        ToolDescriptor("memory.recall", "MEMORY", "List stored memories"),
        ToolDescriptor("memory.search", "MEMORY", "Search stored memories"),
        ToolDescriptor("task.schedule", "SCHEDULING", "Schedule a background task"),
        ToolDescriptor("task.cancel", "SCHEDULING", "Cancel a scheduled task"),
        ToolDescriptor("task.status", "SCHEDULING", "List scheduled task statuses")
    )

    suspend fun invoke(context: Context, toolName: String, arg1: String = "", arg2: String = ""): ToolResult {
        return when (toolName) {
            "screen.read" -> {
                val obs = AccessibilityController.observer.observe(false)
                    ?: return ToolResult(false, "Accessibility service not active.")
                ToolResult(true, obs.visibleText.take(2500))
            }
            "screen.describe" -> {
                val obs = AccessibilityController.observer.observe(false)
                    ?: return ToolResult(false, "Accessibility service not active.")
                ToolResult(true, UIHierarchyParser.summarizeElements(obs.elements))
            }
            "screen.find_element" -> {
                val found = AccessibilityController.verifier.verifyTextVisible(arg1)
                ToolResult(found, if (found) "Element '$arg1' is visible." else "Element '$arg1' not found.")
            }
            "ui.tap" -> {
                val ok = AccessibilityController.gestures.tapElement(arg1)
                ToolResult(ok, if (ok) "Tapped '$arg1'." else "Could not tap '$arg1'.")
            }
            "ui.type" -> {
                val ok = AccessibilityController.gestures.typeText(arg1, submit = arg2.equals("submit", true))
                ToolResult(ok, if (ok) "Typed text." else "No editable field found.")
            }
            "ui.scroll" -> {
                val ok = AccessibilityController.gestures.scroll(arg1.ifBlank { "forward" })
                ToolResult(ok, if (ok) "Scrolled." else "No scrollable container.")
            }
            "ui.long_press" -> {
                val ok = AccessibilityController.gestures.longPress(arg1)
                ToolResult(ok, if (ok) "Long-pressed '$arg1'." else "Long-press failed.")
            }
            "ui.back" -> {
                val ok = AccessibilityController.gestures.back()
                ToolResult(ok, if (ok) "Navigated back." else "Back action failed.")
            }
            "app.launch" -> {
                val (ok, msg) = AccessibilityController.apps.launch(context, arg1)
                ToolResult(ok, msg)
            }
            "app.list" -> {
                val apps = AccessibilityController.apps.listInstalled(context).take(30).joinToString(", ") { it.first }
                ToolResult(true, apps)
            }
            "app.get_foreground" -> {
                val pkg = AccessibilityController.apps.currentForegroundPackage()
                ToolResult(pkg.isNotBlank(), pkg.ifBlank { "Unknown foreground app" })
            }
            "device.battery_status" -> {
                val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
                val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                ToolResult(true, "Battery: $pct%")
            }
            "device.connectivity_status" -> {
                val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                val caps = cm.getNetworkCapabilities(cm.activeNetwork)
                val status = when {
                    caps == null -> "Offline"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi Connected"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular Connected"
                    else -> "Connected"
                }
                ToolResult(true, status)
            }
            "device.settings_read" -> {
                val brightness = runCatching {
                    Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
                }.getOrDefault(-1)
                ToolResult(true, "Screen brightness: $brightness")
            }
            "clipboard.read" -> {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val text = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                ToolResult(true, text.ifBlank { "Clipboard is empty." })
            }
            "clipboard.write" -> {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("MOMO", arg1))
                ToolResult(true, "Copied to clipboard.")
            }
            "notification.read" -> {
                val list = MomoNotificationListenerService.listRecent(6)
                ToolResult(true, list.joinToString("\n") { "${it.appLabel}: ${it.title} - ${it.text}" }.ifBlank { "No recent notifications." })
            }
            "browser.open" -> {
                val uri = android.net.Uri.parse(arg1.trim())
                if (uri.scheme != "https" || uri.host.isNullOrBlank()) {
                    ToolResult(false, "Only valid HTTPS URLs are allowed.")
                } else {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        ToolResult(true, "Opened $arg1")
                    }.getOrElse { ToolResult(false, it.message ?: "Failed to open URL.") }
                }
            }
            "browser.search" -> {
                val query = android.net.Uri.encode(arg1.trim())
                runCatching {
                    val uri = android.net.Uri.parse("https://www.google.com/search?q=$query")
                    context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    ToolResult(true, "Searched Google for '$arg1'")
                }.getOrElse { ToolResult(false, it.message ?: "Failed to open search.") }
            }
            "memory.store" -> {
                MemoryStore.storeMemory(context, arg1, arg2).fold(
                    onSuccess = { ToolResult(true, "Saved memory '${it.title}'.") },
                    onFailure = { ToolResult(false, it.message ?: "Could not save memory.") }
                )
            }
            "memory.recall" -> {
                val all = MemoryStore.listMemories(context).takeLast(10)
                ToolResult(true, all.joinToString("\n") { "• ${it.title}: ${it.content}" }.ifBlank { "No stored memories." })
            }
            "memory.search" -> {
                val matches = MemoryStore.searchMemories(context, arg1)
                ToolResult(true, matches.joinToString("\n") { "• ${it.title}: ${it.content}" }.ifBlank { "No matching memories." })
            }
            "task.schedule" -> {
                val task = TaskQueueManager.enqueueTask(context, arg1, arg2)
                ToolResult(true, "Scheduled ${task.id}: ${task.title}")
            }
            "task.cancel" -> {
                TaskQueueManager.updateStatus(context, arg1, TaskQueueManager.TaskStatus.CANCELLED, "Cancelled by user")
                ToolResult(true, "Cancelled task $arg1")
            }
            "task.status" -> {
                val tasks = TaskQueueManager.listTasks(context).takeLast(8)
                ToolResult(true, tasks.joinToString("\n") { "${it.id} [${it.status}]: ${it.title}" }.ifBlank { "No scheduled tasks." })
            }
            "calendar.create" -> {
                val (ok, msg) = DeviceControl.createCalendarEvent(context, arg1, arg2)
                ToolResult(ok, msg)
            }
            "screen.capture" -> {
                val obs = AccessibilityController.observer.observe(includeScreenshot = true)
                ToolResult(obs?.screenshotJpeg != null, if (obs?.screenshotJpeg != null) "Captured ${obs.screenshotJpeg.size} bytes." else "Screenshot failed or restricted.")
            }
            else -> ToolResult(false, "Unknown tool: $toolName")
        }
    }
}
