package com.momo.assistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.momo.assistant.automation.AutomationAccessibilityService
import com.momo.assistant.contacts.ContactDirectory
import com.momo.assistant.data.AssistantSettings
import com.momo.assistant.data.SecurePrefs
import com.momo.assistant.overlay.AssistantOverlayService
import com.momo.assistant.overlay.OverlayUiState
import com.momo.assistant.state.CharacterStyle
import com.momo.assistant.state.OverlaySize
import com.momo.assistant.state.VoiceLanguage
import com.momo.assistant.ui.MainScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private var permissionRevision by mutableIntStateOf(0)
    private var syncedContactCount by mutableIntStateOf(0)
    private var contactsPermissionGranted by mutableStateOf(false)
    private var settingsSnapshot by mutableStateOf(AssistantSettings.Snapshot())

    private val contactsPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        contactsPermissionGranted = granted
        if (granted) syncContactsNow() else Toast.makeText(this, "Contacts permission deny kora hoyeche. Momo contacts dekhte parbe na.", Toast.LENGTH_LONG).show()
    }

    private val microphonePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) requestNotificationsThenStart()
        else Toast.makeText(this, "Voice assistant chalate microphone permission dorkar.", Toast.LENGTH_LONG).show()
    }

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
        // Proceed even if denied; Android handles the foreground service notification policy gracefully.
        startAssistantService()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settingsSnapshot = AssistantSettings.load(this)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                MainScreen(
                    initialApiKey = SecurePrefs.getApiKey(this).orEmpty(),
                    overlayGranted = Settings.canDrawOverlays(this),
                    accessibilityEnabled = AutomationAccessibilityService.isEnabled(this),
                    permissionRevision = permissionRevision,
                    contactsPermissionGranted = contactsPermissionGranted,
                    syncedContactCount = syncedContactCount,
                    settings = settingsSnapshot,
                    assistantRunning = OverlayUiState.isRunning,
                    onSaveKey = { key ->
                        runCatching { SecurePrefs.saveApiKey(this, key) }.onFailure {
                            Toast.makeText(this, "Key save hoyni: ${it.message}", Toast.LENGTH_LONG).show()
                        }
                    },
                    onClearKey = { SecurePrefs.clearApiKey(this) },
                    onStartAssistant = ::startAssistant,
                    onStopAssistant = ::stopAssistant,
                    onOpenOverlaySettings = ::openOverlaySettings,
                    onOpenAccessibilitySettings = ::openAccessibilitySettings,
                    onSyncContacts = ::requestContactSync,
                    onSelectOverlaySize = ::updateOverlaySize,
                    onSelectCharacterStyle = ::updateCharacterStyle,
                    onSelectVoiceLanguage = ::updateVoiceLanguage,
                    onToggleTts = ::updateTtsEnabled,
                    onChangeTtsRate = ::updateTtsRate,
                    onToggleSfx = ::updateSfxEnabled,
                    onToggleReducedMotion = ::updateReducedMotion
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        settingsSnapshot = AssistantSettings.load(this)
        contactsPermissionGranted = ContactDirectory.hasPermission(this)
        if (!contactsPermissionGranted) ContactDirectory.clearMemory()
        syncedContactCount = ContactDirectory.cachedCount()
        OverlayUiState.contactsCount = syncedContactCount
        permissionRevision++
    }

    private fun updateOverlaySize(size: OverlaySize) {
        AssistantSettings.saveOverlaySize(this, size)
        settingsSnapshot = settingsSnapshot.copy(overlaySize = size)
        OverlayUiState.characterSize = size
        notifyRunningServiceReload()
    }

    private fun updateCharacterStyle(style: CharacterStyle) {
        AssistantSettings.saveCharacterStyle(this, style)
        settingsSnapshot = settingsSnapshot.copy(characterStyle = style)
        OverlayUiState.characterStyle = style
        notifyRunningServiceReload()
    }

    private fun updateVoiceLanguage(language: VoiceLanguage) {
        AssistantSettings.saveVoiceLanguage(this, language)
        settingsSnapshot = settingsSnapshot.copy(voiceLanguage = language)
        notifyRunningServiceReload()
    }

    private fun updateTtsEnabled(enabled: Boolean) {
        AssistantSettings.saveTtsEnabled(this, enabled)
        settingsSnapshot = settingsSnapshot.copy(ttsEnabled = enabled)
        OverlayUiState.ttsEnabled = enabled
        notifyRunningServiceReload()
    }

    private fun updateTtsRate(rate: Float) {
        val clamped = AssistantSettings.clampSpeechRate(rate)
        AssistantSettings.saveTtsRate(this, clamped)
        settingsSnapshot = settingsSnapshot.copy(ttsRate = clamped)
        notifyRunningServiceReload()
    }

    private fun updateSfxEnabled(enabled: Boolean) {
        AssistantSettings.saveSfxEnabled(this, enabled)
        settingsSnapshot = settingsSnapshot.copy(sfxEnabled = enabled)
        notifyRunningServiceReload()
    }

    private fun updateReducedMotion(enabled: Boolean) {
        AssistantSettings.saveReducedMotion(this, enabled)
        settingsSnapshot = settingsSnapshot.copy(reducedMotion = enabled)
        OverlayUiState.reducedMotion = enabled
        notifyRunningServiceReload()
    }

    private fun notifyRunningServiceReload() {
        if (!OverlayUiState.isRunning) return
        runCatching {
            startService(Intent(this, AssistantOverlayService::class.java).apply {
                action = AssistantOverlayService.ACTION_RELOAD_SETTINGS
            })
        }
    }

    private fun requestContactSync() {
        if (!ContactDirectory.hasPermission(this)) {
            contactsPermission.launch(Manifest.permission.READ_CONTACTS)
            return
        }
        syncContactsNow()
    }

    private fun syncContactsNow() {
        lifecycleScope.launch {
            runCatching { withContext(Dispatchers.IO) { ContactDirectory.sync(applicationContext) } }
                .onSuccess { count ->
                    syncedContactCount = count
                    OverlayUiState.contactsCount = count
                    Toast.makeText(this@MainActivity, "$count contacts locally synced on this phone.", Toast.LENGTH_LONG).show()
                }
                .onFailure { error ->
                    Toast.makeText(this@MainActivity, "Contacts sync failed: ${error.message}", Toast.LENGTH_LONG).show()
                }
        }
    }

    private fun openOverlaySettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
    }

    private fun openAccessibilitySettings() {
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    private fun startAssistant() {
        if (SecurePrefs.getApiKey(this).isNullOrBlank()) {
            Toast.makeText(this, "Age Gemini API key save koro.", Toast.LENGTH_LONG).show()
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            openOverlaySettings()
            Toast.makeText(this, "Momo-r jonno Display over other apps allow koro, tarpor abar Start tap koro.", Toast.LENGTH_LONG).show()
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        requestNotificationsThenStart()
    }

    private fun requestNotificationsThenStart() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        startAssistantService()
    }

    private fun startAssistantService() {
        runCatching {
            ContextCompat.startForegroundService(this, Intent(this, AssistantOverlayService::class.java))
        }.onFailure {
            Toast.makeText(this, "Momo start hoyni: ${it.message}", Toast.LENGTH_LONG).show()
        }
        if (!AutomationAccessibilityService.isEnabled(this)) {
            Toast.makeText(this, "App control/screen reading-er jonno Accessibility service-o enable koro.", Toast.LENGTH_LONG).show()
        }
    }

    private fun stopAssistant() {
        runCatching {
            stopService(Intent(this, AssistantOverlayService::class.java))
        }
    }
}
