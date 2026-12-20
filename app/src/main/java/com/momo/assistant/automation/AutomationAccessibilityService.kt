package com.momo.assistant.automation

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.provider.Settings
import android.text.TextUtils
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume

/** Reads UI exposed across all visible app windows and carries out explicit, verified actions. */
class AutomationAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile var instance: AutomationAccessibilityService? = null
            private set

        fun isEnabled(context: Context): Boolean {
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val expected = android.content.ComponentName(context, AutomationAccessibilityService::class.java)
            val splitter = TextUtils.SimpleStringSplitter(':').apply { setString(enabled) }
            val expectedName = expected.flattenToString()
            while (splitter.hasNext()) {
                if (splitter.next().equals(expectedName, ignoreCase = true)) return true
            }
            return false
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        serviceInfo = serviceInfo.apply {
            flags = flags or
                AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    /** Collect all non-Momo visible windows (main app + bottom sheets + popups + dialogs), focused first. */
    private fun externalRoots(): List<AccessibilityNodeInfo> {
        val winRoots = runCatching {
            windows.asSequence()
                .filter {
                    it.type == AccessibilityWindowInfo.TYPE_APPLICATION ||
                        it.type == AccessibilityWindowInfo.TYPE_SYSTEM
                }
                .mapNotNull { w -> w.root?.let { root -> w.isFocused to root } }
                .filter { (_, root) ->
                    val pkg = root.packageName?.toString().orEmpty()
                    pkg.isNotBlank() && pkg != packageName && pkg != "com.android.systemui"
                }
                .sortedByDescending { it.first }
                .map { it.second }
                .toList()
        }.getOrDefault(emptyList())
        if (winRoots.isNotEmpty()) return winRoots
        val active = rootInActiveWindow?.takeIf {
            val pkg = it.packageName?.toString().orEmpty()
            pkg.isNotBlank() && pkg != packageName
        }
        return listOfNotNull(active)
    }

    private fun foregroundAppRoot(): AccessibilityNodeInfo? = externalRoots().firstOrNull()

    fun readVisibleText(): String {
        val roots = externalRoots()
        if (roots.isEmpty()) return ""
        val screenH = resources.displayMetrics.heightPixels.coerceAtLeast(1)
        val output = LinkedHashSet<String>()
        roots.firstOrNull()?.packageName?.toString()?.takeIf { it.isNotBlank() }?.let {
            output.add("APP: $it")
        }
        for (root in roots) {
            collectRichText(root, output, depth = 0, screenHeight = screenH)
        }
        return output.joinToString(" | ").take(16_000)
    }

    private fun collectRichText(
        node: AccessibilityNodeInfo?,
        output: MutableSet<String>,
        depth: Int,
        screenHeight: Int
    ) {
        if (node == null || depth > 36 || output.size > 420) return
        if (node.isVisibleToUser) {
            val text = node.text?.toString()?.trim().orEmpty()
            val desc = node.contentDescription?.toString()?.trim().orEmpty()
            val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                node.hintText?.toString()?.trim().orEmpty()
            } else ""
            val stateDesc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                node.stateDescription?.toString()?.trim().orEmpty()
            } else ""
            val pane = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                node.paneTitle?.toString()?.trim().orEmpty()
            } else ""

            val primary = listOf(text, desc, hint, stateDesc, pane)
                .filter { it.isNotBlank() }
                .distinct()
                .joinToString(" / ")

            if (primary.isNotBlank()) {
                val tags = buildList {
                    if (node.isEditable) add("INPUT")
                    if (node.isFocused) add("FOCUSED")
                    if (node.isClickable) add("BTN")
                    if (node.isSelected) add("SEL")
                    if (node.isChecked) add("CHK")
                }
                val entry = if (tags.isNotEmpty()) {
                    val rect = Rect().also(node::getBoundsInScreen)
                    val zone = when {
                        rect.centerY() < screenHeight * 0.25f -> "top"
                        rect.centerY() > screenHeight * 0.78f -> "bot"
                        else -> "mid"
                    }
                    "$primary [${tags.joinToString(",")}@$zone]"
                } else primary
                output.add(entry)
            } else if (node.isEditable) {
                output.add("[EMPTY_INPUT]")
            }
        }
        for (index in 0 until node.childCount) {
            collectRichText(node.getChild(index), output, depth + 1, screenHeight)
        }
    }

    fun hasVisibleText(label: String): Boolean {
        if (label.isBlank()) return false
        return externalRoots().any { root ->
            findTextNodes(root, label, exact = true).isNotEmpty() ||
                findTextNodes(root, label, exact = false).isNotEmpty()
        }
    }

    /**
     * Takes an on-demand screenshot through Android's Accessibility screenshot API.
     * Returns a resized JPEG, or null on devices below API 30 / unavailable capability.
     */
    suspend fun captureScreenJpeg(maxSide: Int = 1280): ByteArray? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return suspendCancellableCoroutine { continuation ->
            try {
                takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        var hardwareBitmap: Bitmap? = null
                        var softwareBitmap: Bitmap? = null
                        try {
                            val buffer = screenshot.hardwareBuffer
                            hardwareBitmap = Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace)
                            softwareBitmap = hardwareBitmap?.copy(Bitmap.Config.ARGB_8888, false)
                            buffer.close()
                            if (softwareBitmap == null) {
                                if (continuation.isActive) continuation.resume(null)
                                return
                            }
                            val source = softwareBitmap
                            val ratio = minOf(1f, maxSide.toFloat() / maxOf(source.width, source.height))
                            val outputBitmap = if (ratio < 1f) {
                                Bitmap.createScaledBitmap(
                                    source,
                                    (source.width * ratio).toInt().coerceAtLeast(1),
                                    (source.height * ratio).toInt().coerceAtLeast(1),
                                    true
                                )
                            } else source
                            val output = ByteArrayOutputStream()
                            outputBitmap.compress(Bitmap.CompressFormat.JPEG, 76, output)
                            if (outputBitmap !== source) outputBitmap.recycle()
                            if (continuation.isActive) continuation.resume(output.toByteArray())
                        } catch (_: Throwable) {
                            runCatching { screenshot.hardwareBuffer.close() }
                            if (continuation.isActive) continuation.resume(null)
                        } finally {
                            softwareBitmap?.recycle()
                            hardwareBitmap?.let { if (it !== softwareBitmap) runCatching { it.recycle() } }
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        if (continuation.isActive) continuation.resume(null)
                    }
                })
            } catch (_: Throwable) {
                if (continuation.isActive) continuation.resume(null)
            }
        }
    }

    /** Package name of the currently focused non-Momo app window. */
    fun foregroundPackageName(): String? = foregroundAppRoot()?.packageName?.toString()

    fun isForegroundPackage(packageName: String): Boolean =
        packageName.isNotBlank() && foregroundPackageName().equals(packageName, ignoreCase = true)

    fun hasAnyVisibleText(labels: List<String>): Boolean {
        val roots = externalRoots()
        if (roots.isEmpty()) return false
        return labels.filter { it.isNotBlank() }.any { label ->
            roots.any { root ->
                findTextNodes(root, label, exact = true).isNotEmpty() ||
                    findTextNodes(root, label, exact = false).isNotEmpty()
            }
        }
    }

    /** Exact-only state check used for post-action verification to avoid substring false positives. */
    fun hasExactVisibleText(labels: List<String>): Boolean {
        val roots = externalRoots()
        if (roots.isEmpty()) return false
        return labels.filter { it.isNotBlank() }.any { label ->
            roots.any { root -> findTextNodes(root, label, exact = true).isNotEmpty() }
        }
    }

    fun clickVisibleText(label: String, allowFirstIfMultiple: Boolean = false): Boolean =
        clickAnyVisibleText(listOf(label), allowFirstIfMultiple)

    /**
     * Tries caller-supplied labels in priority order across all visible external windows.
     * Collapses nested clickable wrappers belonging to the same widget instead of failing as ambiguous.
     */
    fun clickAnyVisibleText(labels: List<String>, allowFirstIfMultiple: Boolean = false): Boolean {
        if (labels.isEmpty()) return false
        val roots = externalRoots()
        if (roots.isEmpty()) return false

        for (label in labels.map { it.trim() }.filter { it.isNotBlank() }.distinct()) {
            for (root in roots) {
                val exact = findTextNodes(root, label, exact = true)
                val candidates = if (exact.isNotEmpty()) exact else findTextNodes(root, label, exact = false)
                if (candidates.isEmpty()) continue

                val clickableNodes = candidates.mapNotNull(::findClickableAncestor)
                val distinctControls = collapseNestedControls(clickableNodes)
                val targetToClick = when {
                    distinctControls.size == 1 -> distinctControls.single()
                    distinctControls.size > 1 && allowFirstIfMultiple -> {
                        distinctControls.minByOrNull { node ->
                            Rect().also(node::getBoundsInScreen).top
                        }
                    }
                    else -> null
                }

                val clicked = targetToClick?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
                clickableNodes.forEach { runCatching { it.recycle() } }
                candidates.forEach { runCatching { it.recycle() } }

                if (distinctControls.size > 1 && !allowFirstIfMultiple) return false
                if (clicked) return true
            }
        }
        return false
    }

    private fun collapseNestedControls(nodes: List<AccessibilityNodeInfo>): List<AccessibilityNodeInfo> {
        val deduped = nodes.distinctBy { node ->
            val bounds = Rect().also(node::getBoundsInScreen)
            "${node.viewIdResourceName}|${node.className}|${bounds.toShortString()}"
        }
        if (deduped.size <= 1) return deduped
        val rects = deduped.map { it to Rect().also(it::getBoundsInScreen) }
        // Remove nodes that strictly wrap another matched clickable node inside the same widget.
        return rects.filter { (node, rect) ->
            rects.none { (otherNode, otherRect) ->
                otherNode !== node && otherRect.contains(rect) && otherRect != rect
            }
        }.map { it.first }
    }

    private fun findClickableAncestor(source: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var candidate: AccessibilityNodeInfo? = AccessibilityNodeInfo.obtain(source)
        var climbed = 0
        while (candidate != null && climbed < 10) {
            if (candidate.isVisibleToUser && candidate.isEnabled && candidate.isClickable) return candidate
            val parent = candidate.parent
            candidate.recycle()
            candidate = parent
            climbed++
        }
        candidate?.recycle()
        return null
    }

    /**
     * Enters text into the currently focused editable field, or into the single unique
     * visible enabled editable field (focused first). Optionally triggers IME Enter/Search.
     */
    fun enterText(text: String, submit: Boolean = false): Boolean {
        if (text.length > 2000) return false
        val roots = externalRoots()
        for (root in roots) {
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                ?.takeIf { it.isEditable && it.isEnabled && it.isVisibleToUser }
            val target = focused ?: run {
                val editables = mutableListOf<AccessibilityNodeInfo>()
                collectEditableNodes(root, editables, 0)
                val unique = editables.singleOrNull()
                    ?: editables.firstOrNull { it.isFocused }
                    ?: if (editables.size == 1) editables.first() else null
                if (unique != null) {
                    unique.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                    unique.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                }
                unique
            } ?: continue

            if (!target.isEditable || !target.isEnabled || !target.isVisibleToUser) continue
            val arguments = android.os.Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            }
            val setOk = target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)
            if (setOk && submit && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                target.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
            }
            if (setOk) return true
        }
        return false
    }

    private fun collectEditableNodes(
        node: AccessibilityNodeInfo?,
        output: MutableList<AccessibilityNodeInfo>,
        depth: Int
    ) {
        if (node == null || depth > 32 || output.size > 6) return
        if (node.isVisibleToUser && node.isEnabled && node.isEditable) {
            output += node
        }
        for (index in 0 until node.childCount) {
            collectEditableNodes(node.getChild(index), output, depth + 1)
        }
    }

    fun scroll(direction: String): Boolean {
        for (root in externalRoots()) {
            val target = findScrollableNode(root) ?: continue
            val action = when (direction.lowercase()) {
                "forward", "down" -> AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                "backward", "up" -> AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                else -> return false
            }
            if (target.performAction(action)) return true
        }
        return false
    }

    fun goBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)

    fun runGlobalAction(actionName: String): Boolean {
        val id = when (actionName.trim().lowercase()) {
            "back" -> GLOBAL_ACTION_BACK
            "home" -> GLOBAL_ACTION_HOME
            "recents" -> GLOBAL_ACTION_RECENTS
            "notifications" -> GLOBAL_ACTION_NOTIFICATIONS
            "quick_settings" -> GLOBAL_ACTION_QUICK_SETTINGS
            "power_dialog" -> GLOBAL_ACTION_POWER_DIALOG
            "split_screen" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN else return false
            "lock_screen" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) GLOBAL_ACTION_LOCK_SCREEN else return false
            "screenshot" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) GLOBAL_ACTION_TAKE_SCREENSHOT else return false
            else -> return false
        }
        return performGlobalAction(id)
    }

    private fun findTextNodes(
        root: AccessibilityNodeInfo,
        query: String,
        exact: Boolean
    ): List<AccessibilityNodeInfo> {
        val matches = mutableListOf<AccessibilityNodeInfo>()
        collectMatches(root, query.trim(), exact, matches, 0)
        return matches
    }

    private fun collectMatches(
        node: AccessibilityNodeInfo?,
        query: String,
        exact: Boolean,
        matches: MutableList<AccessibilityNodeInfo>,
        depth: Int
    ) {
        if (node == null || depth > 36 || matches.size > 16) return
        if (node.isVisibleToUser) {
            val text = node.text?.toString()?.trim().orEmpty()
            val description = node.contentDescription?.toString()?.trim().orEmpty()
            val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                node.hintText?.toString()?.trim().orEmpty()
            } else ""
            val found = if (exact) {
                text.equals(query, true) || description.equals(query, true) || hint.equals(query, true)
            } else {
                text.contains(query, true) || description.contains(query, true) || hint.contains(query, true)
            }
            if (found) matches += node
        }
        for (index in 0 until node.childCount) {
            collectMatches(node.getChild(index), query, exact, matches, depth + 1)
        }
    }

    private fun findScrollableNode(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isVisibleToUser && node.isScrollable && node.isEnabled) return node
        for (index in 0 until node.childCount) {
            val found = findScrollableNode(node.getChild(index))
            if (found != null) return found
        }
        return null
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }
}
