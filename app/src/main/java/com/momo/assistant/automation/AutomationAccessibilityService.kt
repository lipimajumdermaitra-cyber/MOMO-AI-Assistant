package com.momo.assistant.automation

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.provider.Settings
import android.text.TextUtils
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume

/** Reads UI exposed by Android and carries out only explicit, labelled actions. */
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
            flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    /** Prefer the underlying foreground app over Momo's own focused overlay window. */
    private fun foregroundAppRoot(): AccessibilityNodeInfo? {
        val externalRoots = runCatching {
            windows.asSequence()
                .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
                .mapNotNull { it.root }
                .filter { it.packageName?.toString() != packageName }
                .toList()
        }.getOrDefault(emptyList())
        return externalRoots.firstOrNull { it.isFocused }
            ?: externalRoots.firstOrNull()
            ?: rootInActiveWindow?.takeIf { it.packageName?.toString() != packageName }
    }

    fun readVisibleText(): String {
        val root = foregroundAppRoot() ?: return ""
        val output = LinkedHashSet<String>()
        root.packageName?.toString()?.takeIf { it.isNotBlank() }?.let { output.add("APP: $it") }
        collectText(root, output, 0)
        return output.joinToString(" | ").take(9000)
    }

    fun hasVisibleText(label: String): Boolean {
        if (label.isBlank()) return false
        val root = foregroundAppRoot() ?: return false
        return findTextNodes(root, label, exact = true).isNotEmpty() ||
            findTextNodes(root, label, exact = false).isNotEmpty()
    }

    /**
     * Takes an on-demand screenshot through Android's Accessibility screenshot API.
     * The UI button is the user gesture that triggers this; no background capture is done.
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

    private fun collectText(node: AccessibilityNodeInfo?, output: MutableSet<String>, depth: Int) {
        if (node == null || depth > 22 || output.size > 220) return
        if (node.isVisibleToUser) {
            node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let(output::add)
            node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let(output::add)
        }
        for (index in 0 until node.childCount) collectText(node.getChild(index), output, depth + 1)
    }

    /** Package name of the currently focused non-Momo app window. */
    fun foregroundPackageName(): String? = foregroundAppRoot()?.packageName?.toString()

    fun isForegroundPackage(packageName: String): Boolean =
        packageName.isNotBlank() && foregroundPackageName().equals(packageName, ignoreCase = true)

    fun hasAnyVisibleText(labels: List<String>): Boolean {
        val root = foregroundAppRoot() ?: return false
        return labels.filter { it.isNotBlank() }.any { label ->
            findTextNodes(root, label, exact = true).isNotEmpty() ||
                findTextNodes(root, label, exact = false).isNotEmpty()
        }
    }

    /** Exact-only state check used for post-action verification to avoid substring false positives. */
    fun hasExactVisibleText(labels: List<String>): Boolean {
        val root = foregroundAppRoot() ?: return false
        return labels.filter { it.isNotBlank() }.any { label ->
            findTextNodes(root, label, exact = true).isNotEmpty()
        }
    }

    /**
     * Exact, visible, enabled matches win. Duplicate text nodes inside one clickable
     * accessibility container collapse to one control; genuinely ambiguous controls stop.
     */
    fun clickVisibleText(label: String): Boolean = clickAnyVisibleText(listOf(label))

    /** Tries caller-supplied localized labels in priority order; never guesses coordinates. */
    fun clickAnyVisibleText(labels: List<String>): Boolean {
        if (labels.isEmpty()) return false
        val root = foregroundAppRoot() ?: return false
        for (label in labels.map { it.trim() }.filter { it.isNotBlank() }.distinct()) {
            val exact = findTextNodes(root, label, exact = true)
            val candidates = if (exact.isNotEmpty()) exact else findTextNodes(root, label, exact = false)
            val clickableNodes = candidates.mapNotNull(::findClickableAncestor)
            val unique = clickableNodes.distinctBy { node ->
                val bounds = android.graphics.Rect().also(node::getBoundsInScreen)
                "${node.viewIdResourceName}|${node.className}|${bounds.toShortString()}"
            }
            val clicked = when {
                unique.size > 1 -> false
                unique.size == 1 -> unique.single().performAction(AccessibilityNodeInfo.ACTION_CLICK)
                else -> false
            }
            clickableNodes.forEach { runCatching { it.recycle() } }
            candidates.forEach { runCatching { it.recycle() } }
            if (unique.size > 1) return false
            if (unique.size == 1) return clicked
        }
        return false
    }

    private fun findClickableAncestor(source: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var candidate: AccessibilityNodeInfo? = AccessibilityNodeInfo.obtain(source)
        var climbed = 0
        while (candidate != null && climbed < 8) {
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
     * Typing is allowed into the currently focused editable field, or into the single
     * unique visible enabled editable field on screen (focused first via ACTION_FOCUS).
     */
    fun enterText(text: String): Boolean {
        if (text.length > 2000) return false
        val root = foregroundAppRoot() ?: return false
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            ?.takeIf { it.isEditable && it.isEnabled && it.isVisibleToUser }
        val target = focused ?: run {
            val editables = mutableListOf<AccessibilityNodeInfo>()
            collectEditableNodes(root, editables, 0)
            val unique = editables.singleOrNull()
            if (unique != null) {
                unique.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                unique.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            unique
        } ?: return false
        if (!target.isEditable || !target.isEnabled || !target.isVisibleToUser) return false
        val arguments = android.os.Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)
    }

    private fun collectEditableNodes(
        node: AccessibilityNodeInfo?,
        output: MutableList<AccessibilityNodeInfo>,
        depth: Int
    ) {
        if (node == null || depth > 22 || output.size > 4) return
        if (node.isVisibleToUser && node.isEnabled && node.isEditable) {
            output += node
        }
        for (index in 0 until node.childCount) {
            collectEditableNodes(node.getChild(index), output, depth + 1)
        }
    }

    fun scroll(direction: String): Boolean {
        val root = foregroundAppRoot() ?: return false
        val target = findScrollableNode(root) ?: return false
        val action = when (direction.lowercase()) {
            "forward" -> AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            "backward" -> AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            else -> return false
        }
        return target.performAction(action)
    }

    fun goBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)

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
        if (node == null || depth > 22 || matches.size > 12) return
        if (node.isVisibleToUser) {
            val text = node.text?.toString()?.trim().orEmpty()
            val description = node.contentDescription?.toString()?.trim().orEmpty()
            val found = if (exact) {
                text.equals(query, true) || description.equals(query, true)
            } else {
                text.contains(query, true) || description.contains(query, true)
            }
            if (found) matches += node
        }
        for (index in 0 until node.childCount) collectMatches(node.getChild(index), query, exact, matches, depth + 1)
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
