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
import com.momo.assistant.ai.GeminiClient
import com.momo.assistant.audio.MomoSfxPlayer
import com.momo.assistant.automation.ActionExecutor
import com.momo.assistant.automation.ActionPlan
import com.momo.assistant.automation.AutomationAccessibilityService
import com.momo.assistant.contacts.ContactDirectory
import com.momo.assistant.data.AssistantSettings
import com.momo.assistant.state.AssistantState
import com.momo.assistant.state.AssistantStateMachine
import com.momo.assistant.state.MessageRole
import com.momo.assistant.state.MessageStatus
import com.momo.assistant.state.VoiceLanguage
import kotlinx.coroutines.CancellationException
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
    private var textToSpeech: TextToSpeech? = null
    private var ttsReady = false
    private var sfxPlayer: MomoSfxPlayer? = null
    private var activeRequestJob: Job? = null
    private var audioFocusRequest: AudioFocusRequest? = null

    private val recentConversation = mutableListOf<String>()
    private var pendingUserRequest: String? = null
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

        createNotificationChannel()
        startAssistantForeground()
        initTextToSpeech()

        OverlayUiState.contactsCount = ContactDirectory.cachedCount()
        OverlayUiState.isRunning = true
        OverlayUiState.panelExpanded = false
        setAssistantState(AssistantState.IDLE)

        attachOverlay()
        createSpeechRecognizer()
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
                applySettingsToUi()
                sfxPlayer?.enabled = settings.sfxEnabled
                applyTtsSettings()
                clampCurrentOverlayIntoBounds()
            }
        }
        // Overlay is created once in onCreate(); repeated start requests must not create a second one.
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun applySettingsToUi() {
        OverlayUiState.characterSize = settings.overlaySize
        OverlayUiState.characterStyle = settings.characterStyle
        OverlayUiState.ttsEnabled = settings.ttsEnabled
        OverlayUiState.reducedMotion = settings.reducedMotion
    }

    private fun setAssistantState(target: AssistantState) {
        val next = AssistantStateMachine.transition(OverlayUiState.assistantState, target)
        OverlayUiState.assistantState = next
        OverlayUiState.listening = next == AssistantState.LISTENING
        OverlayUiState.busy = next == AssistantState.THINKING
        OverlayUiState.speaking = next == AssistantState.SPEAKING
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
                        abandonAudioFocus()
                        if (OverlayUiState.assistantState == AssistantState.SPEAKING) {
                            setAssistantState(AssistantState.IDLE)
                        }
                        if (wakePhraseEnabled) scheduleWakePhraseRestart()
                    }
                }

                override fun onStop(utteranceId: String?, interrupted: Boolean) {
                    scope.launch {
                        abandonAudioFocus()
                        if (OverlayUiState.assistantState == AssistantState.SPEAKING) {
                            setAssistantState(AssistantState.IDLE)
                        }
                    }
                }

                override fun onDone(utteranceId: String?) {
                    scope.launch {
                        abandonAudioFocus()
                        if (OverlayUiState.assistantState == AssistantState.SPEAKING) {
                            setAssistantState(AssistantState.IDLE)
                        }
                        if (utteranceId == "momo_reply" && wakePhraseEnabled) {
                            delay(350L)
                            if (!wakePhraseEnabled) return@launch
                            if (awaitingWakeCommand) startCommandListening() else scheduleWakePhraseRestart()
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
                else "Tap Momo for voice. Tap Chat chip for messages."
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
        val approxW = (settings.overlaySize.sizeDp * resources.displayMetrics.density * 1.9f).toInt()
        val approxH = (settings.overlaySize.sizeDp * resources.displayMetrics.density * 1.3f).toInt()

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            // TOP|START so x/y are plain pixel offsets from the top-left corner and drag can be clamped.
            gravity = Gravity.TOP or Gravity.START
            x = origin.first + ((usableW - approxW).coerceAtLeast(0) * settings.overlayXRatio).toInt()
            y = origin.second + ((usableH - approxH).coerceAtLeast(0) * settings.overlayYRatio).toInt()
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
                    onStopSpeech = ::stopSpeaking,
                    onCancelRequest = ::cancelActiveRequest,
                    onToggleMute = ::toggleMute,
                    onToggleWakePhrase = ::toggleWakePhrase,
                    onAnalyzeScreen = ::analyzeCurrentScreen,
                    onClearContext = ::clearConversationContext,
                    onTogglePanel = ::togglePanel,
                    onConfirm = ::confirmPendingPlan,
                    onCancel = ::cancelPendingPlan,
                    onClose = { stopSelf() },
                    onDrag = ::moveOverlay,
                    onDragEnd = ::persistOverlayPosition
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
        val (usableW, usableH, origin) = usableBounds()
        val maxX = (origin.first + usableW - view.width).coerceAtLeast(origin.first)
        val maxY = (origin.second + usableH - view.height).coerceAtLeast(origin.second)
        params.x = (params.x + dx.toInt()).coerceIn(origin.first, maxX)
        params.y = (params.y + dy.toInt()).coerceIn(origin.second, maxY)
        runCatching { windowManager.updateViewLayout(view, params) }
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

    private fun stopSpeaking() {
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
                    lastPartialSpeech = ""
                    setAssistantState(AssistantState.LISTENING)
                    OverlayUiState.emotion = if (listeningForWakePhrase) "sleepy" else "wink"
                    OverlayUiState.message = if (listeningForWakePhrase) "Wake phrase mode on. Say ‘Hello Momo’." else "Bolo, ami shunchi…"
                }

                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() {
                    if (!listeningForWakePhrase && OverlayUiState.assistantState == AssistantState.LISTENING) {
                        OverlayUiState.message = "Processing voice…"
                    }
                }

                override fun onError(error: Int) {
                    if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) {
                        runCatching { speechRecognizer?.cancel() }
                    }
                    if (error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                        error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ||
                        error == SpeechRecognizer.ERROR_CLIENT
                    ) {
                        rebuildSpeechRecognizer()
                    }
                    if (wakePhraseEnabled) {
                        setAssistantState(AssistantState.IDLE)
                        if (awaitingWakeCommand) {
                            awaitingWakeCommand = false
                            OverlayUiState.message = "Command ta clear shona jayni. Wake phrase abar try korchi."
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
                                "Ei language pack phone-e nei. Settings-e English/System Default try koro."
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                                "Microphone permission allow koro."
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                                "Mic busy chilo. Abar tap koro."
                            else -> "Voice clear shona jayni (code $error). Abar bolo ba type koro."
                        }
                        sfxPlayer?.play(MomoSfxPlayer.Cue.VOICE_ERROR)
                    }
                }

                override fun onResults(results: android.os.Bundle?) {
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
        android.os.Handler(mainLooper).post {
            if (overlayView == null) return@post
            runCatching { speechRecognizer?.destroy() }
            speechRecognizer = null
            createSpeechRecognizer(forceDefault = true)
        }
    }

    private fun toggleListening() {
        stopSpeaking()
        if (OverlayUiState.listening && !listeningForWakePhrase) {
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
            speechRecognizer?.cancel()
            updateForegroundNotification()
        }
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            setAssistantState(AssistantState.ERROR)
            OverlayUiState.message = "Microphone permission app settings theke allow korte hobe."
            OverlayUiState.panelExpanded = true
            sfxPlayer?.play(MomoSfxPlayer.Cue.ERROR)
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
            speechRecognizer?.cancel()
            setAssistantState(AssistantState.IDLE)
            OverlayUiState.message = "Hello Momo wake phrase off. Mic ekhon continuously shunchhe na."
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
        OverlayUiState.message = "Experimental wake mode ON. Mic continuously phrase shunbe; notification/mic indicator visible thakbe."
        OverlayUiState.emotion = "sleepy"
        updateForegroundNotification()
        startWakePhraseListening()
    }

    private fun buildRecognizerIntent(
        partialResults: Boolean,
        maxResults: Int,
        silenceMs: Long = 1800L,
        preferOffline: Boolean = false
    ): Intent {
        val langTag = settings.voiceLanguage.takeIf { it != VoiceLanguage.SYSTEM_DEFAULT }?.tag
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            if (!langTag.isNullOrBlank()) {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
            }
            if (preferOffline) {
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            }
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, partialResults)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, maxResults)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, silenceMs)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, silenceMs)
        }
    }

    private fun startWakePhraseListening() {
        if (!wakePhraseEnabled || OverlayUiState.busy || OverlayUiState.pendingPlan != null) return
        val recognizer = speechRecognizer ?: run { createSpeechRecognizer(); speechRecognizer } ?: return
        listeningForWakePhrase = true
        setAssistantState(AssistantState.LISTENING)
        runCatching {
            recognizer.cancel()
            recognizer.startListening(buildRecognizerIntent(partialResults = false, maxResults = 2, silenceMs = 2500L, preferOffline = false))
        }
            .onFailure {
                listeningForWakePhrase = false
                setAssistantState(AssistantState.ERROR)
                OverlayUiState.message = "Wake phrase listener start hoyni: ${it.message}. Tap-to-talk use koro."
            }
    }

    private fun startCommandListening() {
        val recognizer = speechRecognizer ?: run { createSpeechRecognizer(); speechRecognizer } ?: return
        listeningForWakePhrase = false
        lastPartialSpeech = ""
        setAssistantState(AssistantState.LISTENING)
        OverlayUiState.emotion = "wink"
        OverlayUiState.message = "Ji, ami shunchi. Ebar tomar command bolo…"
        runCatching {
            recognizer.cancel()
            recognizer.startListening(buildRecognizerIntent(partialResults = true, maxResults = 3, silenceMs = 1800L, preferOffline = false))
        }
            .onFailure {
                setAssistantState(AssistantState.ERROR)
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

    /** Capture is triggered only by the user pressing the Screen button in the floating UI. */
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
        OverlayUiState.message = "Current screen analyze korchi…"
        val pendingId = OverlayUiState.addMessage(MessageRole.ASSISTANT, "Analyzing current screen…", MessageStatus.SENDING)
        activeRequestJob?.cancel()
        activeRequestJob = scope.launch {
            val currentView = overlayView
            try {
                currentView?.visibility = View.INVISIBLE
                delay(220L)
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
        if (text.isBlank() || OverlayUiState.busy) return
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
        val pendingReplyId = OverlayUiState.addMessage(MessageRole.ASSISTANT, "Thinking…", MessageStatus.SENDING)
        sfxPlayer?.play(MomoSfxPlayer.Cue.SENT)

        setAssistantState(AssistantState.THINKING)
        OverlayUiState.emotion = "deep_thinking"
        OverlayUiState.message = "Bujhe nichhi…"
        activeRequestJob?.cancel()
        activeRequestJob = scope.launch {
            try {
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
                    OverlayUiState.updateMessage(pendingReplyId, plan.reply, MessageStatus.COMPLETED)
                    sfxPlayer?.play(MomoSfxPlayer.Cue.RESPONSE)
                    speak(plan.reply)
                } else if (plan.needsHumanApproval(text)) {
                    OverlayUiState.pendingPlan = plan
                    OverlayUiState.panelExpanded = true
                    pendingUserRequest = text
                    val instagramNotice = if (Regex("insta(gram)?", RegexOption.IGNORE_CASE).containsMatchIn(text) &&
                        Regex("follow|like|comment|share|shear|reel|ফলো|লাইক|কমেন্ট|শেয়ার|শেয়ার", RegexOption.IGNORE_CASE).containsMatchIn(text)) {
                        " Instagram foreground-e thakle workflow checkpoint-er screenshot Gemini-te pathano hobe (save kora hobe na)."
                    } else ""
                    val fullMsg = plan.reply + "\n\nEta sensitive action. Prottek step check kore Confirm tap koro." + instagramNotice
                    OverlayUiState.message = fullMsg
                    OverlayUiState.updateMessage(pendingReplyId, fullMsg, MessageStatus.COMPLETED)
                    speak("Action ready. Review kore Confirm tap koro.")
                } else {
                    OverlayUiState.updateMessage(pendingReplyId, plan.reply, MessageStatus.COMPLETED)
                    executePlan(plan, humanApproved = false, originalRequest = text)
                }
            } catch (_: CancellationException) {
                OverlayUiState.updateMessage(pendingReplyId, "Cancelled.", MessageStatus.CANCELLED)
                setAssistantState(AssistantState.IDLE)
            } catch (error: Exception) {
                val msg = error.message ?: "Something went wrong. API key/network check koro."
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
        OverlayUiState.clearMessages()
        OverlayUiState.message = "Recent conversation context cleared."
        OverlayUiState.emotion = "happy"
        setAssistantState(AssistantState.IDLE)
        sfxPlayer?.play(MomoSfxPlayer.Cue.CLICK)
    }

    private fun confirmPendingPlan() {
        val plan = OverlayUiState.pendingPlan ?: return
        val age = System.currentTimeMillis() - plan.createdAtMillis
        if (age > 90_000L) {
            OverlayUiState.pendingPlan = null
            pendingUserRequest = null
            OverlayUiState.message = "Plan-er 90 second expiry hoye geche. Request ta notun kore dao."
            OverlayUiState.emotion = "thinking"
            return
        }
        val currentScreenText = AutomationAccessibilityService.instance?.readVisibleText().orEmpty()
        if (plan.screenFingerprint != 0 && currentScreenText.hashCode() != plan.screenFingerprint) {
            OverlayUiState.pendingPlan = null
            pendingUserRequest = null
            OverlayUiState.message = "Review-er por screen change hoyeche. Safety-r jonno plan cancel korlam."
            OverlayUiState.emotion = "angry"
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
        OverlayUiState.message = "Thik ache, action cancel kore dilam."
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
        setOverlayFocusable(false)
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
        OverlayUiState.addMessage(MessageRole.ASSISTANT, result)
        OverlayUiState.emotion = when {
            result.startsWith("All planned steps completed") -> "cheering"
            result.contains("verified step(s)", true) -> "thinking"
            result.contains("safe stop", true) -> "angry"
            else -> "thinking"
        }
        if (result.startsWith("All planned steps completed")) {
            sfxPlayer?.play(MomoSfxPlayer.Cue.SUCCESS)
        }
        pendingUserRequest = null
        rememberTurn("Momo action result: ${result.take(500)}")
        speak((plan.reply + ". " + result).take(500))
    }

    private suspend fun captureScreenForAutomation(): ByteArray? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val accessibility = AutomationAccessibilityService.instance ?: return null
        val currentView = overlayView
        return try {
            currentView?.visibility = View.INVISIBLE
            delay(180L)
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
        if (!settings.ttsEnabled) {
            if (OverlayUiState.assistantState == AssistantState.THINKING) setAssistantState(AssistantState.IDLE)
            if (wakePhraseEnabled) scheduleWakePhraseRestart()
            return
        }
        val tts = textToSpeech
        if (tts == null || !ttsReady) {
            if (OverlayUiState.assistantState == AssistantState.THINKING) setAssistantState(AssistantState.IDLE)
            if (wakePhraseEnabled) scheduleWakePhraseRestart()
            return
        }
        requestAudioFocus()
        setAssistantState(AssistantState.SPEAKING)
        tts.speak(text.take(500), TextToSpeech.QUEUE_FLUSH, null, "momo_reply")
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
        // 1) stop producers of callbacks
        wakePhraseEnabled = false
        listeningForWakePhrase = false
        awaitingWakeCommand = false
        activeRequestJob?.cancel()
        activeRequestJob = null
        scope.cancel()
        runCatching { speechRecognizer?.cancel() }
        runCatching { speechRecognizer?.destroy() }
        speechRecognizer = null
        runCatching { textToSpeech?.stop() }
        runCatching { textToSpeech?.shutdown() }
        textToSpeech = null
        abandonAudioFocus()
        sfxPlayer?.release()
        sfxPlayer = null
        // 2) remove the window, THEN end the lifecycle (Compose disposes on detach)
        overlayView?.let { runCatching { windowManager.removeViewImmediate(it) } }
        overlayView = null
        layoutParams = null
        overlayOwner?.destroy()
        overlayOwner = null
        // 3) reset shared UI state so a restart begins clean
        OverlayUiState.listening = false
        OverlayUiState.busy = false
        OverlayUiState.speaking = false
        OverlayUiState.isRunning = false
        OverlayUiState.panelExpanded = false
        OverlayUiState.pendingPlan = null
        OverlayUiState.wakePhraseEnabled = false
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
