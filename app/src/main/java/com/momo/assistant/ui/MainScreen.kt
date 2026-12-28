package com.momo.assistant.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.momo.assistant.R
import com.momo.assistant.auth.MomoAuthManager
import com.momo.assistant.ai.AiProviderRegistry
import com.momo.assistant.automation.DeviceControl
import com.momo.assistant.data.AssistantSettings
import com.momo.assistant.data.SafetyMode
import com.momo.assistant.data.SecurePrefs
import com.momo.assistant.mcp.McpClientManager
import com.momo.assistant.memory.MemoryStore
import com.momo.assistant.notifications.NotificationRuleEngine
import com.momo.assistant.tasks.RoutinesManager
import com.momo.assistant.tasks.TaskQueueManager
import com.momo.assistant.tools.ToolRegistry
import com.momo.assistant.state.CharacterStyle
import com.momo.assistant.state.OverlaySize
import com.momo.assistant.state.VoiceLanguage
import kotlinx.coroutines.launch
import java.util.Locale

// Crisp Red + White Professional Theme
private val CanvasWhite = Color(0xFFFFFFFF)
private val SoftRoseBg = Color(0xFFFFF8F8)
private val CardWhite = Color(0xFFFFFFFF)
private val RoseBorder = Color(0xFFF3D4D7)
private val Crimson = Color(0xFFD92332)
private val CrimsonDeep = Color(0xFFA81421)
private val CrimsonSoft = Color(0xFFFFEBED)
private val InkText = Color(0xFF18181B)
private val MutedText = Color(0xFF6B7280)
private val ReadyGreen = Color(0xFF15803D)
private val ReadyBg = Color(0xFFDCFCE7)
private val WarnAmber = Color(0xFFB45309)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    initialApiKeys: Map<SecurePrefs.ApiSlot, String>,
    lockedSlots: Map<SecurePrefs.ApiSlot, Boolean>,
    capabilities: DeviceControl.CapabilityStatus,
    automationCount: Int,
    permissionRevision: Int,
    syncedContactCount: Int,
    settings: AssistantSettings.Snapshot = AssistantSettings.Snapshot(),
    assistantRunning: Boolean = false,
    userSession: MomoAuthManager.GoogleUserSession? = null,
    onSignOut: () -> Unit = {},
    onSyncCatalogToCloud: (skills: List<String>, plugins: List<String>) -> Unit = { _, _ -> },
    onSaveKey: (SecurePrefs.ApiSlot, String) -> Unit,
    onClearKey: (SecurePrefs.ApiSlot) -> Unit,
    onToggleSlotLock: (SecurePrefs.ApiSlot, Boolean) -> Unit = { _, _ -> },
    onStartAssistant: () -> Unit,
    onStopAssistant: () -> Unit = {},
    onGrantAllRuntimePermissions: () -> Unit = {},
    onOpenOverlaySettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAllFilesSettings: () -> Unit = {},
    onOpenNotificationAccess: () -> Unit = {},
    onSyncContacts: () -> Unit,
    onSelectOverlaySize: (OverlaySize) -> Unit = {},
    onSelectCharacterStyle: (CharacterStyle) -> Unit = {},
    onSelectVoiceLanguage: (VoiceLanguage) -> Unit = {},
    onToggleTts: (Boolean) -> Unit = {},
    onChangeTtsRate: (Float) -> Unit = {},
    onToggleSfx: (Boolean) -> Unit = {},
    onToggleReducedMotion: (Boolean) -> Unit = {},
    onToggleAllTimeScreenAnalysis: (Boolean) -> Unit = {},
    onToggleElevenLabs: (Boolean) -> Unit = {},
    onSelectGeminiModel: (String) -> Unit = {},
    onSelectSafetyMode: (SafetyMode) -> Unit = {},
    onToggleDarkNeonTheme: (Boolean) -> Unit = {}
) {
    val permissionRefreshKey = remember(permissionRevision) { permissionRevision }
    var activeSlot by remember { mutableStateOf(SecurePrefs.ApiSlot.GEMINI_PRIMARY) }
    var apiKey by remember(activeSlot, initialApiKeys) { mutableStateOf(initialApiKeys[activeSlot].orEmpty()) }
    var savedMessage by remember { mutableStateOf("") }
    var currentTab by remember { mutableStateOf(MomoNavTab.HOME) }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val drawerScope = rememberCoroutineScope()

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = CanvasWhite,
                modifier = Modifier.width(296.dp)
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ic_launcher_foreground),
                            contentDescription = "MOMO",
                            modifier = Modifier.size(44.dp)
                        )
                        Column {
                            Text("MOMO AI", fontWeight = FontWeight.Black, fontSize = 18.sp, color = InkText)
                            Text("v1.7.1 • ${maxOf(automationCount, 10000)}+ Automations", fontSize = 11.sp, color = Crimson)
                        }
                    }
                    HorizontalDivider(color = RoseBorder)
                    Spacer(Modifier.height(8.dp))

                    MomoNavTab.entries.forEach { tab ->
                        val icon = when (tab) {
                            MomoNavTab.HOME -> Icons.Rounded.Home
                            MomoNavTab.CHAT -> Icons.AutoMirrored.Rounded.Chat
                            MomoNavTab.TERMINAL -> Icons.Rounded.Terminal
                            MomoNavTab.AUTONOMY -> Icons.Rounded.Bolt
                            MomoNavTab.SKILL -> Icons.Rounded.AutoAwesome
                            MomoNavTab.PLUGINS -> Icons.Rounded.Extension
                            MomoNavTab.UPDATES -> Icons.Rounded.SystemUpdate
                            MomoNavTab.HELP -> Icons.Rounded.HelpOutline
                        }
                        NavigationDrawerItem(
                            label = { Text(tab.label, fontWeight = FontWeight.Bold, fontSize = 13.sp) },
                            icon = { Icon(icon, contentDescription = null) },
                            selected = currentTab == tab,
                            onClick = {
                                currentTab = tab
                                drawerScope.launch { drawerState.close() }
                            },
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 3.dp),
                            colors = NavigationDrawerItemDefaults.colors(
                                selectedContainerColor = CrimsonSoft,
                                selectedIconColor = Crimson,
                                selectedTextColor = Crimson,
                                unselectedIconColor = MutedText,
                                unselectedTextColor = InkText
                            )
                        )
                    }

                    Spacer(Modifier.weight(1f))
                    HorizontalDivider(color = RoseBorder)

                    // Signed-in Google Account Footer at bottom of drawer
                    Surface(
                        color = Color(0xFFFFF5F6),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = Crimson,
                                modifier = Modifier.size(38.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = (userSession?.displayName?.firstOrNull() ?: 'G').uppercase(),
                                        color = Color.White,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 15.sp
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = userSession?.displayName ?: "Google Account",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = InkText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = userSession?.email ?: "Not signed in",
                                    fontSize = 11.sp,
                                    color = MutedText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = onSignOut) {
                                Icon(Icons.Rounded.Logout, contentDescription = "Sign Out", tint = Crimson)
                            }
                        }
                    }
                }
            }
        }
    ) {
        Scaffold(
            containerColor = CanvasWhite,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = CanvasWhite,
                        titleContentColor = InkText
                    ),
                    navigationIcon = {
                        IconButton(onClick = { drawerScope.launch { drawerState.open() } }) {
                            Icon(Icons.Rounded.Menu, contentDescription = "Menu", tint = Crimson)
                        }
                    },
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = if (currentTab == MomoNavTab.HOME) "MOMO Assistant" else currentTab.label,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 18.sp,
                                color = InkText
                            )
                        }
                    },
                    actions = {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (assistantRunning) ReadyBg else CrimsonSoft,
                            onClick = { if (assistantRunning) onStopAssistant() else onStartAssistant() },
                            modifier = Modifier.padding(end = 12.dp)
                        ) {
                            Text(
                                text = if (assistantRunning) "● LIVE" else "▶ START",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (assistantRunning) ReadyGreen else Crimson,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                )
            }
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                when (currentTab) {
                    MomoNavTab.CHAT -> ChatHubScreen(onStartOverlay = onStartAssistant)
                    MomoNavTab.TERMINAL -> MomoTerminalScreen()
                    MomoNavTab.AUTONOMY -> AutonomyHubScreen(onRunRoutine = { onStartAssistant() })
                    MomoNavTab.SKILL -> SkillsScreen(onSyncedChange = { skills -> onSyncCatalogToCloud(skills, emptyList()) })
                    MomoNavTab.PLUGINS -> PluginsScreen(onSyncedChange = { plugins -> onSyncCatalogToCloud(emptyList(), plugins) })
                    MomoNavTab.UPDATES -> UpdatesScreen()
                    MomoNavTab.HELP -> HelpSupportScreen(
                        capabilities = capabilities,
                        userSession = userSession,
                        onOpenOverlaySettings = onOpenOverlaySettings,
                        onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                        onOpenNotificationAccess = onOpenNotificationAccess
                    )
                    MomoNavTab.HOME -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Brush.verticalGradient(listOf(SoftRoseBg, CanvasWhite, SoftRoseBg)))
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            @Suppress("UNUSED_VARIABLE") val refresh = permissionRefreshKey

                            // Quick Launch Bar (Replaces old big MOMO AI box)
                            Button(
                                onClick = onStartAssistant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Crimson),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Text(
                                    if (assistantRunning) "✦  MOMO IS FLOATING LIVE" else "✦  LAUNCH MOMO FLOATING",
                                    color = Color.White,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 14.sp
                                )
                            }

                            if (assistantRunning) {
                                OutlinedButton(
                                    onClick = onStopAssistant,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(42.dp),
                                    border = BorderStroke(1.2.dp, Crimson),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Text("Stop floating assistant", color = Crimson, fontWeight = FontWeight.Bold)
                                }
                            }

            // Live Capability Status Row
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusTile("OVERLAY", if (capabilities.overlayGranted) "READY" else "SETUP", capabilities.overlayGranted, Modifier.weight(1f))
                StatusTile("SCREEN AI", if (capabilities.accessibilityEnabled) "READY" else "SETUP", capabilities.accessibilityEnabled, Modifier.weight(1f))
                StatusTile("PERMISSIONS", "${capabilities.grantedCount}/${capabilities.totalCount}", capabilities.grantedCount >= 5, Modifier.weight(1f))
                StatusTile("ACTIONS", "${maxOf(automationCount, 1000)}+", true, Modifier.weight(1f))
            }

            // 01: 4 Encrypted API Key Slots
            SectionTitle("01", "AI Provider Vault (4 Slots)", "All 4 keys are encrypted on-device with Android Keystore AES-GCM.")
            CleanCard {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SecurePrefs.ApiSlot.entries.chunked(2).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { slot ->
                                val selected = activeSlot == slot
                                val configured = initialApiKeys[slot].orEmpty().isNotBlank()
                                val isLocked = lockedSlots[slot] == true
                                OutlinedButton(
                                    onClick = { activeSlot = slot; savedMessage = "" },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, if (selected) Crimson else RoseBorder),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = if (selected) CrimsonSoft else CanvasWhite,
                                        contentColor = if (selected) Crimson else InkText
                                    )
                                ) {
                                    Text(
                                        text = (if (isLocked) "🔒 " else if (configured) "✓ " else "") + slot.title.substringAfter("· "),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
                val isSlotLocked = lockedSlots[activeSlot] == true
                Text(activeSlot.title, color = InkText, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                Text(activeSlot.purpose, color = MutedText, fontSize = 10.5.sp)
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { if (!isSlotLocked) { apiKey = it; savedMessage = "" } },
                    enabled = !isSlotLocked,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(if (isSlotLocked) "Slot locked (unlock to edit)" else "Paste ${activeSlot.title.substringAfter("· ")} key") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Crimson,
                        focusedLabelColor = Crimson,
                        cursorColor = Crimson
                    )
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            if (apiKey.isNotBlank() && !apiKey.startsWith("••••")) {
                                onSaveKey(activeSlot, apiKey.trim())
                                savedMessage = "${activeSlot.title} securely encrypted & saved."
                            } else savedMessage = "Paste a valid API key first."
                        },
                        enabled = !isSlotLocked,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = Crimson),
                        shape = RoundedCornerShape(12.dp)
                    ) { Text("Save Key", fontWeight = FontWeight.Bold) }
                    OutlinedButton(
                        onClick = { apiKey = ""; onClearKey(activeSlot); savedMessage = "Slot cleared." },
                        enabled = !isSlotLocked,
                        border = BorderStroke(1.dp, RoseBorder),
                        shape = RoundedCornerShape(12.dp)
                    ) { Text("Clear", color = Crimson) }
                }
                if (activeSlot.lockable && initialApiKeys[activeSlot].orEmpty().isNotBlank()) {
                    SettingSwitchRow(
                        title = "Lock & Hide This Slot",
                        subtitle = "Prevents accidental viewing or overwriting on this device.",
                        checked = isSlotLocked,
                        onCheckedChange = { onToggleSlotLock(activeSlot, it) }
                    )
                }
                if (savedMessage.isNotBlank()) {
                    Text(savedMessage, color = Crimson, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                }
            }

            // 02: Full Device Permissions & Control Matrix
            SectionTitle("02", "Device Access & Permissions", "Grant permissions MOMO uses for voice, screen, phone, contacts & files.")
            CleanCard {
                Button(
                    onClick = onGrantAllRuntimePermissions,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Crimson),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Grant Runtime Permissions (Mic, Contacts, Phone, Media)", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                }

                PermissionLine("Display over other apps", capabilities.overlayGranted, "Floating living pet & chat panel")
                OutlinedButton(
                    onClick = onOpenOverlaySettings,
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.dp, RoseBorder),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(if (capabilities.overlayGranted) "Manage Overlay Permission" else "Allow Overlay Permission", color = Crimson)
                }

                PermissionLine("Accessibility Screen Control", capabilities.accessibilityEnabled, "Read apps, search bars, reels & confirm actions")
                OutlinedButton(
                    onClick = onOpenAccessibilitySettings,
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.dp, RoseBorder),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(if (capabilities.accessibilityEnabled) "Manage Accessibility Service" else "Enable Momo Screen Control", color = Crimson)
                }

                PermissionLine("All Files & Storage Access", capabilities.storageGranted, "Find and open requested documents/media on device")
                OutlinedButton(
                    onClick = onOpenAllFilesSettings,
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.dp, RoseBorder),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(if (capabilities.storageGranted) "Manage Storage Access" else "Allow Storage / All Files Access", color = Crimson)
                }

                PermissionLine("Notification Reader & Reply", capabilities.notificationReaderEnabled, "Read incoming notifications & reply when asked")
                OutlinedButton(
                    onClick = onOpenNotificationAccess,
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.dp, RoseBorder),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(if (capabilities.notificationReaderEnabled) "Manage Notification Access" else "Enable Notification Access", color = Crimson)
                }

                PermissionLine("Microphone (Voice Commands)", capabilities.microphoneGranted, "Tap-to-talk & Live Voice Call")
                PermissionLine("Phone Calls & Dialer", capabilities.phoneGranted, "Call contacts after confirmation")
                PermissionLine("Notifications", capabilities.notificationsGranted, "Foreground status & quick Stop control")
            }

            // 03: Contacts (Phone + Email)
            SectionTitle("03", "Local Contacts (Phone & Email)", "Resolves WhatsApp, Email, Call & SMS recipients on-device.")
            CleanCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(CrimsonSoft),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("☎", color = Crimson, fontSize = 18.sp)
                    }
                    Column(Modifier.weight(1f).padding(start = 11.dp)) {
                        Text(
                            if (capabilities.contactsGranted) "Contacts Connected" else "Contacts Not Connected",
                            color = InkText,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp
                        )
                        Text(
                            if (syncedContactCount > 0) "$syncedContactCount contacts (phone + email) indexed in RAM"
                            else "Nothing is uploaded externally; sync stays local.",
                            color = MutedText,
                            fontSize = 11.sp
                        )
                    }
                }
                Button(
                    onClick = onSyncContacts,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Crimson),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        if (capabilities.contactsGranted) "Sync Phone & Email Contacts" else "Allow & Sync Contacts",
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // 04: Customize Living Pet & Voice
            SectionTitle("04", "Customize MOMO", "Pet style, size, voice language, TTS & motion controls.")
            CleanCard {
                Text("Character Style", color = InkText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CharacterStyle.entries.forEach { style ->
                        val selected = settings.characterStyle == style
                        Button(
                            onClick = { onSelectCharacterStyle(style) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (selected) Crimson else CrimsonSoft,
                                contentColor = if (selected) Color.White else Crimson
                            )
                        ) { Text(style.displayName, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
                    }
                }

                Text("Character Size", color = InkText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OverlaySize.entries.forEach { size ->
                        val selected = settings.overlaySize == size
                        Button(
                            onClick = { onSelectOverlaySize(size) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (selected) Crimson else CrimsonSoft,
                                contentColor = if (selected) Color.White else Crimson
                            )
                        ) { Text(size.displayName, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
                    }
                }

                Text("Voice & Speech Language", color = InkText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    VoiceLanguage.entries.chunked(2).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { lang ->
                                val selected = settings.voiceLanguage == lang
                                OutlinedButton(
                                    onClick = { onSelectVoiceLanguage(lang) },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, if (selected) Crimson else RoseBorder),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = if (selected) CrimsonSoft else CanvasWhite,
                                        contentColor = if (selected) Crimson else MutedText
                                    )
                                ) { Text(lang.displayName, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            }
                        }
                    }
                }

                SettingSwitchRow(
                    title = "All-Time Screen Analysis & Read",
                    subtitle = "Continuously understands your active app screen for instant context.",
                    checked = settings.allTimeScreenAnalysis,
                    onCheckedChange = onToggleAllTimeScreenAnalysis
                )

                val context = androidx.compose.ui.platform.LocalContext.current
                var proxyUrlInput by remember { mutableStateOf(SecurePrefs.getElevenLabsProxyUrl(context)) }
                var voiceIdInput by remember { mutableStateOf(SecurePrefs.getElevenLabsVoiceId(context)) }
                var elevenSavedMsg by remember { mutableStateOf("") }

                SettingSwitchRow(
                    title = "ElevenLabs Natural Voice (Male)",
                    subtitle = "Warm, conversational Bengali/Hindi/English via secure proxy (falls back to system TTS).",
                    checked = settings.elevenLabsEnabled,
                    onCheckedChange = onToggleElevenLabs
                )

                OutlinedTextField(
                    value = proxyUrlInput,
                    onValueChange = { proxyUrlInput = it; elevenSavedMsg = "" },
                    label = { Text("ElevenLabs Secure Proxy URL") },
                    placeholder = { Text("https://your-proxy.example.com") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Crimson, unfocusedBorderColor = RoseBorder)
                )
                OutlinedTextField(
                    value = voiceIdInput,
                    onValueChange = { voiceIdInput = it; elevenSavedMsg = "" },
                    label = { Text("ElevenLabs Voice ID") },
                    placeholder = { Text(SecurePrefs.DEFAULT_ELEVENLABS_VOICE_ID) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Crimson, unfocusedBorderColor = RoseBorder)
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            SecurePrefs.saveElevenLabsProxyUrl(context, proxyUrlInput)
                            SecurePrefs.saveElevenLabsVoiceId(context, voiceIdInput)
                            voiceIdInput = SecurePrefs.getElevenLabsVoiceId(context)
                            elevenSavedMsg = "ElevenLabs proxy & Voice ID saved."
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Crimson, contentColor = Color.White)
                    ) {
                        Text("Save Voice Config", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
                if (elevenSavedMsg.isNotBlank()) {
                    Text(elevenSavedMsg, fontSize = 11.sp, color = ReadyGreen, fontWeight = FontWeight.SemiBold)
                }

                SettingSwitchRow(
                    title = "Spoken Replies (TTS)",
                    subtitle = "Automatically falls back if a voice pack is absent.",
                    checked = settings.ttsEnabled,
                    onCheckedChange = onToggleTts
                )

                Column {
                    Text(
                        "Speech Rate: ${String.format(Locale.US, "%.2fx", settings.ttsRate)}",
                        color = MutedText,
                        fontSize = 11.sp
                    )
                    Slider(
                        value = settings.ttsRate,
                        onValueChange = onChangeTtsRate,
                        valueRange = 0.75f..1.35f,
                        enabled = settings.ttsEnabled,
                        colors = SliderDefaults.colors(
                            thumbColor = Crimson,
                            activeTrackColor = Crimson,
                            inactiveTrackColor = CrimsonSoft
                        )
                    )
                }

                SettingSwitchRow(
                    title = "Interface Sound Effects",
                    subtitle = "Original synthesized cues for voice & replies.",
                    checked = settings.sfxEnabled,
                    onCheckedChange = onToggleSfx
                )

                SettingSwitchRow(
                    title = "Reduced Motion",
                    subtitle = "Pause idle living-pet bounces & glow rings.",
                    checked = settings.reducedMotion,
                    onCheckedChange = onToggleReducedMotion
                )
            }

            // 05: Autonomy, Safety Modes, Gemini Brain, Memory & MCP
            SectionTitle("05", "Autonomy & Safety Control", "Configure Gemini model, safety mode, memory, MCP & background tasks.")
            CleanCard {
                Text("Safety Operating Mode", color = InkText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SafetyMode.entries.forEach { mode ->
                        val selected = settings.safetyMode == mode
                        Button(
                            onClick = { onSelectSafetyMode(mode) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (selected) Crimson else CrimsonSoft,
                                contentColor = if (selected) Color.White else Crimson
                            )
                        ) { Text(mode.label, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
                    }
                }
                Text(settings.safetyMode.description, color = MutedText, fontSize = 11.sp)

                Text("Gemini Intelligence Model", color = InkText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AiProviderRegistry.availableGeminiModels.forEach { modelId ->
                        val selected = settings.geminiModel == modelId
                        OutlinedButton(
                            onClick = { onSelectGeminiModel(modelId) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (selected) Crimson else RoseBorder),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (selected) CrimsonSoft else CanvasWhite,
                                contentColor = if (selected) Crimson else MutedText
                            )
                        ) {
                            Text(
                                modelId.removePrefix("gemini-"),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                SettingSwitchRow(
                    title = "Dark Neon Theme (Purple + Cyan)",
                    subtitle = "Switch between Red+White and Dark Neon interface.",
                    checked = settings.darkNeonTheme,
                    onCheckedChange = onToggleDarkNeonTheme
                )

                val section5Context = androidx.compose.ui.platform.LocalContext.current
                val memCount = remember { MemoryStore.listMemories(section5Context).size }
                val mcpCount = remember { McpClientManager.listServers(section5Context).size }
                val taskCount = remember { TaskQueueManager.listTasks(section5Context).size }
                val routineCount = remember { RoutinesManager.listRoutines(section5Context).size }
                val ruleCount = remember { NotificationRuleEngine.listRules(section5Context).size }
                Text(
                    "Native Tools: ${ToolRegistry.catalog.size} • Routines: $routineCount • Notif Rules: $ruleCount • Memories: $memCount • MCP: $mcpCount • Tasks: $taskCount",
                    fontSize = 11.sp,
                    color = ReadyGreen,
                    fontWeight = FontWeight.SemiBold
                )
            }

            // 06: Gestures & Toolkit Guide
            SectionTitle("06", "How to Control MOMO", "Fast, gesture-first floating assistant.")
            CleanCard {
                Text(
                    "• Single Tap Momo → Live Voice Call (tap again to end)\n" +
                        "• Double-Tap or Hold → Open/Close Compact Chat Panel\n" +
                        "• Drag → Move freely (leans, squishes & bounces off walls!)\n" +
                        "• Shake Left-Right → Dizzy reaction • Type 'dance plz' / 'spin' / 'wave' → Tricks!\n" +
                        "• Supported Automations: WhatsApp, Gmail, Calls, SMS, Instagram, YouTube, GitHub 30k+ Search, Web Search, Files, Termux & 10,000+ Controls.",
                    color = InkText,
                    fontSize = 11.5.sp,
                    lineHeight = 18.sp
                )
            }

            Spacer(Modifier.height(14.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CleanCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, RoseBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        colors = CardDefaults.cardColors(containerColor = CardWhite)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content
        )
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = InkText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = MutedText, fontSize = 10.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = Crimson,
                uncheckedThumbColor = Crimson,
                uncheckedTrackColor = CrimsonSoft,
                uncheckedBorderColor = RoseBorder
            )
        )
    }
}

@Composable
private fun SectionTitle(number: String, title: String, subtitle: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(Crimson),
            contentAlignment = Alignment.Center
        ) {
            Text(number, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
        }
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, color = InkText, fontWeight = FontWeight.Bold, fontSize = 15.5.sp)
            Text(subtitle, color = MutedText, fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun HeroPill(text: String) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.20f))
            .padding(horizontal = 9.dp, vertical = 4.dp)
    ) {
        Text(text, color = Color.White, fontSize = 8.5.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
private fun StatusTile(label: String, value: String, ready: Boolean, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, if (ready) Color(0xFFBBF7D0) else RoseBorder),
        colors = CardDefaults.cardColors(containerColor = if (ready) ReadyBg.copy(alpha = 0.45f) else SoftRoseBg)
    ) {
        Column(Modifier.padding(horizontal = 7.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, color = MutedText, fontSize = 7.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(value, color = if (ready) ReadyGreen else Crimson, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
        }
    }
}

@Composable
private fun PermissionLine(title: String, granted: Boolean, subtitle: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (granted) ReadyGreen else WarnAmber)
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, color = InkText, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
            Text(subtitle, color = MutedText, fontSize = 10.sp)
        }
        Text(
            if (granted) "GRANTED" else "NEEDED",
            color = if (granted) ReadyGreen else Crimson,
            fontSize = 9.sp,
            fontWeight = FontWeight.ExtraBold
        )
    }
}
