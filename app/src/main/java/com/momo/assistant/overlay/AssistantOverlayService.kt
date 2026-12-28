package com.momo.assistant.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Insets
import android.graphics.PixelFormat
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import com.momo.assistant.MainActivity
import com.momo.assistant.R
import com.momo.assistant.ai.AiProviderRegistry
import com.momo.assistant.ai.AiRequest
import com.momo.assistant.ai.GeminiClient
import com.momo.assistant.audio.ElevenLabsVoicePlayer
import com.momo.assistant.audio.MomoSfxPlayer
import com.momo.assistant.automation.ActionExecutor
import com.momo.assistant.automation.ActionPlan
import com.momo.assistant.automation.AutomationAccessibilityService
import com.momo.assistant.contacts.ContactDirectory
import com.momo.assistant.data.AssistantSettings
import com.momo.assistant.data.MomoDiagnosticsLog
import com.momo.assistant.data.SafetyMode
import com.momo.assistant.memory.MemoryStore
import com.momo.assistant.state.AssistantState
import com.momo.assistant.state.AssistantStateMachine
import com.momo.assistant.state.MessageRole
import com.momo.assistant.state.MessageStatus
import com.momo.assistant.state.VoiceLanguage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.isActive
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

class AssistantOverlayService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var windowManager: WindowManager
    private lateinit var audioManager: AudioManager
    private var overlayView: ComposeView? = null
    private var overlayOwner: OverlayLifecycleOwner? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var recognizerSessionActive = false
    private var speechStartJob: Job? = null
    private var speechLanguageOverride: String? = null
    private var textToSpeech: TextToSpeech? = null
    private var ttsReady = false
    private var ttsWatchdogJob: Job? = null
    private var elevenLabsPlayer: ElevenLabsVoicePlayer? = null
    private var sfxPlayer: MomoSfxPlayer? = null
    private var activeRequestJob: Job? = null
    private var flingJob: Job? = null
    private var screenWatchJob: Job? = null
    private var audioFocusRequest: AudioFocusRequest? = null

    private val recentConversation = mutableListOf<String>()
    private var pendingUserRequest: String? = null
    private var voiceCallActive = false
    private var wakePhraseEnabled = false
    private var listeningForWakePhrase = false
    private var awaitingWakeCommand = false
    private var lastPartialSpeech = ""
    private var settings = AssistantSettings.Snapshot()

    override fun onCreate() {
        super.onCreate()
        settings = AssistantSettings.load(this)
        applySettingsToUi()

        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        sfxPlayer = MomoSfxPlayer(this).apply { enabled = settings.sfxEnabled }
        elevenLabsPlayer = ElevenLabsVoicePlayer(this, scope)

        createNotificationChannel()
        startAssistantForeground()
        initTextToSpeech()

        OverlayUiState.contactsCount = ContactDirectory.cachedCount()
        OverlayUiState.isRunning = true
        OverlayUiState.panelExpanded = false
        setAssistantState(AssistantState.IDLE)

        attachOverlay()
        createSpeechRecognizer()
        startAllTimeScreenWatch()
        sfxPlayer?.play(MomoSfxPlayer.Cue.START)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_RELOAD_SETTINGS -> {
                settings = AssistantSettings.load(this)
                speechLanguageOverride = null
                applySettingsToUi()
                sfxPlayer?.enabled = settings.sfxEnabled
                applyTtsSettings()
                clampCurrentOverlayIntoBounds()
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun applySettingsToUi() {
        OverlayUiState.characterSize = settings.overlaySize
        OverlayUiState.characterStyle = settings.characterStyle
        OverlayUiState.ttsEnabled = settings.ttsEnabled
        OverlayUiState.reducedMotion = settings.reducedMotion
        OverlayUiState.allTimeScreenAnalysis = settings.allTimeScreenAnalysis
    }

    private fun startAllTimeScreenWatch() {
        screenWatchJob?.cancel()
        screenWatchJob = scope.launch {
            while (isActive) {
                if (settings.allTimeScreenAnalysis && !OverlayUiState.busy) {
                    val acc = AutomationAccessibilityService.instance
                    if (acc != null) {
                        val pkg = acc.foregroundPackageName().orEmpty()
                        val text = acc.readVisibleText()
                        if (pkg.isNotBlank()) OverlayUiState.liveForegroundApp = pkg
                        if (text.isNotBlank()) OverlayUiState.liveScreenSummary = text.take(4000)
                    }
                }
                delay(2_500L)
            }
        }
    }

    private fun setAssistantState(target: AssistantState) {
        val next = AssistantStateMachine.transition(OverlayUiState.assistantState, target)
        OverlayUiState.assistantState = next
        OverlayUiState.listening = next == AssistantState.LISTENING
        OverlayUiState.busy = next == AssistantState.THINKING
        OverlayUiState.speaking = next == AssistantState.SPEAKING
        if (next != AssistantState.LISTENING) {
            OverlayUiState.micLevel = 0f
        }
    }

    private fun initTextToSpeech() {
        textToSpeech = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
                applyTtsSettings()
            }
        }.also { tts ->
            tts.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    scope.launch {
                        if (OverlayUiState.assistantState != AssistantState.LISTENING) {
                            setAssistantState(AssistantState.SPEAKING)
                        }
                    }
                }

                override fun onError(utteranceId: String?) {
                    scope.launch {
                        ttsWatchdogJob?.cancel()
                        abandonAudioFocus()
                        if (OverlayUiState.assistantState == AssistantState.SPEAKING) {
                            setAssistantState(AssistantState.IDLE)
                        }
                        if (wakePhraseEnabled) scheduleWakePhraseRestart()
                    }
                }

                override fun onStop(utteranceId: String?, interrupted: Boolean) {
                    scope.launch {
                        ttsWatchdogJob?.cancel()
                        abandonAudioFocus()
                        if (OverlayUiState.assistantState == AssistantState.SPEAKING) {
                            setAssistantState(AssistantState.IDLE)
                        }
                    }
                }

                override fun onDone(utteranceId: String?) {
                    scope.launch {
                        ttsWatchdogJob?.cancel()
                        abandonAudioFocus()
                        if (OverlayUiState.assistantState == AssistantState.SPEAKING) {
                            setAssistantState(AssistantState.IDLE)
                        }
                        if (utteranceId == "momo_reply") {
                            if (voiceCallActive) {
                                delay(260L)
                                if (voiceCallActive && !OverlayUiState.busy) startCommandListening()
                            } else if (wakePhraseEnabled) {
                                delay(350L)
                                if (!wakePhraseEnabled) return@launch
                                if (awaitingWakeCommand) startCommandListening() else scheduleWakePhraseRestart()
                            }
                        }
                    }
                }
            })
        }
    }

    private fun applyTtsSettings() {
        val tts = textToSpeech ?: return
        if (!ttsReady) return
        val tag = settings.voiceLanguage.tag
        val desiredLocale = if (tag.isNotBlank()) Locale.forLanguageTag(tag) else Locale.getDefault()
        val result = tts.setLanguage(desiredLocale)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            tts.setLanguage(Locale.getDefault())
        }
        tts.setSpeechRate(AssistantSettings.clampSpeechRate(settings.ttsRate))
        tts.setPitch(1.0f)
    }

    private fun requestAudioFocus(): Boolean {
        return runCatching {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attrs)
                .setOnAudioFocusChangeListener { change ->
                    if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                        stopSpeaking()
                    }
                }
                .build()
            audioFocusRequest = req
            audioManager.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }.getOrDefault(true)
    }

    private fun abandonAudioFocus() {
        audioFocusRequest?.let { req ->
            runCatching { audioManager.abandonAudioFocusRequest(req) }
        }
        audioFocusRequest = null
    }

    private fun startAssistantForeground() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, AssistantOverlayService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_momo)
            .setContentTitle("Momo AI is active")
            .setContentText(
                if (wakePhraseEnabled) "Wake phrase enabled: listening for Hello Momo."
                else "Tap Momo for voice • Hold or double-tap for chat."
            )
            .setContentIntent(openApp)
            .addAction(Notification.Action.Builder(null, "Stop Momo", stopIntent).build())
            .setOngoing(true)
            .build()
    }

    private fun usableBounds(): Triple<Int, Int, Pair<Int, Int>> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = windowManager.currentWindowMetrics
            val insets: Insets = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            )
            val width = metrics.bounds.width() - insets.left - insets.right
            val height = metrics.bounds.height() - insets.top - insets.bottom
            return Triple(width.coerceAtLeast(1), height.coerceAtLeast(1), insets.left to insets.top)
        }
        val metrics = resources.displayMetrics
        return Triple(metrics.widthPixels.coerceAtLeast(1), metrics.heightPixels.coerceAtLeast(1), 0 to 0)
    }

    private fun attachOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Momo needs Display over other apps permission.", Toast.LENGTH_LONG).show()
            stopSelf()
            return
        }
        val (usableW, usableH, origin) = usableBounds()
        val approxW = (settings.overlaySize.sizeDp * resources.displayMetrics.density * 1.4f).toInt()
        val approxH = (settings.overlaySize.sizeDp * resources.displayMetrics.density * 1.3f).toInt()

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = origin.first + ((usableW - approxW).coerceAtLeast(0) * settings.overlayXRatio).toInt()
            y = origin.second + ((usableH - approxH).coerceAtLeast(0) * settings.overlayYRatio).toInt()
        }

        val owner = OverlayLifecycleOwner()
        val view = ComposeView(this).apply {
            // 1) Owners first (preserves ViewTreeLifecycleOwner / SavedStateRegistryOwner / ViewModelStoreOwner bridge).
            owner.installOn(this)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            // 2) Content.
            setContent {
                MomoOverlayContent(
                    onSend = ::handleInput,
                    onMic = ::toggleListening,
                    onStopSpeech = ::stopSpeaking,
                    onTogglePauseSpeech = ::togglePauseSpeech,
                    onCancelRequest = ::cancelActiveRequest,
                    onToggleMute = ::toggleMute,
                    onToggleVoiceCall = ::toggleVoiceCall,
                    onToggleWakePhrase = ::toggleWakePhrase,
                    onAnalyzeScreen = ::analyzeCurrentScreen,
                    onClearContext = ::clearConversationContext,
                    onTogglePanel = ::togglePanel,
                    onConfirm = ::confirmPendingPlan,
                    onCancel = ::cancelPendingPlan,
                    onClose = { stopSelf() },
                    onDrag = ::moveOverlay,
                    onDragEnd = ::persistOverlayPosition,
                    onFling = ::flingOverlay
                )
            }
        }
        // 3) Start lifecycle BEFORE WindowManager.addView.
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
        flingJob?.cancel()
        applyOverlayStep(dx.toInt(), dy.toInt())
    }

    private fun applyOverlayStep(dx: Int, dy: Int): Pair<Boolean, Boolean> {
        val params = layoutParams ?: return false to false
        val view = overlayView ?: return false to false
        val (usableW, usableH, origin) = usableBounds()
        val maxX = (origin.first + usableW - view.width).coerceAtLeast(origin.first)
        val maxY = (origin.second + usableH - view.height).coerceAtLeast(origin.second)
        val rawX = params.x + dx
        val rawY = params.y + dy
        val hitX = rawX <= origin.first || rawX >= maxX
        val hitY = rawY <= origin.second || rawY >= maxY
        params.x = rawX.coerceIn(origin.first, maxX)
        params.y = rawY.coerceIn(origin.second, maxY)
        runCatching { windowManager.updateViewLayout(view, params) }
        return hitX to hitY
    }

    private fun flingOverlay(vxInit: Float, vyInit: Float) {
        flingJob?.cancel()
        flingJob = scope.launch {
            var vx = vxInit
            var vy = vyInit
            var bouncedOnce = false
            val dt = 0.016f
            repeat(85) {
                val (hitX, hitY) = applyOverlayStep((vx * dt).toInt(), (vy * dt).toInt())
                if (hitX && kotlin.math.abs(vx) > 120f) {
                    if (!bouncedOnce) {
                        OverlayUiState.triggerWallBounce(kotlin.math.abs(vx), horizontal = true)
                        bouncedOnce = true
                    }
                    vx = -vx * 0.56f
                }
                if (hitY && kotlin.math.abs(vy) > 120f) {
                    if (!bouncedOnce) {
                        OverlayUiState.triggerWallBounce(kotlin.math.abs(vy), horizontal = false)
                        bouncedOnce = true
                    }
                    vy = -vy * 0.56f
                }
                vx *= 0.91f
                vy *= 0.91f
                if (kotlin.math.hypot(vx, vy) < 35f) return@launch
                delay(16L)
            }
        }.also { job ->
            job.invokeOnCompletion { persistOverlayPosition() }
        }
    }

    private fun clampCurrentOverlayIntoBounds() {
        moveOverlay(0f, 0f)
    }

    private fun persistOverlayPosition() {
        val params = layoutParams ?: return
        val view = overlayView ?: return
        val (usableW, usableH, origin) = usableBounds()
        val rangeX = (usableW - view.width).coerceAtLeast(1)
        val rangeY = (usableH - view.height).coerceAtLeast(1)
        val xRatio = (params.x - origin.first).toFloat() / rangeX.toFloat()
        val yRatio = (params.y - origin.second).toFloat() / rangeY.toFloat()
        AssistantSettings.saveOverlayPositionRatio(this, xRatio, yRatio)
    }

    private fun setOverlayFocusable(focusable: Boolean) {
        val params = layoutParams ?: return
        val view = overlayView ?: return
        val newFlags = if (focusable) {
            params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        } else {
            params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        if (params.flags != newFlags) {
            params.flags = newFlags
            runCatching { windowManager.updateViewLayout(view, params) }
        }
    }

    private fun togglePanel() {
        sfxPlayer?.play(MomoSfxPlayer.Cue.CLICK)
        val next = !OverlayUiState.panelExpanded
        OverlayUiState.panelExpanded = next
        setOverlayFocusable(next)
        clampCurrentOverlayIntoBounds()
    }

    private fun toggleMute() {
        val next = !settings.ttsEnabled
        settings = settings.copy(ttsEnabled = next)
        AssistantSettings.saveTtsEnabled(this, next)
        OverlayUiState.ttsEnabled = next
        if (!next) stopSpeaking()
        sfxPlayer?.play(MomoSfxPlayer.Cue.CLICK)
    }

    private fun togglePauseSpeech() {
        val pausedNow = elevenLabsPlayer?.togglePause() ?: false
        OverlayUiState.speechPaused = pausedNow
    }

    private fun stopSpeaking() {
        ttsWatchdogJob?.cancel()
        ttsWatchdogJob = null
        runCatching { elevenLabsPlayer?.stop() }
        OverlayUiState.speechPaused = false
        runCatching { textToSpeech?.stop() }
        abandonAudioFocus()
        if (OverlayUiState.assistantState == AssistantState.SPEAKING) {
            setAssistantState(AssistantState.IDLE)
        }
    }

    private fun cancelActiveRequest() {
        activeRequestJob?.cancel()
        activeRequestJob = null
        stopSpeaking()
        setAssistantState(AssistantStateMachine.afterCancel(OverlayUiState.assistantState))
        OverlayUiState.message = "Request cancelled."
        sfxPlayer?.play(MomoSfxPlayer.Cue.VOICE_STOP)
    }

    private fun createSpeechRecognizer(forceDefault: Boolean = true) {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            OverlayUiState.message = "Ei phone-e speech recognition service available nei. Keyboard diye likhte paro."
            return
        }
        val recognizerInstance = runCatching {
            if (!forceDefault && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
            } else {
                SpeechRecognizer.createSpeechRecognizer(this)
            }
        }.getOrElse {
            SpeechRecognizer.createSpeechRecognizer(this)
        }
        speechRecognizer = recognizerInstance.also { recognizer ->
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: android.os.Bundle?) {
                    recognizerSessionActive = true
                    lastPartialSpeech = ""
                    OverlayUiState.micLevel = 0.1f
                    setAssistantState(AssistantState.LISTENING)
                    OverlayUiState.emotion = if (listeningForWakePhrase) "sleepy" else "wink"
                    OverlayUiState.message = if (listeningForWakePhrase) "Wake mode ON — say ‘Hello Momo’" else "Listening… bolo"
                }

                override fun onBeginningOfSpeech() {
                    OverlayUiState.micLevel = 0.35f
                }

                override fun onRmsChanged(rmsdB: Float) {
                    if (OverlayUiState.assistantState == AssistantState.LISTENING) {
                        OverlayUiState.micLevel = ((rmsdB + 2f) / 10f).coerceIn(0.05f, 1f)
                    }
                }

                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() {
                    recognizerSessionActive = false
                    OverlayUiState.micLevel = 0f
                    if (!listeningForWakePhrase && OverlayUiState.assistantState == AssistantState.LISTENING) {
                        OverlayUiState.message = "Processing voice…"
                    }
                }

                override fun onError(error: Int) {
                    recognizerSessionActive = false
                    OverlayUiState.micLevel = 0f

                    // Auto-fallback from unsupported Bengali/Hindi voice pack to en-IN once so voice works seamlessly.
                    if ((error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                            error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE) &&
                        speechLanguageOverride == null &&
                        settings.voiceLanguage != VoiceLanguage.ENGLISH
                    ) {
                        speechLanguageOverride = VoiceLanguage.ENGLISH.tag
                        rebuildSpeechRecognizer()
                        if (!wakePhraseEnabled) {
                            OverlayUiState.message = "Switching voice recognizer to English fallback…"
                            scope.launch {
                                delay(200L)
                                startCommandListening()
                            }
                            return
                        }
                    }

                    if (error == SpeechRecognizer.ERROR_CLIENT || error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) {
                        rebuildSpeechRecognizer()
                    }

                    if (wakePhraseEnabled) {
                        setAssistantState(AssistantState.IDLE)
                        if (awaitingWakeCommand) {
                            awaitingWakeCommand = false
                            OverlayUiState.message = "Command ta clear shona jayni. Wake mode ready."
                        }
                        scheduleWakePhraseRestart()
                    } else {
                        val fallbackText = lastPartialSpeech.trim()
                        lastPartialSpeech = ""
                        if (!listeningForWakePhrase && fallbackText.isNotBlank() &&
                            (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                        ) {
                            sfxPlayer?.play(MomoSfxPlayer.Cue.RECOGNIZED)
                            OverlayUiState.input = fallbackText
                            handleInput(fallbackText)
                            return
                        }
                        setAssistantState(AssistantState.ERROR)
                        OverlayUiState.emotion = "thinking"
                        OverlayUiState.message = when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                                "Kichu shona jayni. Abar tap kore bolo."
                            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                                "Voice-er jonno internet check koro ba type koro."
                            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                                "Voice language pack missing. Customize Momo-te English/System Default select koro."
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                                "Microphone permission allow koro."
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                                "Mic busy chilo. Ekhon abar tap koro."
                            else -> "Voice clear shona jayni (code $error). Abar bolo ba type koro."
                        }
                        sfxPlayer?.play(MomoSfxPlayer.Cue.VOICE_ERROR)
                    }
                }

                override fun onResults(results: android.os.Bundle?) {
                    recognizerSessionActive = false
                    OverlayUiState.micLevel = 0f
                    val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull().orEmpty().trim()
                        .ifBlank { lastPartialSpeech.trim() }
                    lastPartialSpeech = ""
                    if (listeningForWakePhrase) {
                        setAssistantState(AssistantState.IDLE)
                        handleWakePhraseResult(spoken)
                    } else {
                        awaitingWakeCommand = false
                        if (spoken.isNotBlank()) {
                            sfxPlayer?.play(MomoSfxPlayer.Cue.RECOGNIZED)
                            OverlayUiState.input = spoken
                            handleInput(spoken)
                        } else {
                            setAssistantState(AssistantState.IDLE)
                            OverlayUiState.message = "Kichu bujhte parini. Abar bolo."
                            if (wakePhraseEnabled) scheduleWakePhraseRestart()
                        }
                    }
                }

                override fun onPartialResults(partialResults: android.os.Bundle?) {
                    if (listeningForWakePhrase) return
                    val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull().orEmpty().trim()
                    if (partial.isNotBlank()) {
                        lastPartialSpeech = partial
                        OverlayUiState.message = "“$partial”"
                    }
                }

                override fun onEvent(eventType: Int, params: android.os.Bundle?) = Unit
            })
        }
    }

    private fun rebuildSpeechRecognizer() {
        recognizerSessionActive = false
        android.os.Handler(mainLooper).post {
            if (overlayView == null) return@post
            runCatching { speechRecognizer?.destroy() }
            speechRecognizer = null
            createSpeechRecognizer(forceDefault = true)
        }
    }

    private fun toggleListening() {
        stopSpeaking()
        if (OverlayUiState.busy) {
            cancelActiveRequest()
        }
        if (OverlayUiState.listening && !listeningForWakePhrase) {
            recognizerSessionActive = false
            speechRecognizer?.stopListening()
            setAssistantState(AssistantState.IDLE)
            sfxPlayer?.play(MomoSfxPlayer.Cue.VOICE_STOP)
            return
        }
        if (wakePhraseEnabled) {
            wakePhraseEnabled = false
            listeningForWakePhrase = false
            awaitingWakeCommand = false
            OverlayUiState.wakePhraseEnabled = false
            runCatching { speechRecognizer?.cancel() }
            recognizerSessionActive = false
            updateForegroundNotification()
        }
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            setAssistantState(AssistantState.ERROR)
            OverlayUiState.message = "Microphone permission allow korte hobe."
            OverlayUiState.panelExpanded = true
            setOverlayFocusable(true)
            sfxPlayer?.play(MomoSfxPlayer.Cue.ERROR)
            return
        }
        startCommandListening()
    }

    private fun toggleVoiceCall() {
        if (voiceCallActive) {
            voiceCallActive = false
            OverlayUiState.voiceCallActive = false
            runCatching { speechRecognizer?.cancel() }
            recognizerSessionActive = false
            stopSpeaking()
            setAssistantState(AssistantState.IDLE)
            OverlayUiState.message = "Live Voice Call ended."
            sfxPlayer?.play(MomoSfxPlayer.Cue.VOICE_STOP)
            return
        }
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            OverlayUiState.message = "Microphone permission allow koro."
            return
        }
        voiceCallActive = true
        OverlayUiState.voiceCallActive = true
        wakePhraseEnabled = false
        OverlayUiState.wakePhraseEnabled = false
        OverlayUiState.message = "Live Voice Call ON — bolo, ami shunchi!"
        sfxPlayer?.play(MomoSfxPlayer.Cue.START)
        startCommandListening()
    }

    private fun toggleWakePhrase() {
        if (wakePhraseEnabled) {
            wakePhraseEnabled = false
            listeningForWakePhrase = false
            awaitingWakeCommand = false
            OverlayUiState.wakePhraseEnabled = false
            runCatching { speechRecognizer?.cancel() }
            recognizerSessionActive = false
            setAssistantState(AssistantState.IDLE)
            OverlayUiState.message = "Wake mode OFF."
            OverlayUiState.emotion = "happy"
            updateForegroundNotification()
            sfxPlayer?.play(MomoSfxPlayer.Cue.VOICE_STOP)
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
        OverlayUiState.message = "Wake mode ON — say ‘Hello Momo’."
        OverlayUiState.emotion = "sleepy"
        updateForegroundNotification()
        startWakePhraseListening()
    }

    private fun buildRecognizerIntent(
        partialResults: Boolean,
        maxResults: Int,
        silenceMs: Long = 3000L
    ): Intent {
        val langTag = speechLanguageOverride
            ?: settings.voiceLanguage.takeIf { it != VoiceLanguage.SYSTEM_DEFAULT }?.tag
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            if (!langTag.isNullOrBlank()) {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, langTag)
            }
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, partialResults)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, maxResults)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, silenceMs)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, silenceMs)
        }
    }

    private fun startWakePhraseListening() {
        if (!wakePhraseEnabled || OverlayUiState.busy || OverlayUiState.pendingPlan != null) return
        speechStartJob?.cancel()
        speechStartJob = scope.launch {
            if (recognizerSessionActive) {
                runCatching { speechRecognizer?.cancel() }
                recognizerSessionActive = false
                delay(150L)
            }
            val recognizer = speechRecognizer ?: run { createSpeechRecognizer(); speechRecognizer } ?: return@launch
            listeningForWakePhrase = true
            setAssistantState(AssistantState.LISTENING)
            runCatching {
                recognizerSessionActive = true
                recognizer.startListening(buildRecognizerIntent(partialResults = false, maxResults = 2, silenceMs = 2600L))
            }.onFailure {
                recognizerSessionActive = false
                listeningForWakePhrase = false
                setAssistantState(AssistantState.ERROR)
                OverlayUiState.message = "Wake phrase start hoyni: ${it.message}."
            }
        }
    }

    private fun startCommandListening() {
        speechStartJob?.cancel()
        speechStartJob = scope.launch {
            if (recognizerSessionActive) {
                runCatching { speechRecognizer?.cancel() }
                recognizerSessionActive = false
                delay(150L)
            }
            val recognizer = speechRecognizer ?: run { createSpeechRecognizer(); speechRecognizer } ?: return@launch
            listeningForWakePhrase = false
            lastPartialSpeech = ""
            setAssistantState(AssistantState.LISTENING)
            OverlayUiState.emotion = "wink"
            OverlayUiState.message = "Listening… bolo"
            runCatching {
                recognizerSessionActive = true
                recognizer.startListening(buildRecognizerIntent(partialResults = true, maxResults = 3, silenceMs = 3000L))
            }.onFailure {
                recognizerSessionActive = false
                setAssistantState(AssistantState.ERROR)
                OverlayUiState.message = "Command mic start hoyni: ${it.message}"
                if (wakePhraseEnabled) scheduleWakePhraseRestart()
            }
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
        sfxPlayer?.play(MomoSfxPlayer.Cue.WAKE)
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
            delay(900L)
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

    private fun analyzeCurrentScreen() {
        if (OverlayUiState.busy) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            OverlayUiState.message = "Visual screen analysis Android 11+ device-e available."
            OverlayUiState.addMessage(MessageRole.SYSTEM, OverlayUiState.message)
            return
        }
        val accessibility = AutomationAccessibilityService.instance
        if (accessibility == null) {
            OverlayUiState.message = "Age Momo Accessibility service enable koro."
            OverlayUiState.addMessage(MessageRole.SYSTEM, OverlayUiState.message)
            return
        }
        setAssistantState(AssistantState.THINKING)
        OverlayUiState.emotion = "deep_thinking"
        OverlayUiState.message = "Reading screen…"
        val pendingId = OverlayUiState.addMessage(MessageRole.ASSISTANT, "Analyzing current screen…", MessageStatus.SENDING)
        activeRequestJob?.cancel()
        activeRequestJob = scope.launch {
            val currentView = overlayView
            try {
                currentView?.visibility = View.INVISIBLE
                delay(200L)
                val screenshot = accessibility.captureScreenJpeg()
                    ?: throw IllegalStateException("Android screenshot capture fail koreche.")
                val visibleText = accessibility.readVisibleText()
                val plan = GeminiClient.createPlan(
                    applicationContext,
                    "Analyze the current phone screen clearly and concisely. Describe the app, visible content, and available actions.",
                    visibleText,
                    screenshot
                )
                OverlayUiState.pendingPlan = null
                OverlayUiState.message = plan.reply
                OverlayUiState.updateMessage(pendingId, plan.reply, MessageStatus.COMPLETED)
                OverlayUiState.emotion = "thinking"
                sfxPlayer?.play(MomoSfxPlayer.Cue.RESPONSE)
                speak(plan.reply)
            } catch (_: CancellationException) {
                OverlayUiState.updateMessage(pendingId, "Screen analysis cancelled.", MessageStatus.CANCELLED)
                setAssistantState(AssistantState.IDLE)
            } catch (error: Exception) {
                val msg = error.message ?: "Screen analysis complete hoyni."
                OverlayUiState.emotion = "crying"
                OverlayUiState.message = msg
                OverlayUiState.updateMessage(pendingId, msg, MessageStatus.FAILED)
                setAssistantState(AssistantState.ERROR)
                sfxPlayer?.play(MomoSfxPlayer.Cue.ERROR)
                speak(msg)
            } finally {
                currentView?.visibility = View.VISIBLE
                activeRequestJob = null
                if (OverlayUiState.assistantState == AssistantState.THINKING) {
                    setAssistantState(AssistantState.IDLE)
                }
            }
        }
    }

    private fun handleInput(input: String) {
        val text = input.trim()
        if (text.isBlank()) return
        if (OverlayUiState.busy) {
            activeRequestJob?.cancel()
            activeRequestJob = null
        }
        stopSpeaking()
        OverlayUiState.input = ""
        OverlayUiState.pendingPlan = null
        pendingUserRequest = null
        OverlayUiState.addMessage(MessageRole.USER, text)

        if (Regex("\\b(dance|nach|naach)\\b|নাচ", RegexOption.IGNORE_CASE).containsMatchIn(text)) {
            OverlayUiState.triggerPetDance()
            OverlayUiState.emotion = "cheering"
            val reply = "Yay! Dekho ami naachchi! ♪(´▽｀)"
            OverlayUiState.message = reply
            OverlayUiState.addMessage(MessageRole.ASSISTANT, reply, MessageStatus.COMPLETED)
            sfxPlayer?.play(MomoSfxPlayer.Cue.SUCCESS)
            speak(reply)
            return
        }
        if (Regex("\\b(spin|flip|twirl)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)) {
            OverlayUiState.triggerPetSpin()
            OverlayUiState.emotion = "laughing"
            val reply = "Wheee! 360° spin! (ﾉ◕ヮ◕)ﾉ*:・ﾟ✧"
            OverlayUiState.message = reply
            OverlayUiState.addMessage(MessageRole.ASSISTANT, reply, MessageStatus.COMPLETED)
            sfxPlayer?.play(MomoSfxPlayer.Cue.SUCCESS)
            speak(reply)
            return
        }
        if (Regex("\\b(wave|say hi)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)) {
            OverlayUiState.triggerPetWave()
            OverlayUiState.emotion = "happy"
            val reply = "Hii! Ami ekhane achi! (•◡•)ﾉ"
            OverlayUiState.message = reply
            OverlayUiState.addMessage(MessageRole.ASSISTANT, reply, MessageStatus.COMPLETED)
            sfxPlayer?.play(MomoSfxPlayer.Cue.SUCCESS)
            speak(reply)
            return
        }
        if (Regex("\\b(jump|hop)\\b|লাফাও", RegexOption.IGNORE_CASE).containsMatchIn(text)) {
            OverlayUiState.triggerPetHop()
            OverlayUiState.emotion = "happy"
            val reply = "Boing! (ﾉ^ヮ^)ﾉ*:・ﾟ✧"
            OverlayUiState.message = reply
            OverlayUiState.addMessage(MessageRole.ASSISTANT, reply, MessageStatus.COMPLETED)
            sfxPlayer?.play(MomoSfxPlayer.Cue.SUCCESS)
            speak(reply)
            return
        }

        val pendingReplyId = OverlayUiState.addMessage(MessageRole.ASSISTANT, "Thinking…", MessageStatus.SENDING)
        sfxPlayer?.play(MomoSfxPlayer.Cue.SENT)

        setAssistantState(AssistantState.THINKING)
        OverlayUiState.emotion = "deep_thinking"
        OverlayUiState.message = "Thinking…"
        activeRequestJob = scope.launch {
            try {
                val screenText = when {
                    needsScreenContext(text) -> AutomationAccessibilityService.instance?.readVisibleText().orEmpty()
                    settings.allTimeScreenAnalysis -> {
                        AutomationAccessibilityService.instance?.readVisibleText()?.take(4000)
                            ?: OverlayUiState.liveScreenSummary
                    }
                    else -> ""
                }
                val contactContext = ContactDirectory.contextForRequest(applicationContext, text)
                OverlayUiState.contactsCount = ContactDirectory.cachedCount()
                val contextHistory = (recentConversation.takeLast(12) + listOf(contactContext).filter { it.isNotBlank() }).joinToString("\n")
                val aiResp = AiProviderRegistry.planWithFallback(
                    applicationContext,
                    AiRequest(
                        userText = text,
                        visibleScreenText = screenText,
                        conversationContext = contextHistory
                    )
                )
                val plan = aiResp.plan
                rememberTurn("User: $text")
                rememberTurn("Momo: ${plan.reply}")
                OverlayUiState.emotion = plan.emotion

                val hasSensitive = plan.steps.any { it.isSensitiveByContent() }
                if (plan.steps.isEmpty()) {
                    OverlayUiState.message = plan.reply
                    OverlayUiState.updateMessage(pendingReplyId, plan.reply, MessageStatus.COMPLETED)
                    sfxPlayer?.play(MomoSfxPlayer.Cue.RESPONSE)
                    speak(plan.reply)
                } else if (settings.safetyMode == SafetyMode.OBSERVE) {
                    val obsMsg = "${plan.reply}\n\n[Observe Mode] Screen read only — device actions blocked."
                    OverlayUiState.message = obsMsg
                    OverlayUiState.updateMessage(pendingReplyId, obsMsg, MessageStatus.COMPLETED)
                    setAssistantState(AssistantState.IDLE)
                    speak(plan.reply)
                } else if ((settings.safetyMode == SafetyMode.ASSISTED && plan.needsHumanApproval(text)) ||
                    (settings.safetyMode == SafetyMode.AUTONOMOUS && hasSensitive)
                ) {
                    OverlayUiState.pendingPlan = plan
                    OverlayUiState.panelExpanded = true
                    setOverlayFocusable(true)
                    pendingUserRequest = text
                    val fullMsg = plan.reply + "\n\nReview steps below & tap Confirm."
                    OverlayUiState.message = fullMsg
                    OverlayUiState.updateMessage(pendingReplyId, fullMsg, MessageStatus.COMPLETED)
                    setAssistantState(AssistantState.IDLE)
                    speak(plan.reply)
                } else {
                    OverlayUiState.updateMessage(pendingReplyId, plan.reply, MessageStatus.COMPLETED)
                    executePlan(plan, humanApproved = false, originalRequest = text)
                }
            } catch (_: CancellationException) {
                OverlayUiState.updateMessage(pendingReplyId, "Cancelled.", MessageStatus.CANCELLED)
                setAssistantState(AssistantState.IDLE)
            } catch (error: Exception) {
                val msg = error.message ?: "Something went wrong. API key/network check koro."
                MomoDiagnosticsLog.record("ERROR", msg)
                OverlayUiState.emotion = "crying"
                OverlayUiState.message = msg
                OverlayUiState.updateMessage(pendingReplyId, msg, MessageStatus.FAILED)
                setAssistantState(AssistantState.ERROR)
                sfxPlayer?.play(MomoSfxPlayer.Cue.ERROR)
                speak(msg)
            } finally {
                activeRequestJob = null
                if (OverlayUiState.assistantState == AssistantState.THINKING) {
                    setAssistantState(AssistantState.IDLE)
                }
            }
        }
    }

    private fun needsScreenContext(request: String): Boolean {
        val uiIntent = Regex(
            "\\b(open|launch|search|find|tap|click|cluck|press|type|write|send|sent|follow|like|comment|gif|share|scroll|read|screen|profile|reel|chat|message|email|mail|call|play|this|that|here)\\b",
            RegexOption.IGNORE_CASE
        )
        val appNames = Regex(
            "\\b(instagram|insta|whatsapp|youtube|spotify|chrome|browser|gmail|telegram|facebook|messenger|maps)\\b",
            RegexOption.IGNORE_CASE
        )
        return uiIntent.containsMatchIn(request) || appNames.containsMatchIn(request)
    }

    private fun clearConversationContext() {
        recentConversation.clear()
        pendingUserRequest = null
        OverlayUiState.pendingPlan = null
        OverlayUiState.clearMessages()
        OverlayUiState.message = "Conversation cleared."
        OverlayUiState.emotion = "happy"
        setAssistantState(AssistantState.IDLE)
        sfxPlayer?.play(MomoSfxPlayer.Cue.CLICK)
    }

    private fun confirmPendingPlan() {
        val plan = OverlayUiState.pendingPlan ?: return
        val age = System.currentTimeMillis() - plan.createdAtMillis
        if (age > 300_000L) {
            OverlayUiState.pendingPlan = null
            pendingUserRequest = null
            OverlayUiState.message = "Plan expired (5 min). Please ask again."
            OverlayUiState.emotion = "thinking"
            return
        }
        val originalRequest = pendingUserRequest.orEmpty()
        OverlayUiState.pendingPlan = null
        setAssistantState(AssistantState.THINKING)
        activeRequestJob = scope.launch {
            try {
                executePlan(plan, humanApproved = true, originalRequest = originalRequest)
            } catch (_: CancellationException) {
                setAssistantState(AssistantState.IDLE)
            } catch (error: Exception) {
                pendingUserRequest = null
                val msg = error.message ?: "Action failed."
                OverlayUiState.emotion = "crying"
                OverlayUiState.message = msg
                OverlayUiState.addMessage(MessageRole.ASSISTANT, msg, MessageStatus.FAILED)
                setAssistantState(AssistantState.ERROR)
                sfxPlayer?.play(MomoSfxPlayer.Cue.ERROR)
                speak(msg)
            } finally {
                activeRequestJob = null
                if (OverlayUiState.assistantState == AssistantState.THINKING) {
                    setAssistantState(AssistantState.IDLE)
                }
            }
        }
    }

    private fun cancelPendingPlan() {
        OverlayUiState.pendingPlan = null
        pendingUserRequest = null
        OverlayUiState.emotion = "happy"
        OverlayUiState.message = "Action cancelled."
        OverlayUiState.addMessage(MessageRole.SYSTEM, "Action cancelled.")
        setAssistantState(AssistantState.IDLE)
        sfxPlayer?.play(MomoSfxPlayer.Cue.VOICE_STOP)
        speak("Okay, action cancelled.")
    }

    private suspend fun executePlan(
        plan: ActionPlan,
        humanApproved: Boolean,
        originalRequest: String = ""
    ) {
        val isUiAutomation = plan.steps.any {
            it.type !in setOf("pet_action", "media_control", "toggle_flashlight")
        }
        val wasPanelExpanded = OverlayUiState.panelExpanded
        if (isUiAutomation) {
            // Collapse the chat card during UI automation so Momo never blocks Instagram/WhatsApp/Gmail controls!
            OverlayUiState.panelExpanded = false
            setOverlayFocusable(false)
            delay(120L)
        }

        OverlayUiState.message = plan.reply
        val onProgress: (String) -> Unit = { progress ->
            OverlayUiState.message = progress
            OverlayUiState.emotion = when {
                progress.contains("screen", true) -> "deep_thinking"
                progress.contains("search", true) -> "coding"
                progress.contains("verified", true) || progress.contains("completed", true) -> "cheering"
                else -> "working"
            }
        }

        val isInstagramWorkflow = Regex("insta(gram)?", RegexOption.IGNORE_CASE).containsMatchIn(originalRequest) &&
            Regex("follow|fol+o[nw]?|follw|like|comment|gif|share|shear|reel|ফলো|লাইক|কমেন্ট|শেয়ার|শেয়ার", RegexOption.IGNORE_CASE)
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

        OverlayUiState.message = result
        OverlayUiState.addMessage(MessageRole.ASSISTANT, result)
        MomoDiagnosticsLog.record("EXEC", result)
        MemoryStore.recordTaskHistory(applicationContext, "${originalRequest.take(60)} -> ${result.take(120)}")
        OverlayUiState.emotion = when {
            result.contains("completed", true) || result.contains("sent", true) || result.contains("dancing", true) -> "cheering"
            result.contains("safe stop", true) -> "angry"
            else -> "happy"
        }
        if (result.contains("completed", true) || result.contains("sent", true)) {
            sfxPlayer?.play(MomoSfxPlayer.Cue.SUCCESS)
        }
        if (wasPanelExpanded && result.contains("safe stop", true)) {
            OverlayUiState.panelExpanded = true
            setOverlayFocusable(true)
        }
        pendingUserRequest = null
        rememberTurn("Momo action result: ${result.take(500)}")
        speak(result.take(360))
    }

    private suspend fun captureScreenForAutomation(): ByteArray? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val accessibility = AutomationAccessibilityService.instance ?: return null
        val currentView = overlayView
        return try {
            currentView?.visibility = View.INVISIBLE
            delay(150L)
            accessibility.captureScreenJpeg()
        } finally {
            currentView?.visibility = View.VISIBLE
        }
    }

    private fun rememberTurn(turn: String) {
        recentConversation += turn.take(1200)
        while (recentConversation.size > 16) recentConversation.removeAt(0)
    }

    private fun speak(text: String) {
        if (!settings.ttsEnabled || text.isBlank()) {
            if (OverlayUiState.assistantState == AssistantState.THINKING) setAssistantState(AssistantState.IDLE)
            if (wakePhraseEnabled) scheduleWakePhraseRestart()
            return
        }
        stopSpeaking()
        val eleven = elevenLabsPlayer
        if (settings.elevenLabsEnabled && eleven != null && eleven.isConfigured()) {
            requestAudioFocus()
            setAssistantState(AssistantState.SPEAKING)
            eleven.speak(
                text = text,
                onStarted = {
                    OverlayUiState.speechPaused = false
                    setAssistantState(AssistantState.SPEAKING)
                },
                onCompleted = {
                    abandonAudioFocus()
                    OverlayUiState.speechPaused = false
                    if (OverlayUiState.assistantState == AssistantState.SPEAKING) {
                        setAssistantState(AssistantState.IDLE)
                    }
                    if (voiceCallActive && !OverlayUiState.busy) {
                        scope.launch {
                            delay(260L)
                            if (voiceCallActive && !OverlayUiState.busy) startCommandListening()
                        }
                    } else if (wakePhraseEnabled) {
                        scheduleWakePhraseRestart()
                    }
                },
                onFallbackToSystemTts = {
                    speakWithSystemTts(text)
                }
            )
            return
        }
        speakWithSystemTts(text)
    }

    private fun speakWithSystemTts(text: String) {
        val tts = textToSpeech
        if (tts == null || !ttsReady) {
            if (OverlayUiState.assistantState == AssistantState.THINKING) setAssistantState(AssistantState.IDLE)
            if (wakePhraseEnabled) scheduleWakePhraseRestart()
            return
        }
        requestAudioFocus()
        setAssistantState(AssistantState.SPEAKING)
        val clipped = text.take(500)
        tts.speak(clipped, TextToSpeech.QUEUE_FLUSH, null, "momo_reply")

        ttsWatchdogJob?.cancel()
        ttsWatchdogJob = scope.launch {
            delay((clipped.length * 95L).coerceIn(4_000L, 26_000L))
            abandonAudioFocus()
            if (OverlayUiState.assistantState == AssistantState.SPEAKING) {
                setAssistantState(AssistantState.IDLE)
            }
        }
    }

    private fun updateForegroundNotification() {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Momo Assistant", NotificationManager.IMPORTANCE_LOW)
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        wakePhraseEnabled = false
        voiceCallActive = false
        listeningForWakePhrase = false
        awaitingWakeCommand = false
        speechStartJob?.cancel()
        ttsWatchdogJob?.cancel()
        flingJob?.cancel()
        activeRequestJob?.cancel()
        activeRequestJob = null
        scope.cancel()
        runCatching { speechRecognizer?.cancel() }
        runCatching { speechRecognizer?.destroy() }
        speechRecognizer = null
        recognizerSessionActive = false
        runCatching { elevenLabsPlayer?.release() }
        elevenLabsPlayer = null
        runCatching { textToSpeech?.stop() }
        runCatching { textToSpeech?.shutdown() }
        textToSpeech = null
        abandonAudioFocus()
        sfxPlayer?.release()
        sfxPlayer = null
        overlayView?.let { runCatching { windowManager.removeViewImmediate(it) } }
        overlayView = null
        layoutParams = null
        overlayOwner?.destroy()
        overlayOwner = null
        OverlayUiState.listening = false
        OverlayUiState.busy = false
        OverlayUiState.speaking = false
        OverlayUiState.micLevel = 0f
        OverlayUiState.isRunning = false
        OverlayUiState.panelExpanded = false
        OverlayUiState.pendingPlan = null
        OverlayUiState.wakePhraseEnabled = false
        OverlayUiState.voiceCallActive = false
        OverlayUiState.assistantState = AssistantState.IDLE
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.momo.assistant.action.STOP"
        const val ACTION_RELOAD_SETTINGS = "com.momo.assistant.action.RELOAD_SETTINGS"
        private const val CHANNEL_ID = "momo_assistant_channel"
        private const val NOTIFICATION_ID = 4001
    }
}
