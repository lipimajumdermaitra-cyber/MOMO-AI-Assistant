package com.momo.assistant.automation.engine

import android.content.Context
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import com.momo.assistant.ai.AiProviderRegistry
import com.momo.assistant.ai.AiRequest
import com.momo.assistant.automation.ActionExecutor
import com.momo.assistant.automation.ActionStep
import com.momo.assistant.automation.AutomationAccessibilityService
import com.momo.assistant.automation.DeviceControl
import com.momo.assistant.data.AssistantSettings
import com.momo.assistant.data.SafetyMode
import kotlinx.coroutines.delay

/**
 * Structured UI node representation extracted from Android's Accessibility hierarchy
 * (bounded traversal optimized for Snapdragon 680 / Android 13).
 */
data class UiElement(
    val text: String,
    val contentDescription: String,
    val viewId: String,
    val className: String,
    val clickable: Boolean,
    val editable: Boolean,
    val scrollable: Boolean,
    val bounds: String
)

object UIHierarchyParser {
    private const val MAX_DEPTH = 30
    private const val MAX_ELEMENTS = 140

    fun parseRoots(roots: List<AccessibilityNodeInfo>): List<UiElement> {
        val output = mutableListOf<UiElement>()
        for (root in roots) {
            traverse(root, 0, output)
            if (output.size >= MAX_ELEMENTS) break
        }
        return output
    }

    fun summarizeElements(elements: List<UiElement>): String =
        elements.take(60).joinToString("\n") { el ->
            val label = el.text.ifBlank { el.contentDescription }.ifBlank { el.viewId.substringAfterLast('/') }
            val flags = buildList {
                if (el.clickable) add("tap")
                if (el.editable) add("input")
                if (el.scrollable) add("scroll")
            }.joinToString(",")
            "[$flags] $label (${el.bounds})"
        }

    private fun traverse(node: AccessibilityNodeInfo?, depth: Int, out: MutableList<UiElement>) {
        if (node == null || depth > MAX_DEPTH || out.size >= MAX_ELEMENTS) return
        if (node.isVisibleToUser) {
            val text = node.text?.toString()?.trim().orEmpty()
            val desc = node.contentDescription?.toString()?.trim().orEmpty()
            val id = node.viewIdResourceName.orEmpty()
            if (text.isNotBlank() || desc.isNotBlank() || node.isClickable || node.isEditable) {
                val rect = Rect().also(node::getBoundsInScreen)
                out += UiElement(
                    text = text.take(120),
                    contentDescription = desc.take(120),
                    viewId = id,
                    className = node.className?.toString().orEmpty(),
                    clickable = node.isClickable,
                    editable = node.isEditable,
                    scrollable = node.isScrollable,
                    bounds = "${rect.left},${rect.top}-${rect.right},${rect.bottom}"
                )
            }
        }
        for (i in 0 until node.childCount) {
            traverse(node.getChild(i), depth + 1, out)
        }
    }
}

data class ScreenObservation(
    val foregroundPackage: String,
    val visibleText: String,
    val elements: List<UiElement>,
    val screenshotJpeg: ByteArray? = null
)

object ScreenObserver {
    suspend fun observe(includeScreenshot: Boolean = false): ScreenObservation? {
        val service = AutomationAccessibilityService.instance ?: return null
        val pkg = service.foregroundPackageName().orEmpty()
        val text = service.readVisibleText()
        val elements = UIHierarchyParser.parseRoots(service.getHierarchyRoots())
        val shot = if (includeScreenshot) runCatching { service.captureScreenJpeg() }.getOrNull() else null
        return ScreenObservation(pkg, text, elements, shot)
    }
}

object GestureController {
    fun tapElement(label: String): Boolean =
        AutomationAccessibilityService.instance?.clickVisibleText(label) == true

    fun tapCoordinates(x: Float, y: Float): Boolean =
        AutomationAccessibilityService.instance?.tapCoordinates(x, y) == true

    fun longPress(label: String): Boolean =
        AutomationAccessibilityService.instance?.longPressVisibleText(label) == true

    fun typeText(text: String, submit: Boolean = false): Boolean =
        AutomationAccessibilityService.instance?.enterText(text, submit) == true

    fun scroll(direction: String): Boolean =
        AutomationAccessibilityService.instance?.scroll(direction) == true

    fun swipe(startX: Float, startY: Float, endX: Float, endY: Float): Boolean =
        AutomationAccessibilityService.instance?.swipe(startX, startY, endX, endY) == true

    fun back(): Boolean =
        AutomationAccessibilityService.instance?.goBack() == true
}

object AppLauncher {
    fun launch(context: Context, appNameOrPackage: String): Pair<Boolean, String> {
        val norm = appNameOrPackage.trim().lowercase()
        if (norm.isBlank()) return false to "App name is empty."
        val match = DeviceControl.listInstalledApps(context).firstOrNull { (label, pkg) ->
            label.equals(norm, true) || pkg.equals(norm, true) || label.lowercase().contains(norm)
        }?.second ?: if (norm.contains('.')) appNameOrPackage.trim() else null
        val intent = match?.let { context.packageManager.getLaunchIntentForPackage(it) }
            ?: return false to "App '$appNameOrPackage' not found."
        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            true to "Launched $appNameOrPackage"
        }.getOrElse { false to (it.message ?: "Failed to launch $appNameOrPackage.") }
    }

    fun listInstalled(context: Context): List<Pair<String, String>> =
        DeviceControl.listInstalledApps(context)

    fun currentForegroundPackage(): String =
        AutomationAccessibilityService.instance?.foregroundPackageName().orEmpty()
}

object ScreenVerificationEngine {
    fun verifyTextVisible(expectedPipeAlternatives: String): Boolean {
        val service = AutomationAccessibilityService.instance ?: return false
        val labels = expectedPipeAlternatives.split('|').map { it.trim() }.filter { it.isNotBlank() }
        if (labels.isEmpty()) return true
        return service.hasAnyVisibleText(labels)
    }

    fun verifyForegroundApp(expectedPackage: String): Boolean =
        AutomationAccessibilityService.instance?.isForegroundPackage(expectedPackage) == true
}

object AccessibilityController {
    fun isReady(): Boolean = AutomationAccessibilityService.instance != null
    val observer: ScreenObserver = ScreenObserver
    val gestures: GestureController = GestureController
    val apps: AppLauncher = AppLauncher
    val verifier: ScreenVerificationEngine = ScreenVerificationEngine
}

/**
 * Bounded autonomous execution engine:
 * USER COMMAND -> GEMINI -> PLANNER -> TOOL/ACTION -> SCREEN OBSERVATION -> VERIFY -> NEXT/DONE.
 */
object AutonomousAgentEngine {
    const val DEFAULT_MAX_ITERATIONS = 16
    const val DEFAULT_TIMEOUT_MS = 90_000L

    data class AgentOutcome(
        val success: Boolean,
        val summary: String,
        val stepsCompleted: List<String>
    )

    suspend fun runBoundedLoop(
        context: Context,
        userCommand: String,
        maxIterations: Int = DEFAULT_MAX_ITERATIONS,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
        onStepProgress: (String) -> Unit
    ): AgentOutcome {
        val settings = AssistantSettings.load(context)
        if (settings.safetyMode == SafetyMode.OBSERVE) {
            val obs = ScreenObserver.observe(includeScreenshot = false)
            return AgentOutcome(
                success = true,
                summary = "Observe Mode active: screen read (${obs?.foregroundPackage ?: "no accessibility"}), no device actions run.",
                stepsCompleted = emptyList()
            )
        }

        val deadline = System.currentTimeMillis() + timeoutMs
        val provider = AiProviderRegistry.primary()
        val completed = mutableListOf<String>()

        for (iter in 1..maxIterations) {
            if (System.currentTimeMillis() > deadline) {
                return AgentOutcome(false, "Task timeout reached after ${completed.size} step(s).", completed)
            }
            val obs = ScreenObserver.observe(includeScreenshot = false)
            val hierarchyNote = obs?.let { UIHierarchyParser.summarizeElements(it.elements) }.orEmpty()
            val response = try {
                provider.planTask(
                    context,
                    AiRequest(
                        userText = userCommand,
                        visibleScreenText = buildString {
                            if (obs != null) {
                                append("FOREGROUND: ").append(obs.foregroundPackage).append('\n')
                                append(obs.visibleText.take(4000)).append('\n')
                                if (hierarchyNote.isNotBlank()) append("UI TREE:\n").append(hierarchyNote)
                            }
                        },
                        conversationContext = "COMPLETED STEPS:\n" + completed.joinToString("\n").ifBlank { "None" },
                        maxSteps = 3
                    )
                )
            } catch (err: Exception) {
                return AgentOutcome(false, provider.analyzeFailure(err), completed)
            }

            if (response.plan.steps.isEmpty()) {
                return AgentOutcome(true, response.plan.reply, completed)
            }

            for (step: ActionStep in response.plan.steps) {
                if (step.isSensitiveByContent()) {
                    return AgentOutcome(
                        false,
                        "Paused before sensitive step '${step.description.ifBlank { step.target }}'. Confirm in overlay to proceed.",
                        completed
                    )
                }
                onStepProgress("Agent $iter/$maxIterations: ${step.description.ifBlank { step.type }}")
                val execResult = ActionExecutor.execute(context, listOf(step), humanApproved = false, onStepProgress)
                completed += "${step.type}: $execResult"
                delay(240L)
            }
        }
        return AgentOutcome(false, "Reached max iteration limit ($maxIterations).", completed)
    }
}
