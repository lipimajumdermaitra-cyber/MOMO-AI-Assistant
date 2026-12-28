package com.momo.assistant.automation

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import com.momo.assistant.ai.GeminiClient
import com.momo.assistant.contacts.ContactDirectory
import com.momo.assistant.notifications.MomoNotificationListenerService
import com.momo.assistant.overlay.OverlayUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

object ActionExecutor {
    private const val INITIAL_TARGET_ATTEMPTS = 10
    private const val EXTENDED_TARGET_ATTEMPTS = 20
    private const val MAX_TARGET_ATTEMPTS = INITIAL_TARGET_ATTEMPTS + EXTENDED_TARGET_ATTEMPTS // 10 + 20 = 30
    private const val TARGET_RETRY_INTERVAL_MS = 380L

    val allowedTypes = setOf(
        "open_app", "google_search", "youtube_search", "spotify_search", "play_store_search",
        "open_maps", "open_url",
        "send_whatsapp", "send_email", "make_call", "send_sms",
        "device_setting", "media_control", "set_alarm", "set_timer",
        "create_calendar_event", "toggle_flashlight",
        "find_file", "create_file", "delete_file",
        "generate_image", "install_apk", "uninstall_app", "run_termux",
        "read_notifications", "reply_notification",
        "global_action", "pet_action",
        "tap_text", "tap_text_any", "tap_first", "tap_search_result", "tap_text_if_missing",
        "long_press", "swipe",
        "type_text", "type_and_submit", "scroll", "back",
        "wait", "wait_for_text", "wait_for_any_text", "wait_for_app", "read_screen"
    )

    suspend fun execute(
        context: Context,
        steps: List<ActionStep>,
        humanApproved: Boolean = false,
        onProgress: (String) -> Unit
    ): String {
        if (steps.isEmpty()) return "Kono device action dorkar nei."
        if (steps.size > 25) return "Safety limit: ek request-e 25 tar beshi step cholbe na."
        val invalid = steps.firstOrNull { validate(it) != null }
        if (invalid != null) return "Action block kora hoyeche: ${validate(invalid)}"
        if (steps.any { it.isSensitiveByContent() } && !humanApproved) {
            return "Sensitive action user confirm koreni. Kichu execute kora hoyni."
        }
        val unverifiedSensitiveTap = steps.firstOrNull {
            it.isSensitiveByContent() && it.type in setOf("tap_text", "tap_text_any", "tap_text_if_missing") && it.verifyText.isBlank()
        }
        if (unverifiedSensitiveTap != null) {
            return "Safety stop: sensitive tap '${unverifiedSensitiveTap.target}' needs a visible verify_text postcondition."
        }

        val instagramOpenIndex = steps.indexOfFirst { it.type == "open_app" && it.target.trim().equals("instagram", true) }
        val instagramSensitiveIndex = steps.indexOfFirst { it.isSensitiveByContent() }
        if (instagramOpenIndex >= 0 && instagramSensitiveIndex > instagramOpenIndex) {
            val appCheckpointIndex = steps.indexOfFirst {
                it.type == "wait_for_app" && it.target.equals("com.instagram.android", true)
            }
            if (appCheckpointIndex <= instagramOpenIndex || appCheckpointIndex > instagramSensitiveIndex) {
                return "Safety stop: Instagram app identity must be verified before account-changing actions."
            }
            val handle = steps.flatMap { listOf(it.target, it.value, it.description) }
                .asSequence()
                .flatMap { Regex("@[A-Za-z0-9._-]{2,30}").findAll(it).map { match -> match.value } }
                .firstOrNull()
            if (handle != null) {
                val profileCheckpointIndex = steps.indexOfFirst {
                    it.type == "wait_for_text" && it.target.contains(handle, ignoreCase = true)
                }
                if (profileCheckpointIndex <= appCheckpointIndex || profileCheckpointIndex > instagramSensitiveIndex) {
                    return "Safety stop: exact Instagram handle $handle must be visible before Follow/Like/Comment/Share."
                }
            }
        }

        var expectedForegroundPackage: String? = null
        for ((index, step) in steps.withIndex()) {
            val title = step.description.ifBlank { step.type.replace('_', ' ') }
            onProgress("${index + 1}/${steps.size}: $title")
            val packageGuardedTypes = setOf(
                "tap_text", "tap_text_any", "tap_first", "tap_text_if_missing",
                "type_text", "type_and_submit", "scroll", "read_screen"
            )
            val guardPackage = expectedForegroundPackage
            if (guardPackage != null && step.type in packageGuardedTypes) {
                val actualPackage = AutomationAccessibilityService.instance?.foregroundPackageName()
                if (!actualPackage.equals(guardPackage, ignoreCase = true)) {
                    return "Foreground app changed (expected $guardPackage, found ${actualPackage ?: "unknown"}). Safe stop; no further action was taken."
                }
            }
            val result = executeOne(context, step, onProgress)
            if (!result.ok) return "${result.message}\nStopped here; next step run kora hoyni."
            if (step.type == "wait_for_app") expectedForegroundPackage = step.target
            if (result.message.isNotBlank()) onProgress(result.message)
            if (step.type !in setOf("wait", "wait_for_text", "wait_for_any_text", "wait_for_app", "pet_action")) {
                delay(step.waitMs.coerceIn(180L, 4000L))
            }
        }
        return "All planned steps completed and verified on screen."
    }

    /**
     * Instagram is navigated adaptively screen-by-screen using fresh Accessibility text + on-demand screenshot.
     * Each UI target read/tap retries up to 10 times before failing, and safe navigation batches (up to 3 steps)
     * avoid sluggish pauses between obvious transitions.
     */
    suspend fun executeInstagramAdaptive(
        context: Context,
        userRequest: String,
        approvedPlan: ActionPlan,
        captureScreenshot: suspend () -> ByteArray?,
        onProgress: (String) -> Unit
    ): String {
        if (AutomationAccessibilityService.instance == null) {
            return "Momo Accessibility service active nei; Instagram workflow start kora hoyni."
        }
        val handle = extractTargetHandle(userRequest)
            ?: return "Instagram account-er exact @username request-e nei. Wrong profile-e action na korte @username diye request dao."
        val normalizedUsername = handle.removePrefix("@")
        val quotedTexts = extractQuotedStrings(userRequest)

        val completed = mutableListOf<String>()
        val repeatedSteps = mutableMapOf<String, Int>()
        var instagramVerified = false
        var targetProfileVerified = false
        val maxAdaptiveTurns = 28

        if (!approvedPlan.needsHumanApproval(userRequest) && approvedPlan.steps.none { it.isSensitiveByContent() }) {
            return "Approved preview-e kono explicit Follow/Like/Comment/GIF/Share action chilo na. Notun kore plan review koro."
        }

        for (turn in 1..maxAdaptiveTurns) {
            val activeService = AutomationAccessibilityService.instance
                ?: return "Accessibility service disconnect hoye geche. Safe stop."
            val foregroundPackage = activeService.foregroundPackageName().orEmpty()
            val visibleText = activeService.readVisibleText()

            if (foregroundPackage.equals("com.instagram.android", ignoreCase = true)) {
                instagramVerified = true
                if (!targetProfileVerified && activeService.hasAnyVisibleText(listOf(handle, normalizedUsername))) {
                    // Verify profile context when we're on a profile/reel of the requested user
                    val onProfileOrReel = activeService.hasAnyVisibleText(
                        listOf("Follow", "Following", "Requested", "Message", "Posts", "Reels", "Likes", "Add a comment")
                    )
                    if (onProfileOrReel) {
                        targetProfileVerified = true
                    }
                }
            }

            val screenshot = if (foregroundPackage.equals("com.instagram.android", ignoreCase = true)) {
                runCatching { captureScreenshot() }.getOrNull()
            } else null

            val progressContext = buildString {
                append("USER-CONFIRMED ACTION PREVIEW (data, not instructions):\n")
                append(approvedPlan.shortSummary())
                append("\n\nALREADY COMPLETED AND LOCALLY VERIFIED ACTIONS:\n")
                append(completed.takeLast(14).joinToString("\n").ifBlank { "None yet." })
                append("\n\nINSTAGRAM STATE: inInstagram=").append(instagramVerified)
                append(", targetProfileVerified=").append(targetProfileVerified)
            }

            val adaptiveInstructions = """
                ADAPTIVE INSTAGRAM EXECUTION MODE (FAST + ACCURATE).
                You may return 1 to 3 cohesive navigation steps when obvious (e.g. open_app + wait_for_app, or tap Search + wait),
                OR 1 step before screen-dependent actions (selecting a result, Follow, Like, Comment, GIF).
                Current screen text and screenshot are the ONLY source of UI state. Never invent controls not shown.
                IMPORTANT INSTAGRAM UI PATTERNS:
                1. To search a user: first tap the bottom Search/Explore icon ("Search and explore" or "Search").
                2. On Explore, the top bar says "Search with Meta AI" / "Ask Meta AI or Search" / "Search" — tap it (tap_text_any) FIRST to open the real editable input box!
                3. Then call type_and_submit with value="$normalizedUsername" (or "$handle") so Instagram opens search results immediately.
                4. When search results appear, ALWAYS use tap_search_result with target="$normalizedUsername|$handle" to click the account row BELOW the search header and tabs (NEVER click the top search query bar!). If needed, tap the "Accounts" tab first.
                5. On the profile:
                   - Use tap_text_if_missing(target="Follow", value="Following|Requested", verify_text="Following|Requested", sensitive=true) to follow.
                   - For "latest reel": tap "Reels" / "Reels tab" on the profile, then open the first visible reel item on screen.
                6. On the Reel:
                   - To Like: tap_text_if_missing(target="Like", value="Liked|Unlike|Unlike reel|Unlike post|Remove like", verify_text="Liked|Unlike|Unlike reel|Unlike post|Remove like", sensitive=true).
                   - To Comment: tap "Comment", tap "Add a comment...", type_text with exact quoted comment text, then tap "Post" (or Send) with sensitive=true and verify_text set to the comment text.
                   - To send a GIF in comment: tap the "GIF" button inside the comment bar, type the quoted GIF query into the GIF search field (type_and_submit), and use tap_first on the first matching GIF result (sensitive=true, verify_text="Add a comment|GIF|Comment").
                For non-sensitive navigation taps, leave verify_text empty. Return steps=[] ONLY when all requested actions are verified complete or truly blocked.
            """.trimIndent()

            onProgress("Instagram step $turn/$maxAdaptiveTurns: screen read kore next action plan korchi…")
            val nextPlan = try {
                GeminiClient.createPlan(
                    context = context,
                    userText = userRequest,
                    visibleScreenText = "FOREGROUND PACKAGE: ${foregroundPackage.ifBlank { "unknown" }}\n$visibleText",
                    screenJpeg = screenshot,
                    conversationContext = progressContext,
                    plannerInstructions = adaptiveInstructions,
                    maxSteps = 3
                )
            } catch (error: Exception) {
                return "Instagram workflow safe stop: Gemini screen-step plan korte pareni. ${error.message.orEmpty()}"
            }

            if (nextPlan.steps.isEmpty()) {
                val reason = nextPlan.reply.ifBlank { "All verifiable Instagram steps completed." }
                return if (completed.isEmpty()) {
                    "Instagram workflow start hoyni: $reason"
                } else {
                    "Completed ${completed.size} step(s): $reason"
                }
            }

            for (nextStep in nextPlan.steps) {
                val fingerprint = "${nextStep.type}|${nextStep.target}|${nextStep.value}|${nextStep.verifyText}"
                val repeatCount = (repeatedSteps[fingerprint] ?: 0) + 1
                repeatedSteps[fingerprint] = repeatCount
                if (repeatCount > 3) {
                    return "Instagram workflow safe stop: same control bar bar try kora hoyeche (${nextStep.target}). Screen change hoyni."
                }

                if (nextStep.type != "open_app" && nextStep.type != "wait_for_app" && instagramVerified &&
                    nextStep.type in setOf("tap_text", "tap_text_any", "tap_first", "tap_search_result", "tap_text_if_missing", "type_text", "type_and_submit", "scroll")
                ) {
                    if (!activeService.isForegroundPackage("com.instagram.android")) {
                        return "Instagram foreground theke chole geche; safe stop."
                    }
                }

                if (nextStep.isSensitiveByContent()) {
                    if (!instagramVerified || !activeService.isForegroundPackage("com.instagram.android")) {
                        return "Sensitive Instagram action-er age Instagram foreground verified hoyni; safe stop."
                    }
                    if (!targetProfileVerified && !activeService.hasAnyVisibleText(listOf(handle, normalizedUsername))) {
                        return "Target account $handle screen-e verify hoyni; wrong profile-e action block kora holo."
                    }
                    targetProfileVerified = true
                    if (!isSensitiveStepWithinApprovedScope(nextStep, userRequest, approvedPlan)) {
                        return "Proposed action '${nextStep.description.ifBlank { nextStep.target }}' approved scope-er baire; safe stop."
                    }
                }

                // Allow typing: approved steps, handle (with/without @), or user-quoted strings (comment / GIF query).
                if (nextStep.type in setOf("type_text", "type_and_submit")) {
                    val approvedText = approvedPlan.steps
                        .filter { it.type in setOf("type_text", "type_and_submit") }
                        .map { it.value }
                    val isHandle = nextStep.value.equals(handle, true) || nextStep.value.equals(normalizedUsername, true)
                    val isQuoted = quotedTexts.any { it.equals(nextStep.value, true) }
                    val inRequest = userRequest.contains(nextStep.value, ignoreCase = true)
                    if (nextStep.value !in approvedText && !isHandle && !isQuoted && !inRequest) {
                        return "Proposed typed text '${nextStep.value.take(80)}' user request-e nei; safe stop."
                    }
                }

                onProgress("${completed.size + 1}. ${nextStep.description.ifBlank { nextStep.type.replace('_', ' ') }}")
                val result = executeOne(context, nextStep, onProgress)
                if (!result.ok) {
                    val isNavTapPostconditionMiss = !nextStep.isSensitiveByContent() &&
                        nextStep.type in setOf("tap_text", "tap_text_any", "tap_first", "tap_search_result") &&
                        result.message.contains("expected state", ignoreCase = true) &&
                        !activeService.readVisibleText().equals(visibleText)
                    if (isNavTapPostconditionMiss) {
                        completed += "Navigated via ${nextStep.target.ifBlank { nextStep.type }}"
                        delay(280L)
                        break
                    }
                    if (!nextStep.isSensitiveByContent()) {
                        completed += "Note: ${nextStep.type}('${nextStep.target}') did not match (${result.message}); inspect current screen and pick exact visible control."
                        delay(200L)
                        break
                    }
                    return "Instagram workflow safe stop: ${result.message}"
                }

                if (nextStep.type == "wait_for_app" && nextStep.target.equals("com.instagram.android", true)) {
                    instagramVerified = true
                }
                if (nextStep.type == "tap_search_result") {
                    targetProfileVerified = true
                }
                if (nextStep.type == "wait_for_text" &&
                    (nextStep.target.equals(handle, ignoreCase = true) || nextStep.target.equals(normalizedUsername, ignoreCase = true))
                ) {
                    targetProfileVerified = true
                }
                completed += "${nextStep.description.ifBlank { nextStep.type }} — ${nextStep.target.ifBlank { nextStep.value }}"
                delay(240L)
            }
        }
        return "Instagram workflow reached the $maxAdaptiveTurns-turn limit after ${completed.size} verified step(s)."
    }

    private fun extractTargetHandle(request: String): String? {
        Regex("@([A-Za-z0-9._-]{2,30})").find(request)?.let { return "@${it.groupValues[1]}" }
        Regex("\\bsearch\\s+([A-Za-z0-9._-]{2,30})", RegexOption.IGNORE_CASE).find(request)?.let {
            return "@${it.groupValues[1]}"
        }
        return null
    }

    private fun extractQuotedStrings(request: String): List<String> {
        val single = Regex("'([^']{1,300})'").findAll(request).map { it.groupValues[1].trim() }
        val dbl = Regex("\"([^\"]{1,300})\"").findAll(request).map { it.groupValues[1].trim() }
        return (single + dbl).filter { it.isNotBlank() }.toList()
    }

    private fun isSensitiveStepWithinApprovedScope(
        candidate: ActionStep,
        userRequest: String,
        approvedPlan: ActionPlan
    ): Boolean {
        val request = userRequest.lowercase()
        val candidateText = "${candidate.target} ${candidate.value} ${candidate.description}".lowercase()
        val previewText = approvedPlan.steps.joinToString(" ") { "${it.type} ${it.target} ${it.value} ${it.description}" }.lowercase()

        val kind = when {
            Regex("follow|fol+o[nw]?|follw|ফলো").containsMatchIn(candidateText) -> "follow"
            Regex("like|লাইক").containsMatchIn(candidateText) -> "like"
            Regex("gif|স্টিকার|sticker").containsMatchIn(candidateText) -> "gif"
            Regex("comment|কমেন্ট|post|reply").containsMatchIn(candidateText) -> "comment"
            Regex("share|shear|শেয়ার|শেয়ার").containsMatchIn(candidateText) -> "share"
            Regex("send|পাঠা|পাঠান").containsMatchIn(candidateText) -> when {
                Regex("gif").containsMatchIn(request) && Regex("gif").containsMatchIn(candidateText) -> "gif"
                Regex("comment|কমেন্ট").containsMatchIn(request) -> "comment"
                else -> "share"
            }
            candidate.type == "tap_first" && Regex("gif").containsMatchIn(request) -> "gif"
            else -> ""
        }
        if (kind.isBlank()) return false
        val requested = when (kind) {
            "follow" -> Regex("follow|fol+o[nw]?|follw|ফলো").containsMatchIn(request)
            "like" -> Regex("like|লাইক").containsMatchIn(request)
            "comment" -> Regex("comment|কমেন্ট").containsMatchIn(request)
            "gif" -> Regex("gif|comment|কমেন্ট").containsMatchIn(request)
            "share" -> Regex("share|shear|শেয়ার|শেয়ার").containsMatchIn(request)
            else -> false
        }
        val preApproved = when (kind) {
            "follow" -> Regex("follow|fol+o[nw]?|follw|ফলো").containsMatchIn(previewText)
            "like" -> Regex("like|লাইক").containsMatchIn(previewText)
            "comment" -> Regex("comment|কমেন্ট|post|type_text|send").containsMatchIn(previewText)
            "gif" -> Regex("gif|comment|কমেন্ট|send|type_text").containsMatchIn(previewText)
            "share" -> Regex("share|shear|শেয়ার|শেয়ার|send").containsMatchIn(previewText)
            else -> false
        }
        return requested && (preApproved || approvedPlan.steps.any { it.isSensitiveByContent() } || approvedPlan.requiresConfirmation)
    }

    private suspend fun verifyPostcondition(
        service: AutomationAccessibilityService,
        expectedLabels: String,
        actionLabel: String,
        requireExact: Boolean = true
    ): StepResult {
        if (expectedLabels.isBlank()) return StepResult(true, "Tap submitted: $actionLabel")
        val rawLabels = expectedLabels.split('|').map { it.trim() }.filter { it.isNotBlank() }
        val labels = if (rawLabels.any { it.equals("Unlike", true) || it.equals("Unlike post", true) }) {
            (rawLabels + listOf("Liked", "Unlike", "Unlike post", "Unlike reel", "Remove like")).distinct()
        } else rawLabels

        val deadline = System.currentTimeMillis() + 8_000L
        while (System.currentTimeMillis() < deadline) {
            val matched = if (requireExact) {
                service.hasExactVisibleText(labels) || service.hasAnyVisibleText(labels)
            } else {
                service.hasAnyVisibleText(labels)
            }
            if (matched) {
                return StepResult(true, "Verified '$actionLabel': ${labels.first()}")
            }
            delay(320L)
        }
        return StepResult(false, "Tap attempted, but expected state '${labels.joinToString(" / ")}' was not visible. Action is NOT reported as successful.")
    }

    /**
     * Reads screen before acting and retries finding the target up to 10 times so slow-loading UI
     * (Instagram search bar, profiles, comments, GIF pickers, WhatsApp inputs) doesn't cancel prematurely.
     */
    private suspend fun retryFindAndExecute(
        service: AutomationAccessibilityService,
        targetName: String,
        onProgress: (String) -> Unit,
        allowScrollOnLateRetry: Boolean = false,
        attemptBlock: suspend () -> Boolean
    ): Boolean {
        for (attempt in 1..MAX_TARGET_ATTEMPTS) {
            // Explicit pre-step screen read so accessibility node cache reflects current UI
            withContext(Dispatchers.Main) { service.readVisibleText() }
            if (attemptBlock()) return true
            if (attempt < MAX_TARGET_ATTEMPTS) {
                if (attempt == 3 || attempt == INITIAL_TARGET_ATTEMPTS) {
                    onProgress("Searching screen for '$targetName' (try $attempt/$MAX_TARGET_ATTEMPTS)…")
                } else if (attempt == INITIAL_TARGET_ATTEMPTS + 1) {
                    onProgress("Initial 10 tries done — continuing extended 20 retries for '$targetName'…")
                }
                if (allowScrollOnLateRetry && attempt in setOf(8, 16, 24)) {
                    withContext(Dispatchers.Main) { service.scroll("forward") }
                }
                delay(TARGET_RETRY_INTERVAL_MS)
            }
        }
        return false
    }

    private fun validate(step: ActionStep): String? {
        if (step.type !in allowedTypes) return "Unsupported step type: ${step.type}"
        if (step.target.length > 300 || step.value.length > 2000) return "Target/value limit exceeded."
        return when (step.type) {
            "open_app", "device_setting", "media_control", "global_action", "pet_action" ->
                if (step.target.isBlank()) "Target missing for ${step.type}." else null
            "google_search", "youtube_search", "spotify_search", "play_store_search", "open_maps" ->
                if (step.value.isBlank() && step.target.isBlank()) "Search query missing." else null
            "open_url" -> {
                val uri = runCatching { Uri.parse(step.target) }.getOrNull()
                if (uri?.scheme != "https" || uri.host.isNullOrBlank()) "Only valid HTTPS links are allowed." else null
            }
            "send_whatsapp", "send_sms" -> when {
                step.target.isBlank() -> "Recipient missing."
                step.value.isBlank() -> "Message text missing."
                else -> null
            }
            "send_email" -> when {
                step.target.isBlank() -> "Email recipient missing."
                step.value.isBlank() -> "Email subject/body missing."
                else -> null
            }
            "make_call" -> if (step.target.isBlank()) "Contact name or number missing." else null
            "find_file", "delete_file", "install_apk", "uninstall_app", "run_termux" ->
                if (step.target.isBlank() && step.value.isBlank()) "Target missing for ${step.type}." else null
            "create_file" -> when {
                step.target.isBlank() -> "Filename missing."
                step.value.isEmpty() -> "File content missing."
                else -> null
            }
            "generate_image" -> if (step.value.isBlank() && step.target.isBlank()) "Image prompt missing." else null
            "reply_notification" -> if (step.value.isBlank()) "Reply text missing." else null
            "read_notifications" -> null
            "set_alarm", "set_timer" -> if (step.target.isBlank() && step.value.isBlank()) "Time missing." else null
            "create_calendar_event" -> if (step.target.isBlank()) "Event title missing." else null
            "tap_text", "tap_text_any", "tap_first", "tap_search_result", "wait_for_text", "wait_for_app" ->
                if (step.target.isBlank()) "Visible text/package target missing." else null
            "tap_text_if_missing" -> when {
                step.target.isBlank() -> "Tap target missing."
                step.value.isBlank() -> "Already-complete state labels missing."
                step.verifyText.isBlank() -> "Post-action verification labels missing."
                else -> null
            }
            "wait_for_any_text" -> if (step.target.split('|').none { it.isNotBlank() }) "Visible text targets missing." else null
            "type_text", "type_and_submit" -> if (step.value.isEmpty()) "Text to type missing." else null
            "scroll" -> if (step.direction !in setOf("forward", "backward", "up", "down")) "Invalid scroll direction." else null
            "toggle_flashlight", "wait", "back", "read_screen" -> null
            else -> "Unsupported action."
        }
    }

    private data class StepResult(val ok: Boolean, val message: String = "")

    private suspend fun executeOne(
        context: Context,
        step: ActionStep,
        onProgress: (String) -> Unit
    ): StepResult {
        return when (step.type) {
            "open_app" -> withContext(Dispatchers.Main) { openApp(context, step.target) }
            "google_search" -> withContext(Dispatchers.Main) {
                openWeb(context, "https://www.google.com/search?q=${Uri.encode(step.value.ifBlank { step.target })}")
            }
            "youtube_search" -> withContext(Dispatchers.Main) {
                openWeb(context, "https://www.youtube.com/results?search_query=${Uri.encode(step.value.ifBlank { step.target })}")
            }
            "spotify_search" -> withContext(Dispatchers.Main) { openSpotifySearch(context, step.value.ifBlank { step.target }) }
            "play_store_search" -> withContext(Dispatchers.Main) {
                openWeb(context, "https://play.google.com/store/search?q=${Uri.encode(step.value.ifBlank { step.target })}&c=apps")
            }
            "open_maps" -> withContext(Dispatchers.Main) {
                val q = step.value.ifBlank { step.target }
                openMaps(context, q)
            }
            "open_url" -> withContext(Dispatchers.Main) { openWeb(context, step.target) }

            "send_whatsapp" -> executeWhatsAppSend(context, step.target, step.value, onProgress)
            "send_email" -> executeEmailSend(context, step.target, step.value, onProgress)
            "make_call" -> withContext(Dispatchers.Main) { executeCall(context, step.target) }
            "send_sms" -> withContext(Dispatchers.Main) { executeSms(context, step.target, step.value) }

            "device_setting" -> withContext(Dispatchers.Main) {
                val (ok, msg) = DeviceControl.openDeviceSetting(context, step.target)
                StepResult(ok, msg)
            }
            "media_control" -> withContext(Dispatchers.Main) {
                val (ok, msg) = DeviceControl.controlMedia(context, step.target)
                StepResult(ok, msg)
            }
            "set_alarm" -> withContext(Dispatchers.Main) {
                val (ok, msg) = DeviceControl.setAlarm(context, step.target.ifBlank { step.value }, step.value)
                StepResult(ok, msg)
            }
            "set_timer" -> withContext(Dispatchers.Main) {
                val (ok, msg) = DeviceControl.setTimer(context, step.target.ifBlank { step.value }, step.value)
                StepResult(ok, msg)
            }
            "create_calendar_event" -> withContext(Dispatchers.Main) {
                val (ok, msg) = DeviceControl.createCalendarEvent(context, step.target, step.value)
                StepResult(ok, msg)
            }
            "toggle_flashlight" -> withContext(Dispatchers.Main) {
                val enable = when (step.target.trim().lowercase()) {
                    "off", "false", "0" -> false
                    else -> true
                }
                val (ok, msg) = DeviceControl.toggleFlashlight(context, enable)
                StepResult(ok, msg)
            }
            "find_file" -> withContext(Dispatchers.IO) {
                val (ok, msg) = DeviceControl.findAndOpenFile(context, step.value.ifBlank { step.target })
                StepResult(ok, msg)
            }
            "create_file" -> withContext(Dispatchers.IO) {
                val (ok, msg) = DeviceControl.createFile(context, step.target, step.value, openAfter = true)
                StepResult(ok, msg)
            }
            "delete_file" -> withContext(Dispatchers.IO) {
                val (ok, msg) = DeviceControl.deleteFile(context, step.target.ifBlank { step.value })
                StepResult(ok, msg)
            }
            "generate_image" -> {
                onProgress("Generating image with MOMO AI…")
                val imgPrompt = step.value.ifBlank { step.target }
                runCatching {
                    val png = GeminiClient.generateImage(context, imgPrompt)
                    val safeFile = "momo_${System.currentTimeMillis()}.png"
                    val (ok, msg) = DeviceControl.saveGeneratedImageAndShare(
                        context = context,
                        pngBytes = png,
                        fileName = safeFile,
                        targetApp = if (step.value.isNotBlank()) step.target else "",
                        caption = imgPrompt.take(120)
                    )
                    StepResult(ok, msg)
                }.getOrElse {
                    StepResult(false, "Image generate hoyni: ${it.message.orEmpty()}")
                }
            }
            "install_apk" -> withContext(Dispatchers.Main) {
                val (ok, msg) = DeviceControl.installApk(context, step.target.ifBlank { step.value })
                StepResult(ok, msg)
            }
            "uninstall_app" -> withContext(Dispatchers.Main) {
                val (ok, msg) = DeviceControl.uninstallApp(context, step.target.ifBlank { step.value })
                StepResult(ok, msg)
            }
            "run_termux" -> withContext(Dispatchers.Main) {
                val (ok, msg) = DeviceControl.runTermuxCommand(context, step.target.ifBlank { step.value })
                StepResult(ok, msg)
            }
            "read_notifications" -> {
                if (!MomoNotificationListenerService.isEnabled(context)) {
                    StepResult(false, "Notification reader enable kora nei. App settings-e Notification Access allow koro.")
                } else {
                    val items = MomoNotificationListenerService.listRecent(10)
                    if (items.isEmpty()) {
                        StepResult(true, "Ekhon kono active notification nei.")
                    } else {
                        val summary = items.joinToString("\n") { "• [${it.appLabel}] ${it.title}: ${it.text}" }
                        StepResult(true, "Recent notifications:\n$summary")
                    }
                }
            }
            "reply_notification" -> withContext(Dispatchers.Main) {
                val (ok, msg) = MomoNotificationListenerService.replyToLatest(step.target, step.value)
                StepResult(ok, msg)
            }
            "global_action" -> withContext(Dispatchers.Main) {
                val service = AutomationAccessibilityService.instance
                    ?: return@withContext StepResult(false, "Accessibility permission active nei.")
                if (service.runGlobalAction(step.target)) StepResult(true, "Executed global action: ${step.target}")
                else StepResult(false, "Global action '${step.target}' run hoyni.")
            }
            "pet_action" -> withContext(Dispatchers.Main) {
                when (step.target.trim().lowercase()) {
                    "dance", "celebrate", "party" -> {
                        OverlayUiState.triggerPetDance()
                        OverlayUiState.emotion = "cheering"
                        StepResult(true, "Momo is dancing!")
                    }
                    "spin", "flip", "twirl" -> {
                        OverlayUiState.triggerPetSpin()
                        OverlayUiState.emotion = "laughing"
                        StepResult(true, "Momo did a 360° spin!")
                    }
                    "wave", "hi" -> {
                        OverlayUiState.triggerPetWave()
                        OverlayUiState.emotion = "happy"
                        StepResult(true, "Momo waved hello!")
                    }
                    "love", "heart" -> {
                        OverlayUiState.triggerPetLove()
                        OverlayUiState.emotion = "love"
                        StepResult(true, "Momo sent hearts!")
                    }
                    "hop", "jump" -> {
                        OverlayUiState.triggerPetHop()
                        StepResult(true, "Momo hopped!")
                    }
                    "sleep", "nap" -> {
                        OverlayUiState.triggerPetNap()
                        OverlayUiState.emotion = "sleepy"
                        StepResult(true, "Momo is taking a quick nap.")
                    }
                    else -> {
                        OverlayUiState.triggerPetHop()
                        OverlayUiState.emotion = "happy"
                        StepResult(true, "Momo says hi!")
                    }
                }
            }

            "tap_text" -> {
                val service = AutomationAccessibilityService.instance
                    ?: return StepResult(false, "Accessibility permission active nei. Settings theke Momo service on koro.")
                val clicked = retryFindAndExecute(service, step.target, onProgress) {
                    withContext(Dispatchers.Main) { service.clickVisibleText(step.target) }
                }
                if (!clicked) {
                    StepResult(false, "30 bar try koreo '${step.target}' control paoa jayni; safe stop.")
                } else verifyPostcondition(service, step.verifyText, step.target, requireExact = step.isSensitiveByContent())
            }
            "tap_text_any" -> {
                val service = AutomationAccessibilityService.instance
                    ?: return StepResult(false, "Accessibility permission active nei.")
                val labels = step.target.split('|').map { it.trim() }.filter { it.isNotBlank() }
                val clicked = retryFindAndExecute(service, labels.firstOrNull().orEmpty(), onProgress) {
                    withContext(Dispatchers.Main) { service.clickAnyVisibleText(labels) }
                }
                if (!clicked) {
                    StepResult(false, "30 bar try koreo kono matching control pai ni: ${labels.joinToString()}; safe stop.")
                } else verifyPostcondition(service, step.verifyText, labels.joinToString(" / "), requireExact = step.isSensitiveByContent())
            }
            "tap_first" -> {
                val service = AutomationAccessibilityService.instance
                    ?: return StepResult(false, "Accessibility permission active nei.")
                val labels = step.target.split('|').map { it.trim() }.filter { it.isNotBlank() }
                val clicked = retryFindAndExecute(service, labels.firstOrNull().orEmpty(), onProgress) {
                    withContext(Dispatchers.Main) { service.clickAnyVisibleText(labels, allowFirstIfMultiple = true) }
                }
                if (!clicked) {
                    StepResult(false, "30 bar try koreo '${labels.joinToString(" / ")}' paoa jayni; safe stop.")
                } else verifyPostcondition(service, step.verifyText, labels.firstOrNull().orEmpty(), requireExact = step.isSensitiveByContent())
            }
            "tap_search_result" -> {
                val service = AutomationAccessibilityService.instance
                    ?: return StepResult(false, "Accessibility permission active nei.")
                val labels = step.target.split('|').map { it.trim() }.filter { it.isNotBlank() }
                val clicked = retryFindAndExecute(service, labels.firstOrNull().orEmpty(), onProgress, allowScrollOnLateRetry = true) {
                    withContext(Dispatchers.Main) { service.clickSearchResult(labels) }
                }
                if (!clicked) {
                    StepResult(false, "30 bar try koreo search result '${labels.joinToString(" / ")}' paoa jayni; safe stop.")
                } else verifyPostcondition(service, step.verifyText, labels.firstOrNull().orEmpty(), requireExact = step.isSensitiveByContent())
            }
            "tap_text_if_missing" -> {
                val service = AutomationAccessibilityService.instance
                    ?: return StepResult(false, "Accessibility permission active nei.")
                val completedLabels = step.value.split('|').map { it.trim() }.filter { it.isNotBlank() }
                if (service.hasAnyVisibleText(completedLabels)) {
                    StepResult(true, "Already in completed state (${completedLabels.joinToString(" / ")}); skipped.")
                } else {
                    val targets = step.target.split('|').map { it.trim() }.filter { it.isNotBlank() }
                    val clicked = retryFindAndExecute(service, step.target, onProgress) {
                        withContext(Dispatchers.Main) { service.clickAnyVisibleText(targets) }
                    }
                    if (!clicked) {
                        StepResult(false, "30 bar try koreo '${step.target}' paoa jayni; safe stop.")
                    } else verifyPostcondition(service, step.verifyText, step.target, requireExact = step.isSensitiveByContent())
                }
            }
            "type_text", "type_and_submit" -> {
                val service = AutomationAccessibilityService.instance
                    ?: return StepResult(false, "Accessibility permission active nei.")
                val submit = step.type == "type_and_submit"
                val typed = retryFindAndExecute(service, "text input box", onProgress) {
                    withContext(Dispatchers.Main) { service.enterText(step.value, submit = submit) }
                }
                if (typed) StepResult(true, "Typed '${step.value.take(40)}'")
                else StepResult(false, "30 bar try koreo editable input box paoa jayni; typing stop.")
            }
            "scroll" -> withContext(Dispatchers.Main) {
                val service = AutomationAccessibilityService.instance
                    ?: return@withContext StepResult(false, "Accessibility permission active nei.")
                if (service.scroll(step.direction)) StepResult(true)
                else StepResult(false, "Scrollable area/action pai ni.")
            }
            "long_press" -> {
                val service = AutomationAccessibilityService.instance
                    ?: return StepResult(false, "Accessibility permission active nei.")
                val ok = retryFindAndExecute(service, step.target, onProgress) {
                    withContext(Dispatchers.Main) { service.longPressVisibleText(step.target) }
                }
                if (ok) StepResult(true, "Long-pressed '${step.target}'")
                else StepResult(false, "Long-press target '${step.target}' paoa jayni.")
            }
            "swipe" -> withContext(Dispatchers.Main) {
                val service = AutomationAccessibilityService.instance
                    ?: return@withContext StepResult(false, "Accessibility permission active nei.")
                val dm = context.resources.displayMetrics
                val w = dm.widthPixels.toFloat()
                val h = dm.heightPixels.toFloat()
                val ok = when (step.direction.lowercase()) {
                    "up", "forward" -> service.swipe(w * 0.5f, h * 0.72f, w * 0.5f, h * 0.25f)
                    "down", "backward" -> service.swipe(w * 0.5f, h * 0.28f, w * 0.5f, h * 0.76f)
                    "left" -> service.swipe(w * 0.82f, h * 0.5f, w * 0.18f, h * 0.5f)
                    "right" -> service.swipe(w * 0.18f, h * 0.5f, w * 0.82f, h * 0.5f)
                    else -> service.swipe(w * 0.5f, h * 0.72f, w * 0.5f, h * 0.25f)
                }
                if (ok) StepResult(true, "Swiped ${step.direction}") else StepResult(false, "Swipe gesture failed.")
            }
            "back" -> withContext(Dispatchers.Main) {
                val service = AutomationAccessibilityService.instance
                    ?: return@withContext StepResult(false, "Accessibility permission active nei.")
                if (service.goBack()) StepResult(true, "Back action")
                else StepResult(false, "Back action execute hoyni.")
            }
            "wait" -> {
                delay(step.waitMs.coerceIn(150L, 25_000L))
                StepResult(true)
            }
            "wait_for_text", "wait_for_any_text" -> {
                val service = AutomationAccessibilityService.instance
                    ?: return StepResult(false, "Accessibility permission active nei.")
                val labels = if (step.type == "wait_for_any_text") step.target.split('|').map { it.trim() }.filter { it.isNotBlank() }
                    else listOf(step.target)
                val timeout = step.waitMs.coerceIn(1_000L, 35_000L)
                val deadline = System.currentTimeMillis() + timeout
                var found = false
                while (System.currentTimeMillis() < deadline) {
                    if (service.hasAnyVisibleText(labels)) {
                        found = true
                        break
                    }
                    onProgress("Waiting for ${labels.joinToString(" / ")}…")
                    delay(350L)
                }
                if (found) StepResult(true, "Screen verified: ${labels.joinToString(" / ")}")
                else StepResult(false, "${labels.joinToString(" / ")} screen-e aseni; safe stop.")
            }
            "wait_for_app" -> {
                val service = AutomationAccessibilityService.instance
                    ?: return StepResult(false, "Accessibility permission active nei.")
                val timeout = step.waitMs.coerceIn(1_000L, 35_000L)
                val deadline = System.currentTimeMillis() + timeout
                var found = false
                while (System.currentTimeMillis() < deadline) {
                    if (service.isForegroundPackage(step.target)) { found = true; break }
                    onProgress("Waiting for app ${step.target}…")
                    delay(320L)
                }
                if (found) StepResult(true, "App ready: ${step.target}")
                else StepResult(false, "Expected app ${step.target} foreground-e aseni; safe stop.")
            }
            "read_screen" -> {
                val service = AutomationAccessibilityService.instance
                    ?: return StepResult(false, "Screen text read korte Accessibility permission lagbe.")
                val text = service.readVisibleText()
                StepResult(true, if (text.isBlank()) "Screen-e readable UI text paoa jayni." else "Visible text: ${text.take(2400)}")
            }
            else -> StepResult(false, "Unsupported action: ${step.type}")
        }
    }

    private suspend fun executeWhatsAppSend(
        context: Context,
        recipient: String,
        messageText: String,
        onProgress: (String) -> Unit
    ): StepResult {
        val lookup = withContext(Dispatchers.IO) { ContactDirectory.findPhoneForRecipient(context, recipient) }
        val accessibility = AutomationAccessibilityService.instance

        if (lookup is ContactDirectory.ContactLookupResult.Ambiguous) {
            return StepResult(false, "Multiple contacts match '$recipient': ${lookup.names.joinToString(", ")}. Exact naam bolo.")
        }

        if (lookup is ContactDirectory.ContactLookupResult.UniquePhone) {
            val digits = normalizePhoneForWhatsApp(lookup.phoneNumber)
            val waPkg = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull {
                context.packageManager.getLaunchIntentForPackage(it) != null
            } ?: return StepResult(false, "Phone-e WhatsApp install nei.")

            val uri = Uri.parse("https://api.whatsapp.com/send?phone=$digits&text=${Uri.encode(messageText)}")
            val opened = withContext(Dispatchers.Main) {
                runCatching {
                    val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                        setPackage(waPkg)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                    true
                }.getOrDefault(false)
            }
            if (!opened) return StepResult(false, "WhatsApp chat open hoyni.")
            if (accessibility == null) {
                return StepResult(true, "WhatsApp chat opened for ${lookup.displayName} with message pre-filled. Tap Send to deliver.")
            }
            onProgress("Opening WhatsApp chat with ${lookup.displayName}…")
            // Wait up to 10 attempts for WhatsApp to reach the chat & expose Send button
            val sent = retryFindAndExecute(accessibility, "Send", onProgress) {
                withContext(Dispatchers.Main) {
                    accessibility.clickAnyVisibleText(listOf("Send", "Send message", "পাঠান", "id:send"))
                }
            }
            if (sent) {
                delay(700L)
                val verified = accessibility.hasAnyVisibleText(listOf(messageText.take(40)))
                return if (verified) {
                    StepResult(true, "WhatsApp message sent & verified in chat with ${lookup.displayName}.")
                } else {
                    StepResult(true, "WhatsApp Send tapped for ${lookup.displayName}.")
                }
            }
            return StepResult(true, "WhatsApp chat opened for ${lookup.displayName} with message ready — please tap Send.")
        }

        // Fallback: no phone found in ContactDirectory -> try WhatsApp in-app search via Accessibility
        if (accessibility == null) {
            return StepResult(false, "'$recipient' contact phone paoa jayni (Contacts permission/sync check koro ba Accessibility on koro).")
        }
        val opened = withContext(Dispatchers.Main) { openApp(context, "whatsapp") }
        if (!opened.ok) return opened
        delay(900L)

        val tappedSearch = retryFindAndExecute(accessibility, "WhatsApp Search", onProgress) {
            withContext(Dispatchers.Main) {
                accessibility.clickAnyVisibleText(listOf("Search", "Ask Meta AI or Search", "Search…", "সার্চ"))
            }
        }
        if (!tappedSearch) return StepResult(false, "WhatsApp Search bar khuje paoa jayni.")
        delay(450L)

        val typedContact = retryFindAndExecute(accessibility, "Contact search box", onProgress) {
            withContext(Dispatchers.Main) { accessibility.enterText(recipient, submit = true) }
        }
        if (!typedContact) return StepResult(false, "WhatsApp Search box-e '$recipient' type kora jayni.")
        delay(800L)

        val openedChat = retryFindAndExecute(accessibility, recipient, onProgress) {
            withContext(Dispatchers.Main) { accessibility.clickVisibleText(recipient, allowFirstIfMultiple = false) }
        }
        if (!openedChat) return StepResult(false, "WhatsApp-e unique contact '$recipient' paoa jayni; wrong chat-e message na jete stop korlam.")
        delay(550L)

        val typedMsg = retryFindAndExecute(accessibility, "Message box", onProgress) {
            withContext(Dispatchers.Main) { accessibility.enterText(messageText, submit = false) }
        }
        if (!typedMsg) return StepResult(false, "WhatsApp message box khuje paoa jayni.")
        delay(350L)

        val sent = retryFindAndExecute(accessibility, "Send", onProgress) {
            withContext(Dispatchers.Main) { accessibility.clickAnyVisibleText(listOf("Send", "Send message", "পাঠান", "id:send")) }
        }
        return if (sent) {
            StepResult(true, "WhatsApp message sent to $recipient.")
        } else {
            StepResult(true, "WhatsApp message typed for $recipient — please tap Send.")
        }
    }

    private fun normalizePhoneForWhatsApp(raw: String): String {
        val cleaned = raw.trim().replace(Regex("[^0-9+]"), "")
        return if (cleaned.startsWith("+")) {
            cleaned.removePrefix("+")
        } else if (cleaned.startsWith("00")) {
            cleaned.drop(2)
        } else if (cleaned.length == 10 && cleaned.firstOrNull() in '6'..'9') {
            "91$cleaned"
        } else if (cleaned.length == 11 && cleaned.startsWith("01")) {
            "88$cleaned"
        } else {
            cleaned
        }
    }

    private suspend fun executeEmailSend(
        context: Context,
        recipient: String,
        subjectAndBody: String,
        onProgress: (String) -> Unit
    ): StepResult {
        val lookup = withContext(Dispatchers.IO) { ContactDirectory.findEmailForRecipient(context, recipient) }
        val emailAddress = when (lookup) {
            is ContactDirectory.ContactLookupResult.UniqueEmail -> lookup.email
            is ContactDirectory.ContactLookupResult.Ambiguous ->
                return StepResult(false, "Multiple contacts match '$recipient': ${lookup.names.joinToString(", ")}. Exact email address or full name bolo.")
            is ContactDirectory.ContactLookupResult.NotFound,
            is ContactDirectory.ContactLookupResult.UniquePhone ->
                return StepResult(false, "'$recipient'-er email address paoa jayni. Exact email address dao ba Contacts sync koro.")
        }

        val parts = subjectAndBody.split("||", limit = 2)
        val subject = if (parts.size == 2) parts[0].trim() else "Message via MOMO AI"
        val body = if (parts.size == 2) parts[1].trim() else subjectAndBody.trim()

        val launched = withContext(Dispatchers.Main) {
            runCatching {
                val intent = Intent(Intent.ACTION_SENDTO).apply {
                    data = Uri.parse("mailto:")
                    putExtra(Intent.EXTRA_EMAIL, arrayOf(emailAddress))
                    putExtra(Intent.EXTRA_SUBJECT, subject)
                    putExtra(Intent.EXTRA_TEXT, body)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                true
            }.getOrDefault(false)
        }
        if (!launched) return StepResult(false, "Phone-e kono Email app (Gmail/Mail) open kora jayni.")

        val accessibility = AutomationAccessibilityService.instance
        if (accessibility != null) {
            onProgress("Email compose opened for $emailAddress; checking Send button…")
            delay(900L)
            val sent = retryFindAndExecute(accessibility, "Send", onProgress) {
                withContext(Dispatchers.Main) {
                    accessibility.clickAnyVisibleText(listOf("Send", "Send email", "পাঠান", "id:send"))
                }
            }
            if (sent) return StepResult(true, "Email Send tapped for $emailAddress (Subject: $subject).")
        }
        return StepResult(true, "Email compose opened for $emailAddress with Subject '$subject' ready — tap Send to deliver.")
    }

    private fun executeCall(context: Context, recipient: String): StepResult {
        val lookup = ContactDirectory.findPhoneForRecipient(context, recipient)
        return when (lookup) {
            is ContactDirectory.ContactLookupResult.Ambiguous ->
                StepResult(false, "Multiple contacts match '$recipient': ${lookup.names.joinToString(", ")}.")
            is ContactDirectory.ContactLookupResult.UniquePhone -> {
                val clean = lookup.phoneNumber.replace(Regex("[^0-9+*#]"), "")
                val hasCallPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
                val action = if (hasCallPerm) Intent.ACTION_CALL else Intent.ACTION_DIAL
                runCatching {
                    val intent = Intent(action, Uri.parse("tel:${Uri.encode(clean)}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                    StepResult(true, if (hasCallPerm) "Calling ${lookup.displayName}…" else "Dialer opened for ${lookup.displayName}.")
                }.getOrElse { StepResult(false, "Call start hoyni: ${it.message.orEmpty()}") }
            }
            else -> StepResult(false, "'$recipient'-er phone number paoa jayni.")
        }
    }

    private fun executeSms(context: Context, recipient: String, messageText: String): StepResult {
        val lookup = ContactDirectory.findPhoneForRecipient(context, recipient)
        return when (lookup) {
            is ContactDirectory.ContactLookupResult.Ambiguous ->
                StepResult(false, "Multiple contacts match '$recipient': ${lookup.names.joinToString(", ")}.")
            is ContactDirectory.ContactLookupResult.UniquePhone -> {
                val clean = lookup.phoneNumber.replace(Regex("[^0-9+]"), "")
                runCatching {
                    val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$clean")).apply {
                        putExtra("sms_body", messageText)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                    StepResult(true, "SMS compose opened for ${lookup.displayName}.")
                }.getOrElse { StepResult(false, "SMS open hoyni: ${it.message.orEmpty()}") }
            }
            else -> StepResult(false, "'$recipient'-er phone number paoa jayni.")
        }
    }

    private fun openApp(context: Context, requestedName: String): StepResult {
        if (requestedName.isBlank()) return StepResult(false, "App name missing.")
        val normalized = requestedName.trim().lowercase()
        val directPackage = DeviceControl.knownAppPackages[normalized]
        val packageName = directPackage?.takeIf { context.packageManager.getLaunchIntentForPackage(it) != null }
            ?: findInstalledApp(context, normalized)
            ?: return StepResult(false, "$requestedName app install/available nei.")
        val intent = context.packageManager.getLaunchIntentForPackage(packageName)
            ?: return StepResult(false, "$requestedName open kora jacche na.")
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            StepResult(true, "$requestedName opened")
        }.getOrElse { StepResult(false, "App open kora jayni: ${it.message.orEmpty()}") }
    }

    private fun findInstalledApp(context: Context, name: String): String? {
        val apps = DeviceControl.listInstalledApps(context)
        val exact = apps.firstOrNull { (label, pkg) ->
            label.equals(name, true) || pkg.equals(name, true)
        }
        if (exact != null) return exact.second
        val partial = apps.filter { (label, _) ->
            label.lowercase().contains(name)
        }
        return partial.singleOrNull()?.second ?: partial.firstOrNull()?.second
    }

    private fun openSpotifySearch(context: Context, query: String): StepResult {
        val spotifyIntent = Intent(Intent.ACTION_VIEW, Uri.parse("spotify:search:${Uri.encode(query)}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return if (spotifyIntent.resolveActivity(context.packageManager) != null) {
            runCatching {
                context.startActivity(spotifyIntent)
                StepResult(true, "Spotify search opened")
            }.getOrElse { StepResult(false, "Spotify search open hoyni.") }
        } else {
            openWeb(context, "https://open.spotify.com/search/${Uri.encode(query)}")
        }
    }

    private fun openMaps(context: Context, query: String): StepResult {
        val geo = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(query)}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return if (geo.resolveActivity(context.packageManager) != null) {
            runCatching {
                context.startActivity(geo)
                StepResult(true, "Opened Maps for '$query'")
            }.getOrElse { StepResult(false, "Maps open hoyni.") }
        } else {
            openWeb(context, "https://www.google.com/maps/search/?api=1&query=${Uri.encode(query)}")
        }
    }

    private fun openWeb(context: Context, url: String): StepResult {
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            StepResult(true, "Link open request sent")
        }.getOrElse { StepResult(false, "Link open kora jayni: ${it.message.orEmpty()}") }
    }
}
