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
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.momo.assistant.auth.MomoAuthManager
import com.momo.assistant.automation.AutomationAccessibilityService
import com.momo.assistant.automation.DeviceControl
import com.momo.assistant.catalog.MomoCatalog
import com.momo.assistant.contacts.ContactDirectory
import com.momo.assistant.data.AssistantSettings
import com.momo.assistant.data.SafetyMode
import com.momo.assistant.data.SecurePrefs
import com.momo.assistant.notifications.MomoNotificationListenerService
import com.momo.assistant.overlay.AssistantOverlayService
import com.momo.assistant.overlay.OverlayUiState
import com.momo.assistant.state.CharacterStyle
import com.momo.assistant.state.OverlaySize
import com.momo.assistant.state.VoiceLanguage
import com.momo.assistant.ui.GoogleSignInGateScreen
import com.momo.assistant.ui.MainScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val MomoLightColors = lightColorScheme(
    primary = Color(0xFFD92332),
    onPrimary = Color.White,
    secondary = Color(0xFFB91C28),
    onSecondary = Color.White,
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF18181B),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF18181B),
    surfaceVariant = Color(0xFFFFF5F6),
    onSurfaceVariant = Color(0xFF52525B),
    outline = Color(0xFFE5C4C8)
)

private val MomoDarkNeonColors = darkColorScheme(
    primary = Color(0xFFA855F7),
    onPrimary = Color.White,
    secondary = Color(0xFF22D3EE),
    onSecondary = Color(0xFF06121A),
    background = Color(0xFF090B14),
    onBackground = Color(0xFFF3F4F6),
    surface = Color(0xFF121629),
    onSurface = Color(0xFFF3F4F6),
    surfaceVariant = Color(0xFF1B1F38),
    onSurfaceVariant = Color(0xFFA5B4FC),
    outline = Color(0xFF312E81)
)

class MainActivity : ComponentActivity() {
    private var permissionRevision by mutableIntStateOf(0)
    private var syncedContactCount by mutableIntStateOf(0)
    private var capabilities by mutableStateOf(
        DeviceControl.CapabilityStatus(
            overlayGranted = false,
            accessibilityEnabled = false,
            microphoneGranted = false,
            contactsGranted = false,
            phoneGranted = false,
            storageGranted = false,
            notificationsGranted = false
        )
    )
    private var automationCount by mutableIntStateOf(0)
    private var settingsSnapshot by mutableStateOf(AssistantSettings.Snapshot())
    private var userSession by mutableStateOf<MomoAuthManager.GoogleUserSession?>(null)

    private val contactsPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        refreshCapabilities()
        if (granted) syncContactsNow()
        else Toast.makeText(this, "Contacts permission deny kora hoyeche.", Toast.LENGTH_LONG).show()
    }

    private val allRuntimePermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        refreshCapabilities()
        if (results[Manifest.permission.READ_CONTACTS] == true || ContactDirectory.hasPermission(this)) {
            syncContactsNow()
        }
        val grantedCount = results.values.count { it }
        Toast.makeText(this, "$grantedCount runtime permission(s) updated.", Toast.LENGTH_SHORT).show()
    }

    private val microphonePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        refreshCapabilities()
        if (granted) requestNotificationsThenStart()
        else Toast.makeText(this, "Voice assistant chalate microphone permission dorkar.", Toast.LENGTH_LONG).show()
    }

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
        refreshCapabilities()
        startAssistantService()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settingsSnapshot = AssistantSettings.load(this)
        userSession = MomoAuthManager.currentSession(this)
        refreshCapabilities()
        setContent {
            val activeScheme = if (settingsSnapshot.darkNeonTheme) MomoDarkNeonColors else MomoLightColors
            MaterialTheme(colorScheme = activeScheme) {
                val activeSession = userSession
                if (activeSession == null) {
                    GoogleSignInGateScreen(
                        firebaseConfigured = MomoAuthManager.isFirebaseConfigured(this),
                        webClientConfigured = MomoAuthManager.hasWebClientId(this),
                        onCredentialSignIn = {
                            lifecycleScope.launch {
                                MomoAuthManager.signInWithGoogle(this@MainActivity).onSuccess { session ->
                                    userSession = session
                                    Toast.makeText(this@MainActivity, "Signed in as ${session.email}", Toast.LENGTH_SHORT).show()
                                }.onFailure { err ->
                                    Toast.makeText(this@MainActivity, err.message ?: "Google Sign-In failed.", Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        onEmailSignIn = { email, name ->
                            MomoAuthManager.signInWithAccountEmail(this, email, name).onSuccess { session ->
                                userSession = session
                                Toast.makeText(this, "Signed in as ${session.email}", Toast.LENGTH_SHORT).show()
                            }.onFailure { err ->
                                Toast.makeText(this, err.message ?: "Invalid email.", Toast.LENGTH_LONG).show()
                            }
                        }
                    )
                } else {
                    MainScreen(
                        initialApiKeys = SecurePrefs.ApiSlot.entries.associateWith {
                            if (SecurePrefs.isSlotLocked(this, it)) "••••••••••••" else SecurePrefs.getApiKey(this, it).orEmpty()
                        },
                        lockedSlots = SecurePrefs.ApiSlot.entries.associateWith { SecurePrefs.isSlotLocked(this, it) },
                        capabilities = capabilities,
                        automationCount = automationCount,
                        permissionRevision = permissionRevision,
                        syncedContactCount = syncedContactCount,
                        settings = settingsSnapshot,
                        assistantRunning = OverlayUiState.isRunning,
                        userSession = activeSession,
                        onSignOut = {
                            MomoAuthManager.signOut(this)
                            userSession = null
                        },
                        onSyncCatalogToCloud = { _, _ ->
                            val session = userSession ?: return@MainScreen
                            lifecycleScope.launch {
                                MomoAuthManager.syncProfileToFirestore(
                                    this@MainActivity,
                                    session,
                                    MomoCatalog.installedSkillIds(this@MainActivity).toList(),
                                    MomoCatalog.installedPluginIds(this@MainActivity).toList()
                                )
                            }
                        },
                        onSaveKey = { slot, key ->
                            if (SecurePrefs.isSlotLocked(this, slot)) {
                                Toast.makeText(this, "This slot is locked. Unlock it first to change.", Toast.LENGTH_SHORT).show()
                            } else {
                                runCatching { SecurePrefs.saveApiKey(this, key, slot) }.onFailure {
                                    Toast.makeText(this, "Key save hoyni: ${it.message}", Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        onClearKey = { slot ->
                            if (!SecurePrefs.isSlotLocked(this, slot)) {
                                SecurePrefs.clearApiKey(this, slot)
                            }
                        },
                        onToggleSlotLock = { slot, locked ->
                            SecurePrefs.setSlotLocked(this, slot, locked)
                            permissionRevision++
                        },
                        onStartAssistant = ::startAssistant,
                        onStopAssistant = ::stopAssistant,
                        onGrantAllRuntimePermissions = ::requestAllRuntimePermissions,
                        onOpenOverlaySettings = ::openOverlaySettings,
                        onOpenAccessibilitySettings = ::openAccessibilitySettings,
                        onOpenAllFilesSettings = ::openAllFilesSettings,
                        onOpenNotificationAccess = { MomoNotificationListenerService.openSettings(this) },
                        onSyncContacts = ::requestContactSync,
                        onSelectOverlaySize = ::updateOverlaySize,
                        onSelectCharacterStyle = ::updateCharacterStyle,
                        onSelectVoiceLanguage = ::updateVoiceLanguage,
                        onToggleTts = ::updateTtsEnabled,
                        onChangeTtsRate = ::updateTtsRate,
                        onToggleSfx = ::updateSfxEnabled,
                        onToggleReducedMotion = ::updateReducedMotion,
                        onToggleAllTimeScreenAnalysis = ::updateAllTimeScreenAnalysis,
                        onToggleElevenLabs = ::updateElevenLabsEnabled,
                        onSelectGeminiModel = ::updateGeminiModel,
                        onSelectSafetyMode = ::updateSafetyMode,
                        onToggleDarkNeonTheme = ::updateDarkNeonTheme
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        settingsSnapshot = AssistantSettings.load(this)
        refreshCapabilities()
        if (capabilities.contactsGranted && ContactDirectory.cachedCount() == 0) {
            syncContactsSilently()
        } else if (!capabilities.contactsGranted) {
            ContactDirectory.clearMemory()
        }
        syncedContactCount = ContactDirectory.cachedCount()
        OverlayUiState.contactsCount = syncedContactCount
        permissionRevision++
    }

    private fun refreshCapabilities() {
        capabilities = DeviceControl.getCapabilities(this)
        automationCount = DeviceControl.estimatedAutomationCount(this)
    }

    private fun requestAllRuntimePermissions() {
        allRuntimePermissions.launch(DeviceControl.runtimePermissionsToRequest())
    }

    private fun openAllFilesSettings() {
        if (!DeviceControl.openAllFilesSettings(this)) {
            Toast.makeText(this, "Could not open All Files permission screen.", Toast.LENGTH_SHORT).show()
        }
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

    private fun updateAllTimeScreenAnalysis(enabled: Boolean) {
        AssistantSettings.saveAllTimeScreenAnalysis(this, enabled)
        settingsSnapshot = settingsSnapshot.copy(allTimeScreenAnalysis = enabled)
        OverlayUiState.allTimeScreenAnalysis = enabled
        notifyRunningServiceReload()
    }

    private fun updateElevenLabsEnabled(enabled: Boolean) {
        AssistantSettings.saveElevenLabsEnabled(this, enabled)
        settingsSnapshot = settingsSnapshot.copy(elevenLabsEnabled = enabled)
        notifyRunningServiceReload()
    }

    private fun updateGeminiModel(model: String) {
        AssistantSettings.saveGeminiModel(this, model)
        settingsSnapshot = settingsSnapshot.copy(geminiModel = model)
        notifyRunningServiceReload()
    }

    private fun updateSafetyMode(mode: SafetyMode) {
        AssistantSettings.saveSafetyMode(this, mode)
        settingsSnapshot = settingsSnapshot.copy(safetyMode = mode)
        notifyRunningServiceReload()
    }

    private fun updateDarkNeonTheme(enabled: Boolean) {
        AssistantSettings.saveDarkNeonTheme(this, enabled)
        settingsSnapshot = settingsSnapshot.copy(darkNeonTheme = enabled)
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

    private fun syncContactsSilently() {
        lifecycleScope.launch {
            runCatching { withContext(Dispatchers.IO) { ContactDirectory.sync(applicationContext) } }
                .onSuccess { count ->
                    syncedContactCount = count
                    OverlayUiState.contactsCount = count
                }
        }
    }

    private fun syncContactsNow() {
        lifecycleScope.launch {
            runCatching { withContext(Dispatchers.IO) { ContactDirectory.sync(applicationContext) } }
                .onSuccess { count ->
                    syncedContactCount = count
                    OverlayUiState.contactsCount = count
                    Toast.makeText(this@MainActivity, "$count contacts (phone & email) synced locally.", Toast.LENGTH_LONG).show()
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
