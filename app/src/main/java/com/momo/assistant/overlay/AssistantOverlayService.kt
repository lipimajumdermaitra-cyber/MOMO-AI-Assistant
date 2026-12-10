package com.momo.assistant.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.WindowManager
import android.view.View
import android.widget.Toast
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import com.momo.assistant.MainActivity
import com.momo.assistant.ai.GeminiClient
import com.momo.assistant.contacts.ContactDirectory
import com.momo.assistant.automation.ActionExecutor
import com.momo.assistant.automation.ActionPlan
import com.momo.assistant.automation.AutomationAccessibilityService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.Locale

class AssistantOverlayService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var windowManager: WindowManager
    private var overlayView: ComposeView? = null
    private var overlayOwner: OverlayLifecycleOwner? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private val recentConversation = mutableListOf<String>()
    private var pendingUserRequest: String? = null
    private var wakePhraseEnabled = false
    private var listeningForWakePhrase = false
    private var awaitingWakeCommand = false

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startAssistantForeground()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        textToSpeech = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val result = textToSpeech?.setLanguage(Locale.forLanguageTag("bn-IN"))
                if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                    textToSpeech?.setLanguage(Locale.getDefault())
                }
            }
        }.also { tts ->
            tts.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit
                override fun onError(utteranceId: String?) {
                    if (wakePhraseEnabled) scheduleWakePhraseRestart()
                }
                override fun onDone(utteranceId: String?) {
                    if (utteranceId == "momo_reply" && wakePhraseEnabled) {
                        scope.launch {
                            kotlinx.coroutines.delay(350L)
                            if (!wakePhraseEnabled) return@launch
                            if (awaitingWakeCommand) startCommandListening() else scheduleWakePhraseRestart()
                        }
                    }
                }
            })
        }
        OverlayUiState.contactsCount = ContactDirectory.cachedCount()
        attachOverlay()
        createSpeechRecognizer()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Overlay is created once in onCreate(); repeated start requests must not create a second one.
        return START_NOT_STICKY
    }
    override fun onBind(intent: Intent?): IBinder? = null

    private fun startAssistantForeground() {
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Momo AI is active")
            .setContentText("Tap Voice, or explicitly enable Hello Momo wake phrase.")
            .setContentIntent(openApp)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun attachOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Momo needs Display over other apps permission.", Toast.LENGTH_LONG).show()
            stopSelf()
            return
        }
        val metrics = resources.displayMetrics
        val density = metrics.density
        val overlayWidthDp = (metrics.widthPixels / density - 20f).coerceIn(260f, 340f)
        val widthPx = (overlayWidthDp * density).toInt()
        val params = WindowManager.LayoutParams(
            widthPx,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            // TOP|START so x/y are plain pixel offsets from the top-left corner and drag can be clamped.
            gravity = Gravity.TOP or Gravity.START
            x = (metrics.widthPixels - widthPx - (8 * density).toInt()).coerceAtLeast(0)
            y = (metrics.heightPixels * 0.25f).toInt()
        }

        val owner = OverlayLifecycleOwner()
        val view = ComposeView(this).apply {
            // 1) Owners first (fixes ViewTreeLifecycleOwner / SavedStateRegistryOwner / ViewModelStoreOwner crashes).
            owner.installOn(this)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            // 2) Then content.
            setContent {
                MomoOverlayContent(
                    onSend = ::handleInput,
                    onMic = ::toggleListening,
                    onToggleWakePhrase = ::toggleWakePhrase,
                    onAnalyzeScreen = ::analyzeCurrentScreen,
                    onClearContext = ::clearConversationContext,
                    onConfirm = ::confirmPendingPlan,
                    onCancel = ::cancelPendingPlan,
                    onClose = { stopSelf() },
                    onDrag = ::moveOverlay
                )
            }
        }
        // 3) Lifecycle must be STARTED/RESUMED before the view attaches so Compose's recomposer runs.
        owner.start()
        try {
            windowManager.addView(view, params)
            overlayView = view
            overlayOwner = owner
            layoutParams = params
        } catch (error: Exception) {
            owner.destroy()
            Toast.makeText(this, "Momo overlay start hoyni: ${error.message}", Toast.LENGTH_LONG).show()
            stopSelf()
        }
    }

    private fun moveOverlay(dx: Float, dy: Float) {
        val params = layoutParams ?: return
        val view = overlayView ?: return
        val metrics = resources.displayMetrics
        val maxX = (metrics.widthPixels - view.width).coerceAtLeast(0)
        val maxY = (metrics.heightPixels - view.height).coerceAtLeast(0)
        params.x = (params.x + dx.toInt()).coerceIn(0, maxX)
        params.y = (params.y + dy.toInt()).coerceIn(0, maxY)
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    private fun createSpeechRecognizer(forceDefault: Boolean = false) {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            OverlayUiState.message = "Ei phone-e speech recognition service available nei. Keyboard diye likhte paro."
            return
        }
        val recognizerInstance = runCatching {
            if (!forceDefault && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
            } else {
                // Fallback: device's default recognizer; it may process audio remotely.
                SpeechRecognizer.createSpeechRecognizer(this)
            }
        }.getOrElse {
            SpeechRecognizer.createSpeechRecognizer(this)
        }
        speechRecognizer = recognizerInstance.also { recognizer ->
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: android.os.Bundle?) {
                    OverlayUiState.listening = true
                    OverlayUiState.emotion = if (listeningForWakePhrase) "sleepy" else "wink"
                    OverlayUiState.message = if (listeningForWakePhrase) "Wake phrase mode on. Say ‘Hello Momo’." else "Bolo, ami shunchi…"
                }
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() { /* Recognition result/error callback updates the listening state. */ }
                override fun onError(error: Int) {
                    OverlayUiState.listening = false
                    if (error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                        error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ||
                        error == SpeechRecognizer.ERROR_CLIENT
                    ) {
                        // On-device model may lack Bengali: rebuild with the system default recognizer once.
                        rebuildSpeechRecognizer()
                    }
                    if (wakePhraseEnabled) {
                        if (awaitingWakeCommand) {
                            awaitingWakeCommand = false
                            OverlayUiState.message = "Command ta clear shona jayni. Wake phrase abar try korchi."
                        }
                        scheduleWakePhraseRestart()
                    } else {
                        OverlayUiState.emotion = "thinking"
                        OverlayUiState.message = "Voice clear shona jayni. Abar bolo ba type koro."
                    }
                }
                override fun onResults(results: android.os.Bundle?) {
                    val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty().trim()
                    if (listeningForWakePhrase) {
                        OverlayUiState.listening = false
                        handleWakePhraseResult(spoken)
                    } else {
                        OverlayUiState.listening = false
                        awaitingWakeCommand = false
                        if (spoken.isNotBlank()) {
                            OverlayUiState.input = spoken
                            handleInput(spoken)
                        } else if (wakePhraseEnabled) {
                            scheduleWakePhraseRestart()
                        }
                    }
                }
                override fun onPartialResults(partialResults: android.os.Bundle?) = Unit
                override fun onEvent(eventType: Int, params: android.os.Bundle?) = Unit
            })
        }
    }

    private fun rebuildSpeechRecognizer() {
        // Never destroy a recognizer from inside its own callback: defer to the next main-loop turn.
        android.os.Handler(mainLooper).post {
            if (overlayView == null) return@post // service already torn down
            runCatching { speechRecognizer?.destroy() }
            speechRecognizer = null
            createSpeechRecognizer(forceDefault = true)
        }
    }

    private fun toggleListening() {
        if (OverlayUiState.listening && !listeningForWakePhrase) {
            speechRecognizer?.stopListening()
            OverlayUiState.listening = false
            return
        }
        if (wakePhraseEnabled) {
            wakePhraseEnabled = false
            listeningForWakePhrase = false
            awaitingWakeCommand = false
            OverlayUiState.wakePhraseEnabled = false
            speechRecognizer?.cancel()
            updateForegroundNotification()
        }
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            OverlayUiState.message = "Microphone permission app settings theke allow korte hobe."
            return
        }
        startCommandListening()
    }

    private fun toggleWakePhrase() {
        if (wakePhraseEnabled) {
            wakePhraseEnabled = false
            listeningForWakePhrase = false
            awaitingWakeCommand = false
            OverlayUiState.wakePhraseEnabled = false
            OverlayUiState.listening = false
            speechRecognizer?.cancel()
            OverlayUiState.message = "Hello Momo wake phrase off. Mic ekhon continuously shunchhe na."
            OverlayUiState.emotion = "happy"
            updateForegroundNotification()
            return
        }
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            OverlayUiState.message = "Wake phrase use korte microphone permission dorkar."
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            OverlayUiState.message = "Ei phone-e speech recognition service nei. Tap-to-talk use koro."
            return
        }
        wakePhraseEnabled = true
        awaitingWakeCommand = false
        OverlayUiState.wakePhraseEnabled = true
        OverlayUiState.message = "Experimental wake mode ON. Mic continuously phrase shunbe; notification/mic indicator visible thakbe."
        OverlayUiState.emotion = "sleepy"
        updateForegroundNotification()
        startWakePhraseListening()
    }

    private fun startWakePhraseListening() {
        if (!wakePhraseEnabled || OverlayUiState.busy || OverlayUiState.pendingPlan != null) return
        val recognizer = speechRecognizer ?: run { createSpeechRecognizer(); speechRecognizer } ?: return
        listeningForWakePhrase = true
        OverlayUiState.listening = true
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "bn-IN")
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 2)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L)
        }
        runCatching { recognizer.startListening(intent) }
            .onFailure {
                listeningForWakePhrase = false
                OverlayUiState.listening = false
                OverlayUiState.message = "Wake phrase listener start hoyni: ${it.message}. Tap-to-talk use koro."
            }
    }

    private fun startCommandListening() {
        val recognizer = speechRecognizer ?: run { createSpeechRecognizer(); speechRecognizer } ?: return
        listeningForWakePhrase = false
        OverlayUiState.listening = true
        OverlayUiState.emotion = "wink"
        OverlayUiState.message = "Ji, ami shunchi. Ebar tomar command bolo…"
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "bn-IN")
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }
        runCatching { recognizer.startListening(intent) }
            .onFailure {
                OverlayUiState.listening = false
                OverlayUiState.message = "Command mic start hoyni: ${it.message}"
                if (wakePhraseEnabled) scheduleWakePhraseRestart()
            }
    }

    private fun handleWakePhraseResult(spoken: String) {
        val wakePattern = Regex("(?i)(hello\\s+momo|hello\\s+muo|hey\\s+momo|হ্যালো\\s*মোমো|হেই\\s*মোমো)")
        val match = wakePattern.find(spoken)
        if (match == null) {
            scheduleWakePhraseRestart()
            return
        }
        listeningForWakePhrase = false
        wakeScreenBriefly()
        val remainder = spoken.removeRange(match.range).trim().trim(',', '.', '!', '?', ' ', '-')
        if (remainder.isNotBlank()) {
            awaitingWakeCommand = false
            handleInput(remainder)
        } else {
            awaitingWakeCommand = true
            OverlayUiState.emotion = "love"
            OverlayUiState.message = "Hello! Momo ekhane. Bolo ki korte hobe."
            speak("Hello! Momo ekhane. Bolo ki korte hobe.")
        }
    }

    private fun scheduleWakePhraseRestart() {
        if (!wakePhraseEnabled) return
        scope.launch {
            kotlinx.coroutines.delay(900L)
            if (wakePhraseEnabled && !OverlayUiState.busy && OverlayUiState.pendingPlan == null) {
                startWakePhraseListening()
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun wakeScreenBriefly() {
        runCatching {
            val power = getSystemService(POWER_SERVICE) as PowerManager
            val wakeLock = power.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                "$packageName:MomoWake"
            )
            wakeLock.acquire(5_000L)
        }
    }

    /** Capture is triggered only by the user pressing the Screen button in the floating UI. */
    private fun analyzeCurrentScreen() {
        if (OverlayUiState.busy) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            OverlayUiState.message = "Visual screen analysis Android 11+ device-e available. Visible text reading ekhono use korte paro."
            return
        }
        val accessibility = AutomationAccessibilityService.instance
        if (accessibility == null) {
            OverlayUiState.message = "Age Momo Accessibility service enable koro."
            return
        }
        OverlayUiState.busy = true
        OverlayUiState.emotion = "deep_thinking"
        OverlayUiState.message = "Current screen-er ekta screenshot Gemini-te analyze korchi…"
        scope.launch {
            val currentView = overlayView
            try {
                // Hide Momo briefly so the model sees the app underneath, not this overlay.
                currentView?.visibility = View.INVISIBLE
                kotlinx.coroutines.delay(220L)
                val screenshot = accessibility.captureScreenJpeg()
                    ?: throw IllegalStateException("Android screenshot capture fail koreche. Phone/OS capability check koro.")
                val visibleText = accessibility.readVisibleText()
                val plan = GeminiClient.createPlan(
                    applicationContext,
                    "Analyze the current phone screen. Describe the visible app, important text, and available controls. " +
                        "Do not perform any actions; return an empty steps array.",
                    visibleText,
                    screenshot
                )
                // This feature is read-only: never execute any model-produced steps from screen analysis.
                OverlayUiState.pendingPlan = null
                OverlayUiState.message = plan.reply
                OverlayUiState.emotion = "thinking"
                speak(plan.reply)
            } catch (error: Exception) {
                OverlayUiState.emotion = "crying"
                OverlayUiState.message = error.message ?: "Screen analysis complete hoyni."
                speak(OverlayUiState.message)
            } finally {
                currentView?.visibility = View.VISIBLE
                OverlayUiState.busy = false
            }
        }
    }

    private fun handleInput(input: String) {
        val text = input.trim()
        if (text.isBlank() || OverlayUiState.busy) return
        OverlayUiState.input = ""
        OverlayUiState.pendingPlan = null
        pendingUserRequest = null
        OverlayUiState.busy = true
        OverlayUiState.emotion = "deep_thinking"
        OverlayUiState.message = "Bujhe nichhi…"
        scope.launch {
            try {
                // Send foreground UI text only when a request needs device/UI context.
                // Ordinary chat does not attach private on-screen content to the Gemini request.
                val screenText = if (needsScreenContext(text)) {
                    AutomationAccessibilityService.instance?.readVisibleText().orEmpty()
                } else ""
                val contactContext = ContactDirectory.contextForRequest(applicationContext, text)
                OverlayUiState.contactsCount = ContactDirectory.cachedCount()
                val contextHistory = (recentConversation.takeLast(6) + listOf(contactContext).filter { it.isNotBlank() }).joinToString("\n")
                val plan = GeminiClient.createPlan(
                    applicationContext,
                    text,
                    screenText,
                    conversationContext = contextHistory
                )
                rememberTurn("User: $text")
                rememberTurn("Momo: ${plan.reply}")
                OverlayUiState.emotion = plan.emotion
                if (plan.steps.isEmpty()) {
                    OverlayUiState.message = plan.reply
                    speak(plan.reply)
                } else if (plan.needsHumanApproval(text)) {
                    OverlayUiState.pendingPlan = plan
                    pendingUserRequest = text
                    val instagramNotice = if (Regex("insta(gram)?", RegexOption.IGNORE_CASE).containsMatchIn(text) &&
                        Regex("follow|like|comment|share|shear|reel|ফলো|লাইক|কমেন্ট|শেয়ার|শেয়ার", RegexOption.IGNORE_CASE).containsMatchIn(text)) {
                        " Instagram foreground-e thakle workflow checkpoint-er screenshot Gemini-te pathano hobe (save kora hobe na)."
                    } else ""
                    OverlayUiState.message = plan.reply + "\n\nEta sensitive action. Recipient, exact text, profile, ebong prottek step check kore Confirm tap koro." + instagramNotice
                    speak("Action ready. Floating panel e review kore Confirm tap koro.")
                } else {
                    executePlan(plan, humanApproved = false, originalRequest = text)
                }
            } catch (error: Exception) {
                OverlayUiState.emotion = "crying"
                OverlayUiState.message = error.message ?: "Something went wrong. API key/network check koro."
                speak(OverlayUiState.message)
            } finally {
                OverlayUiState.busy = false
            }
        }
    }

    private fun needsScreenContext(request: String): Boolean {
        val uiIntent = Regex(
            "\\b(open|launch|search|find|tap|click|press|type|write|send|follow|like|comment|share|scroll|read|screen|profile|reel|chat|message|play)\\b",
            RegexOption.IGNORE_CASE
        )
        val appNames = Regex(
            "\\b(instagram|whatsapp|youtube|spotify|chrome|browser|gmail|telegram|facebook|messenger|maps)\\b",
            RegexOption.IGNORE_CASE
        )
        return uiIntent.containsMatchIn(request) || appNames.containsMatchIn(request)
    }

    private fun clearConversationContext() {
        recentConversation.clear()
        pendingUserRequest = null
        OverlayUiState.pendingPlan = null
        OverlayUiState.message = "Recent conversation context cleared."
        OverlayUiState.emotion = "happy"
    }

    private fun confirmPendingPlan() {
        val plan = OverlayUiState.pendingPlan ?: return
        val age = System.currentTimeMillis() - plan.createdAtMillis
        if (age > 90_000L) {
            OverlayUiState.pendingPlan = null
            pendingUserRequest = null
            OverlayUiState.message = "Plan-er 90 second expiry hoye geche. Screen abar check kore request ta notun kore dao."
            OverlayUiState.emotion = "thinking"
            return
        }
        val currentScreenText = AutomationAccessibilityService.instance?.readVisibleText().orEmpty()
        // Only compare when the plan was actually built with screen context (fingerprint 0 == empty text).
        if (plan.screenFingerprint != 0 && currentScreenText.hashCode() != plan.screenFingerprint) {
            OverlayUiState.pendingPlan = null
            pendingUserRequest = null
            OverlayUiState.message = "Review-er por screen change hoyeche. Wrong person/button-e action na hoy tai plan cancel korlam. Notun kore request dao."
            OverlayUiState.emotion = "angry"
            return
        }
        val originalRequest = pendingUserRequest.orEmpty()
        OverlayUiState.pendingPlan = null
        OverlayUiState.busy = true
        scope.launch {
            try { executePlan(plan, humanApproved = true, originalRequest = originalRequest) }
            catch (error: Exception) {
                pendingUserRequest = null
                OverlayUiState.emotion = "crying"
                OverlayUiState.message = error.message ?: "Action failed."
                speak(OverlayUiState.message)
            } finally { OverlayUiState.busy = false }
        }
    }

    private fun cancelPendingPlan() {
        OverlayUiState.pendingPlan = null
        pendingUserRequest = null
        OverlayUiState.emotion = "happy"
        OverlayUiState.message = "Thik ache, action cancel kore dilam."
        speak("Okay, action cancelled.")
    }

    private suspend fun executePlan(
        plan: ActionPlan,
        humanApproved: Boolean,
        originalRequest: String = ""
    ) {
        OverlayUiState.message = plan.reply
        val onProgress: (String) -> Unit = { progress ->
            OverlayUiState.message = progress
            OverlayUiState.emotion = when {
                progress.contains("screen bujhe", true) -> "deep_thinking"
                progress.contains("search", true) -> "coding"
                progress.contains("verified", true) -> "cheering"
                progress.contains("Reading", true) -> "thinking"
                else -> "working"
            }
        }
        val isInstagramWorkflow = Regex("insta(gram)?", RegexOption.IGNORE_CASE).containsMatchIn(originalRequest) &&
            Regex("follow|like|comment|share|shear|reel|ফলো|লাইক|কমেন্ট|শেয়ার|শেয়ার", RegexOption.IGNORE_CASE)
                .containsMatchIn(originalRequest)
        val result = if (isInstagramWorkflow && humanApproved) {
            ActionExecutor.executeInstagramAdaptive(
                context = applicationContext,
                userRequest = originalRequest,
                approvedPlan = plan,
                captureScreenshot = ::captureScreenForAutomation,
                onProgress = onProgress
            )
        } else {
            ActionExecutor.execute(applicationContext, plan.steps, humanApproved, onProgress)
        }
        OverlayUiState.message = plan.reply + "\n\n" + result
        OverlayUiState.emotion = when {
            result.startsWith("All planned steps completed") -> "cheering"
            result.contains("verified step(s)", true) -> "thinking"
            result.contains("safe stop", true) -> "angry"
            else -> "thinking"
        }
        pendingUserRequest = null
        rememberTurn("Momo action result: ${result.take(500)}")
        speak((plan.reply + ". " + result).take(500))
    }

    /** Screenshot capture is tied to the user-approved Instagram workflow and hides Momo briefly. */
    private suspend fun captureScreenForAutomation(): ByteArray? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val accessibility = AutomationAccessibilityService.instance ?: return null
        val currentView = overlayView
        return try {
            currentView?.visibility = View.INVISIBLE
            kotlinx.coroutines.delay(180L)
            accessibility.captureScreenJpeg()
        } finally {
            currentView?.visibility = View.VISIBLE
        }
    }

    private fun rememberTurn(turn: String) {
        recentConversation += turn.take(1200)
        while (recentConversation.size > 10) recentConversation.removeAt(0)
    }

    private fun speak(text: String) {
        val tts = textToSpeech
        if (tts == null) {
            if (wakePhraseEnabled) scheduleWakePhraseRestart()
            return
        }
        tts.speak(text.take(500), TextToSpeech.QUEUE_FLUSH, null, "momo_reply")
    }

    private fun updateForegroundNotification() {
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Momo AI is active")
            .setContentText(if (wakePhraseEnabled) "Wake phrase enabled: microphone listening for Hello Momo." else "Microphone is used only for tap-to-talk.")
            .setContentIntent(openApp)
            .setOngoing(true)
            .build()
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, notification)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Momo Assistant", NotificationManager.IMPORTANCE_LOW)
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        // 1) stop producers of callbacks
        wakePhraseEnabled = false
        listeningForWakePhrase = false
        awaitingWakeCommand = false
        scope.cancel()
        runCatching { speechRecognizer?.cancel() }
        runCatching { speechRecognizer?.destroy() }
        speechRecognizer = null
        runCatching { textToSpeech?.stop() }
        runCatching { textToSpeech?.shutdown() }
        textToSpeech = null
        // 2) remove the window, THEN end the lifecycle (Compose disposes on detach)
        overlayView?.let { runCatching { windowManager.removeViewImmediate(it) } }
        overlayView = null
        layoutParams = null
        overlayOwner?.destroy()
        overlayOwner = null
        // 3) reset shared UI state so a restart begins clean
        OverlayUiState.listening = false
        OverlayUiState.busy = false
        OverlayUiState.pendingPlan = null
        OverlayUiState.wakePhraseEnabled = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "momo_assistant_channel"
        private const val NOTIFICATION_ID = 4001
    }
}
