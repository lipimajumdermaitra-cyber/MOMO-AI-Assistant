package com.momo.assistant

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.momo.assistant.data.SecurePrefs
import com.momo.assistant.contacts.ContactDirectory
import com.momo.assistant.overlay.AssistantOverlayService
import com.momo.assistant.overlay.OverlayUiState
import com.momo.assistant.automation.AutomationAccessibilityService
import com.momo.assistant.ui.MainScreen

class MainActivity : ComponentActivity() {
    private var permissionRevision by mutableIntStateOf(0)
    private var syncedContactCount by mutableIntStateOf(0)
    private var contactsPermissionGranted by mutableStateOf(false)

    private val contactsPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        contactsPermissionGranted = granted
        if (granted) syncContactsNow() else Toast.makeText(this, "Contacts permission deny kora hoyeche. Momo contacts dekhte parbe na.", Toast.LENGTH_LONG).show()
    }

    private val microphonePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startAssistantService()
        else Toast.makeText(this, "Voice assistant chalate microphone permission dorkar.", Toast.LENGTH_LONG).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                MainScreen(
                    initialApiKey = SecurePrefs.getApiKey(this).orEmpty(),
                    overlayGranted = Settings.canDrawOverlays(this),
                    accessibilityEnabled = AutomationAccessibilityService.isEnabled(this),
                    permissionRevision = permissionRevision,
                    contactsPermissionGranted = contactsPermissionGranted,
                    syncedContactCount = syncedContactCount,
                    onSaveKey = { key -> runCatching { SecurePrefs.saveApiKey(this, key) }.onFailure {
                        Toast.makeText(this, "Key save hoyni: ${it.message}", Toast.LENGTH_LONG).show()
                    } },
                    onClearKey = { SecurePrefs.clearApiKey(this) },
                    onStartAssistant = ::startAssistant,
                    onOpenOverlaySettings = ::openOverlaySettings,
                    onOpenAccessibilitySettings = ::openAccessibilitySettings,
                    onSyncContacts = ::requestContactSync
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        contactsPermissionGranted = ContactDirectory.hasPermission(this)
        if (!contactsPermissionGranted) ContactDirectory.clearMemory()
        syncedContactCount = ContactDirectory.cachedCount()
        OverlayUiState.contactsCount = syncedContactCount
        permissionRevision++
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
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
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
}
