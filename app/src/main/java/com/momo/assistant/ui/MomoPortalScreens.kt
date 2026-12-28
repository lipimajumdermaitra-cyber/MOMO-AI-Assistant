package com.momo.assistant.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.momo.assistant.R
import com.momo.assistant.ai.GeminiClient
import com.momo.assistant.ai.WebKnowledgeClient
import com.momo.assistant.auth.MomoAuthManager
import com.momo.assistant.automation.ActionExecutor
import com.momo.assistant.automation.DeviceControl
import com.momo.assistant.catalog.MomoCatalog
import com.momo.assistant.data.MomoDiagnosticsLog
import com.momo.assistant.mcp.McpClientManager
import com.momo.assistant.memory.MemoryStore
import com.momo.assistant.notifications.NotificationRuleEngine
import com.momo.assistant.overlay.OverlayUiState
import com.momo.assistant.tasks.RoutinesManager
import com.momo.assistant.tasks.TaskQueueManager
import com.momo.assistant.terminal.MomoTerminalEngine
import com.momo.assistant.update.AppUpdateManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val Crimson = Color(0xFFD92332)
private val CrimsonDeep = Color(0xFFA81421)
private val CrimsonSoft = Color(0xFFFFEBED)
private val RoseBorder = Color(0xFFF3D4D7)
private val InkText = Color(0xFF18181B)
private val MutedText = Color(0xFF6B7280)
private val ReadyGreen = Color(0xFF15803D)
private val ReadyBg = Color(0xFFDCFCE7)

enum class MomoNavTab(val label: String) {
    HOME("HOME"),
    CHAT("CHAT"),
    TERMINAL("TERMINAL"),
    AUTONOMY("AUTONOMY"),
    SKILL("SKILL"),
    PLUGINS("PLUGINS"),
    UPDATES("UPDATES"),
    HELP("HELP & SUPPORT")
}

@Composable
fun GoogleSignInGateScreen(
    firebaseConfigured: Boolean,
    webClientConfigured: Boolean,
    onCredentialSignIn: () -> Unit,
    onEmailSignIn: (email: String, name: String) -> Unit
) {
    var email by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var showEmailForm by remember { mutableStateOf(!webClientConfigured) }
    var errorMsg by remember { mutableStateOf("") }

    Surface(modifier = Modifier.fillMaxSize(), color = Color.White) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0xFFFFF5F6), Color.White, Color(0xFFFFF8F8))))
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = CircleShape,
                color = CrimsonSoft,
                border = BorderStroke(2.dp, Crimson),
                modifier = Modifier.size(92.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Image(
                        painter = painterResource(R.drawable.ic_launcher_foreground),
                        contentDescription = "MOMO AI Logo",
                        modifier = Modifier.size(82.dp)
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            Text(
                text = "Welcome to MOMO AI",
                fontSize = 24.sp,
                fontWeight = FontWeight.ExtraBold,
                color = InkText
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Sign in with your Google Account to unlock All-Time Screen AI, 100+ Skills, 8 Core Plugins & Cloud Sync.",
                fontSize = 13.sp,
                color = MutedText,
                lineHeight = 19.sp
            )
            Spacer(Modifier.height(22.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = BorderStroke(1.dp, RoseBorder),
                elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CloudDone,
                            contentDescription = null,
                            tint = if (firebaseConfigured) ReadyGreen else Crimson,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (firebaseConfigured) "Firebase Connected" else "Firebase Ready (Local Vault Mode)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (firebaseConfigured) ReadyGreen else Crimson
                        )
                    }

                    Button(
                        onClick = {
                            if (webClientConfigured) {
                                onCredentialSignIn()
                            } else {
                                showEmailForm = true
                                errorMsg = "Google OAuth Web Client ID pending — enter your Google email below to continue."
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Crimson, contentColor = Color.White)
                    ) {
                        Text("Continue with Google", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }

                    if (!showEmailForm) {
                        OutlinedButton(
                            onClick = { showEmailForm = true },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, RoseBorder)
                        ) {
                            Text("Sign in with Google Email", color = InkText, fontSize = 13.sp)
                        }
                    }

                    if (showEmailForm) {
                        HorizontalDivider(color = RoseBorder)
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text("Your Name") },
                            placeholder = { Text("e.g. Ristar") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Crimson,
                                unfocusedBorderColor = RoseBorder,
                                focusedLabelColor = Crimson
                            )
                        )
                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it; errorMsg = "" },
                            label = { Text("Google Account Email") },
                            placeholder = { Text("example@gmail.com") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Crimson,
                                unfocusedBorderColor = RoseBorder,
                                focusedLabelColor = Crimson
                            )
                        )
                        if (errorMsg.isNotBlank()) {
                            Text(errorMsg, fontSize = 11.sp, color = Crimson)
                        }
                        Button(
                            onClick = {
                                if (!email.contains("@") || !email.contains(".")) {
                                    errorMsg = "Please enter a valid Google email (e.g. name@gmail.com)."
                                } else {
                                    onEmailSignIn(email.trim(), name.trim())
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = CrimsonDeep, contentColor = Color.White)
                        ) {
                            Text("Sign In & Enter MOMO AI", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

private enum class ChatHubMode(val label: String) {
    AI("AI Chat"),
    WEB("Web Search"),
    GITHUB("GitHub 30k+"),
    CONTROL("Phone Control")
}

private data class HubChatItem(
    val isUser: Boolean,
    val title: String,
    val body: String
)

@Composable
fun ChatHubScreen(onStartOverlay: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(ChatHubMode.AI) }
    var input by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    val messages = remember {
        mutableStateListOf(
            HubChatItem(
                isUser = false,
                title = "MOMO AI • ChatGPT / SkyDive Hub",
                body = "Ask anything, search 30,000+ GitHub repos, search the live web, or run full mobile automation."
            )
        )
    }

    Column(modifier = Modifier.fillMaxSize().background(Color(0xFFFFFAFA))) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ChatHubMode.entries.forEach { item ->
                val selected = mode == item
                FilterChip(
                    selected = selected,
                    onClick = { mode = item },
                    label = { Text(item.label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                    leadingIcon = {
                        Icon(
                            imageVector = when (item) {
                                ChatHubMode.AI -> Icons.Rounded.AutoAwesome
                                ChatHubMode.WEB -> Icons.Rounded.Language
                                ChatHubMode.GITHUB -> Icons.Rounded.Code
                                ChatHubMode.CONTROL -> Icons.Rounded.Extension
                            },
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Crimson,
                        selectedLabelColor = Color.White,
                        selectedLeadingIconColor = Color.White
                    )
                )
            }
        }

        if (OverlayUiState.liveScreenSummary.isNotBlank()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                shape = RoundedCornerShape(12.dp),
                color = CrimsonSoft,
                border = BorderStroke(1.dp, RoseBorder)
            ) {
                Text(
                    text = "Live Screen Context: ${OverlayUiState.liveForegroundApp.ifBlank { "Active" }} — ${OverlayUiState.liveScreenSummary.take(90)}...",
                    fontSize = 11.sp,
                    color = CrimsonDeep,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(6.dp))
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(messages) { msg ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (msg.isUser) Arrangement.End else Arrangement.Start
                ) {
                    Card(
                        modifier = Modifier.fillMaxWidth(0.88f),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (msg.isUser) Crimson else Color.White
                        ),
                        border = if (msg.isUser) null else BorderStroke(1.dp, RoseBorder)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = msg.title,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (msg.isUser) Color.White.copy(alpha = 0.85f) else Crimson
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = msg.body,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = if (msg.isUser) Color.White else InkText
                            )
                        }
                    }
                }
            }
        }

        if (loading) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color = Crimson,
                trackColor = CrimsonSoft
            )
        }

        Surface(
            color = Color.White,
            shadowElevation = 6.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    placeholder = {
                        Text(
                            when (mode) {
                                ChatHubMode.AI -> "Ask MOMO anything..."
                                ChatHubMode.WEB -> "Search live web..."
                                ChatHubMode.GITHUB -> "Search GitHub repos (e.g. android ai)..."
                                ChatHubMode.CONTROL -> "Command phone (e.g. open YouTube)..."
                            },
                            fontSize = 13.sp
                        )
                    },
                    modifier = Modifier.weight(1f),
                    maxLines = 3,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Crimson,
                        unfocusedBorderColor = RoseBorder
                    )
                )
                IconButton(
                    onClick = {
                        val query = input.trim()
                        if (query.isBlank() || loading) return@IconButton
                        input = ""
                        messages.add(HubChatItem(true, "You • ${mode.label}", query))
                        loading = true
                        scope.launch {
                            val reply = when (mode) {
                                ChatHubMode.GITHUB -> {
                                    WebKnowledgeClient.searchGitHubRepos(query, 6).fold(
                                        onSuccess = { repos ->
                                            if (repos.isEmpty()) "No GitHub repos matched '$query'."
                                            else repos.joinToString("\n\n") { r ->
                                                "★ ${r.stars} • ${r.fullName} [${r.language}]\n${r.description}\n${r.url}"
                                            }
                                        },
                                        onFailure = { "GitHub search error: ${it.message}" }
                                    )
                                }
                                ChatHubMode.WEB -> {
                                    WebKnowledgeClient.searchWebSummary(query).getOrElse {
                                        "Web search error: ${it.message}"
                                    }
                                }
                                ChatHubMode.AI, ChatHubMode.CONTROL -> {
                                    runCatching {
                                        val plan = GeminiClient.createPlan(
                                            context = context,
                                            userText = query,
                                            visibleScreenText = OverlayUiState.liveScreenSummary,
                                            conversationContext = "IN-APP CHAT HUB MODE: ${mode.label}"
                                        )
                                        if (mode == ChatHubMode.CONTROL && plan.steps.isNotEmpty()) {
                                            if (!plan.needsHumanApproval(query)) {
                                                val exec = ActionExecutor.execute(context, plan.steps, humanApproved = false) {}
                                                "${plan.reply}\n\nExecution: $exec"
                                            } else {
                                                onStartOverlay()
                                                "${plan.reply}\n\nSensitive steps need overlay confirmation — floating Momo started!"
                                            }
                                        } else {
                                            plan.reply
                                        }
                                    }.getOrElse { "AI error: ${it.message}" }
                                }
                            }
                            messages.add(HubChatItem(false, "MOMO AI", reply))
                            loading = false
                        }
                    },
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(Crimson)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send", tint = Color.White)
                }
            }
        }
    }
}

@Composable
fun SkillsScreen(
    onSyncedChange: (installedSkills: List<String>) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val allSkills = remember { MomoCatalog.skills }
    val categories = remember { listOf("All") + allSkills.map { it.category }.distinct() }
    var selectedCategory by remember { mutableStateOf("All") }
    var query by remember { mutableStateOf("") }
    var installedIds by remember { mutableStateOf(MomoCatalog.installedSkillIds(context)) }
    var enabledIds by remember { mutableStateOf(MomoCatalog.enabledSkillIds(context)) }
    val downloadingProgress = remember { mutableStateMapOf<String, Float>() }

    val filtered = remember(selectedCategory, query) {
        allSkills.filter { skill ->
            (selectedCategory == "All" || skill.category == selectedCategory) &&
                (query.isBlank() || skill.name.contains(query, true) || skill.description.contains(query, true))
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(Color(0xFFFFFAFA))) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("${allSkills.size} Skills Library", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = InkText)
                Surface(shape = RoundedCornerShape(999.dp), color = CrimsonSoft) {
                    Text(
                        "${installedIds.size} Downloaded",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Crimson,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search 100+ skills...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = Crimson) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Crimson, unfocusedBorderColor = RoseBorder)
            )
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                categories.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat, fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Crimson,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(filtered, key = { it.id }) { skill ->
                val isInstalled = skill.id in installedIds
                val isEnabled = skill.id in enabledIds
                val progress = downloadingProgress[skill.id]

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    border = BorderStroke(1.dp, if (isEnabled) Crimson else RoseBorder)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(skill.name, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = InkText)
                                Text("${skill.category} • ${skill.sizeKb} KB", fontSize = 11.sp, color = Crimson)
                            }
                            if (isInstalled) {
                                Switch(
                                    checked = isEnabled,
                                    onCheckedChange = { checked ->
                                        MomoCatalog.toggleSkillEnabled(context, skill.id, checked)
                                        enabledIds = MomoCatalog.enabledSkillIds(context)
                                    },
                                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = Crimson)
                                )
                            } else if (progress == null) {
                                Button(
                                    onClick = {
                                        scope.launch {
                                            for (p in 1..10) {
                                                downloadingProgress[skill.id] = p / 10f
                                                delay(45L)
                                            }
                                            MomoCatalog.markSkillInstalled(context, skill.id, enabled = true)
                                            downloadingProgress.remove(skill.id)
                                            installedIds = MomoCatalog.installedSkillIds(context)
                                            enabledIds = MomoCatalog.enabledSkillIds(context)
                                            onSyncedChange(installedIds.toList())
                                        }
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Crimson, contentColor = Color.White),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Download", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        Text(skill.description, fontSize = 12.sp, color = MutedText)
                        if (progress != null) {
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)),
                                color = Crimson,
                                trackColor = CrimsonSoft
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PluginsScreen(
    onSyncedChange: (installedPlugins: List<String>) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val plugins = remember { MomoCatalog.plugins }
    var installedIds by remember { mutableStateOf(MomoCatalog.installedPluginIds(context)) }
    var enabledIds by remember { mutableStateOf(MomoCatalog.enabledPluginIds(context)) }
    val downloadingProgress = remember { mutableStateMapOf<String, Float>() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(Color(0xFFFFFAFA)),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("MOMO Core Plugins (8)", fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, color = InkText)
                    Text("Download & enable plugins to upgrade Momo's automation engine.", fontSize = 12.sp, color = MutedText)
                }
                Surface(shape = RoundedCornerShape(999.dp), color = ReadyBg) {
                    Text(
                        "${installedIds.size}/8 Ready",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = ReadyGreen,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }

        items(plugins, key = { it.id }) { plugin ->
            val isInstalled = plugin.id in installedIds
            val isEnabled = plugin.id in enabledIds
            val progress = downloadingProgress[plugin.id]

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = BorderStroke(1.2.dp, if (isEnabled) Crimson else RoseBorder),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(plugin.name, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, color = InkText)
                                Surface(shape = RoundedCornerShape(6.dp), color = CrimsonSoft) {
                                    Text(
                                        plugin.badge,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Crimson,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text("${plugin.version} • ${plugin.sizeMb}", fontSize = 11.sp, color = MutedText)
                        }

                        if (isInstalled) {
                            Switch(
                                checked = isEnabled,
                                onCheckedChange = { checked ->
                                    MomoCatalog.togglePluginEnabled(context, plugin.id, checked)
                                    enabledIds = MomoCatalog.enabledPluginIds(context)
                                },
                                colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = Crimson)
                            )
                        } else if (progress == null) {
                            Button(
                                onClick = {
                                    scope.launch {
                                        for (p in 1..12) {
                                            downloadingProgress[plugin.id] = p / 12f
                                            delay(55L)
                                        }
                                        MomoCatalog.markPluginInstalled(context, plugin.id, enabled = true)
                                        downloadingProgress.remove(plugin.id)
                                        installedIds = MomoCatalog.installedPluginIds(context)
                                        enabledIds = MomoCatalog.enabledPluginIds(context)
                                        onSyncedChange(installedIds.toList())
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Crimson, contentColor = Color.White)
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Download", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    Text(plugin.description, fontSize = 12.sp, color = MutedText, lineHeight = 17.sp)

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        plugin.capabilities.forEach { cap ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xFFFFF5F6),
                                border = BorderStroke(1.dp, RoseBorder)
                            ) {
                                Text(
                                    cap,
                                    fontSize = 10.sp,
                                    color = CrimsonDeep,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    if (progress != null) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)),
                            color = Crimson,
                            trackColor = CrimsonSoft
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun HelpSupportScreen(
    capabilities: DeviceControl.CapabilityStatus,
    userSession: MomoAuthManager.GoogleUserSession?,
    onOpenOverlaySettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenNotificationAccess: () -> Unit
) {
    val context = LocalContext.current
    val firebaseReady = remember { MomoAuthManager.isFirebaseConfigured(context) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFFFFAFA))
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            border = BorderStroke(1.dp, RoseBorder)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.HelpOutline, contentDescription = null, tint = Crimson)
                    Text("MOMO AI Setup & Diagnostics", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = InkText)
                }
                Text(
                    "1. Grant Accessibility, Overlay, Microphone, Contacts, and Notification Access.\n" +
                        "2. Download INSTA+, WHATSAPP, GMAILX, YTX, ORDERX, MOMO+, MA 1.7.4 & Automation plus from PLUGINS.\n" +
                        "3. Enable All-Time Screen Analysis on HOME so Momo always understands your active app.\n" +
                        "4. Tap the floating Momo pet once to start/stop Live Voice Call, or hold/double-tap for quick chat.",
                    fontSize = 12.sp,
                    color = MutedText,
                    lineHeight = 18.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onOpenOverlaySettings, modifier = Modifier.weight(1f)) {
                        Text("Overlay", fontSize = 11.sp, color = Crimson)
                    }
                    OutlinedButton(onClick = onOpenAccessibilitySettings, modifier = Modifier.weight(1f)) {
                        Text("Accessibility", fontSize = 11.sp, color = Crimson)
                    }
                    OutlinedButton(onClick = onOpenNotificationAccess, modifier = Modifier.weight(1f)) {
                        Text("Notifs", fontSize = 11.sp, color = Crimson)
                    }
                }
            }
        }

        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            border = BorderStroke(1.dp, RoseBorder)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Shield, contentDescription = null, tint = Crimson)
                    Text("Account & Firebase Status", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = InkText)
                }
                Text("Signed in: ${userSession?.email ?: "Not signed in"}", fontSize = 12.sp, color = InkText)
                Text(
                    "Firebase SDK: ${if (firebaseReady) "Connected (google-services.json active)" else "Standby (drop google-services.json into app/ to enable cloud Firebase Auth + Firestore)"}",
                    fontSize = 12.sp,
                    color = MutedText
                )
                Text("Capabilities ready: ${capabilities.grantedCount}/${capabilities.totalCount}", fontSize = 12.sp, color = ReadyGreen, fontWeight = FontWeight.SemiBold)
            }
        }

        // Report a Bug -> sends via user's signed-in Gmail to iamblazzy0@gmail.com
        var bugText by remember { mutableStateOf("") }
        var bugStatus by remember { mutableStateOf("") }
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            border = BorderStroke(1.dp, RoseBorder)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Report a Bug", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = InkText)
                Text(
                    "Describe the bug below. It will be sent from your signed-in account (${userSession?.email ?: "Gmail"}) to iamblazzy0@gmail.com.",
                    fontSize = 12.sp,
                    color = MutedText
                )
                OutlinedTextField(
                    value = bugText,
                    onValueChange = { bugText = it; bugStatus = "" },
                    label = { Text("Describe the bug or issue") },
                    placeholder = { Text("Write what happened, which app/screen, and steps...") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Crimson,
                        unfocusedBorderColor = RoseBorder
                    )
                )
                Button(
                    onClick = {
                        val cleanBug = bugText.trim()
                        if (cleanBug.isBlank()) {
                            bugStatus = "Please describe the bug first."
                            return@Button
                        }
                        val reporter = userSession?.email?.ifBlank { "Unknown" } ?: "Unknown"
                        val reporterName = userSession?.displayName?.ifBlank { "MOMO User" } ?: "MOMO User"
                        val subject = "MOMO AI v1.7.0 Bug Report from $reporter"
                        val body = buildString {
                            appendLine("Reporter: $reporterName ($reporter)")
                            appendLine("Device: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} (Android ${android.os.Build.VERSION.RELEASE})")
                            appendLine("Capabilities: ${capabilities.grantedCount}/${capabilities.totalCount}")
                            appendLine()
                            appendLine("Bug Description:")
                            appendLine(cleanBug)
                            appendLine()
                            appendLine("Recent Trace (Secrets Redacted):")
                            appendLine(MomoDiagnosticsLog.exportSummary(8))
                        }
                        val mailUri = android.net.Uri.parse(
                            "mailto:iamblazzy0@gmail.com?subject=${android.net.Uri.encode(subject)}&body=${android.net.Uri.encode(body)}"
                        )
                        val gmailIntent = android.content.Intent(android.content.Intent.ACTION_SENDTO, mailUri).apply {
                            setPackage("com.google.android.gm")
                            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        val fallbackIntent = android.content.Intent(android.content.Intent.ACTION_SENDTO, mailUri).apply {
                            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        val launched = runCatching { context.startActivity(gmailIntent); true }.getOrElse {
                            runCatching { context.startActivity(fallbackIntent); true }.getOrDefault(false)
                        }
                        if (launched) {
                            bugStatus = "Opened Gmail to send your bug report to iamblazzy0@gmail.com."
                            bugText = ""
                        } else {
                            bugStatus = "No email app found on device. Please install Gmail."
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Crimson, contentColor = Color.White)
                ) {
                    Text("Send Bug Report", fontWeight = FontWeight.Bold)
                }
                if (bugStatus.isNotBlank()) {
                    Text(bugStatus, fontSize = 11.5.sp, color = Crimson, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
fun UpdatesScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var autoUpdate by remember { mutableStateOf(AppUpdateManager.isAutoUpdateEnabled(context)) }
    var checking by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }
    var updateInfo by remember { mutableStateOf<AppUpdateManager.UpdateInfo?>(null) }
    var statusText by remember { mutableStateOf("Current version: v${AppUpdateManager.currentAppVersion(context)}") }

    fun runCheck(autoDownloadIfFound: Boolean) {
        if (checking || downloading) return
        checking = true
        statusText = "Checking GitHub for new MOMO AI updates..."
        scope.launch {
            AppUpdateManager.checkForUpdates(context).onSuccess { info ->
                updateInfo = info
                if (info.hasUpdate) {
                    statusText = "New update v${info.latestVersion} available!"
                    val url = info.apkDownloadUrl
                    if (autoDownloadIfFound && !url.isNullOrBlank()) {
                        downloading = true
                        AppUpdateManager.downloadAndInstallApk(context, url) { progress = it }
                            .onSuccess { statusText = it }
                            .onFailure { statusText = "Download error: ${it.message}" }
                        downloading = false
                    }
                } else {
                    statusText = "You are up to date (v${info.currentVersion})."
                }
            }.onFailure { err ->
                statusText = "Update check failed: ${err.message}"
            }
            checking = false
        }
    }

    androidx.compose.runtime.LaunchedEffect(Unit) {
        runCheck(autoDownloadIfFound = autoUpdate)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFFFFAFA))
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            border = BorderStroke(1.dp, RoseBorder)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("MOMO AI Auto-Updater", fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, color = InkText)
                Text(statusText, fontSize = 12.5.sp, color = Crimson, fontWeight = FontWeight.SemiBold)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto-Check & Download Updates", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = InkText)
                        Text("Automatically downloads new APK releases & opens Android installer.", fontSize = 11.sp, color = MutedText)
                    }
                    Switch(
                        checked = autoUpdate,
                        onCheckedChange = {
                            autoUpdate = it
                            AppUpdateManager.setAutoUpdateEnabled(context, it)
                        },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = Crimson)
                    )
                }

                if (checking || downloading) {
                    if (downloading) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)),
                            color = Crimson,
                            trackColor = CrimsonSoft
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)),
                            color = Crimson,
                            trackColor = CrimsonSoft
                        )
                    }
                }

                Button(
                    onClick = { runCheck(autoDownloadIfFound = true) },
                    enabled = !checking && !downloading,
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Crimson, contentColor = Color.White)
                ) {
                    Text(if (checking) "Checking..." else if (downloading) "Downloading APK..." else "Check for Updates Now", fontWeight = FontWeight.Bold)
                }

                updateInfo?.let { info ->
                    HorizontalDivider(color = RoseBorder)
                    Text("Latest: v${info.latestVersion}", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = InkText)
                    Text(info.releaseNotes, fontSize = 12.sp, color = MutedText, lineHeight = 18.sp)
                    if (info.hasUpdate && !info.apkDownloadUrl.isNullOrBlank()) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    downloading = true
                                    AppUpdateManager.downloadAndInstallApk(context, info.apkDownloadUrl) { progress = it }
                                        .onSuccess { statusText = it }
                                        .onFailure { statusText = "Download error: ${it.message}" }
                                    downloading = false
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Download & Install v${info.latestVersion}", color = Crimson, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

private enum class AutonomySubTab(val label: String) {
    ROUTINES("Routines"),
    MEMORY("Memory"),
    RULES("Notif Rules"),
    MCP("MCP"),
    TRACE("Tasks & Trace")
}

@Composable
fun AutonomyHubScreen(onRunRoutine: (String) -> Unit = {}) {
    val context = LocalContext.current
    var subTab by remember { mutableStateOf(AutonomySubTab.ROUTINES) }
    var refreshTick by remember { mutableStateOf(0) }

    Column(modifier = Modifier.fillMaxSize().background(Color(0xFFFFFAFA))) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AutonomySubTab.entries.forEach { tab ->
                FilterChip(
                    selected = subTab == tab,
                    onClick = { subTab = tab },
                    label = { Text(tab.label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Crimson,
                        selectedLabelColor = Color.White
                    )
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            @Suppress("UNUSED_VARIABLE") val tick = refreshTick
            when (subTab) {
                AutonomySubTab.ROUTINES -> {
                    val routines = remember(refreshTick) { RoutinesManager.listRoutines(context) }
                    var newTitle by remember { mutableStateOf("") }
                    var newCmd by remember { mutableStateOf("") }
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        border = BorderStroke(1.dp, RoseBorder)
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Create Parameterized Routine", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = InkText)
                            OutlinedTextField(
                                value = newTitle,
                                onValueChange = { newTitle = it },
                                label = { Text("Routine Title") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = newCmd,
                                onValueChange = { newCmd = it },
                                label = { Text("Command Template (use {var})") },
                                placeholder = { Text("open instagram search {handle} follow") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = {
                                    RoutinesManager.saveRoutine(context, newTitle, newCmd).onSuccess {
                                        newTitle = ""; newCmd = ""; refreshTick++
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = Crimson)
                            ) { Text("Save Routine", fontWeight = FontWeight.Bold) }
                        }
                    }
                    routines.forEach { rt ->
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            border = BorderStroke(1.dp, RoseBorder)
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(rt.title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = InkText)
                                Text(rt.commandTemplate, fontSize = 12.sp, color = MutedText)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            RoutinesManager.incrementRunCount(context, rt.id)
                                            onRunRoutine(rt.commandTemplate)
                                            refreshTick++
                                        },
                                        modifier = Modifier.weight(1f),
                                        colors = ButtonDefaults.buttonColors(containerColor = Crimson)
                                    ) { Text("Run (${rt.runCount})", fontSize = 12.sp) }
                                    OutlinedButton(
                                        onClick = { RoutinesManager.deleteRoutine(context, rt.id); refreshTick++ }
                                    ) { Text("Delete", fontSize = 12.sp, color = Crimson) }
                                }
                            }
                        }
                    }
                }

                AutonomySubTab.MEMORY -> {
                    val memories = remember(refreshTick) { MemoryStore.listMemories(context) }
                    var memTitle by remember { mutableStateOf("") }
                    var memBody by remember { mutableStateOf("") }
                    var memStatus by remember { mutableStateOf("") }
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        border = BorderStroke(1.dp, RoseBorder)
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Add Long-Term Memory", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = InkText)
                            OutlinedTextField(value = memTitle, onValueChange = { memTitle = it; memStatus = "" }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = memBody, onValueChange = { memBody = it; memStatus = "" }, label = { Text("Detail (passwords/OTPs blocked)") }, modifier = Modifier.fillMaxWidth())
                            if (memStatus.isNotBlank()) Text(memStatus, fontSize = 11.sp, color = Crimson)
                            Button(
                                onClick = {
                                    MemoryStore.storeMemory(context, memTitle, memBody).fold(
                                        onSuccess = { memTitle = ""; memBody = ""; memStatus = "Saved!"; refreshTick++ },
                                        onFailure = { memStatus = it.message ?: "Blocked." }
                                    )
                                },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = Crimson)
                            ) { Text("Store Memory", fontWeight = FontWeight.Bold) }
                        }
                    }
                    memories.forEach { m ->
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            border = BorderStroke(1.dp, RoseBorder)
                        ) {
                            Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(m.title, fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = InkText)
                                    Text(m.content, fontSize = 12.sp, color = MutedText)
                                }
                                OutlinedButton(onClick = { MemoryStore.deleteMemory(context, m.id); refreshTick++ }) {
                                    Text("Del", fontSize = 11.sp, color = Crimson)
                                }
                            }
                        }
                    }
                }

                AutonomySubTab.RULES -> {
                    val rules = remember(refreshTick) { NotificationRuleEngine.listRules(context) }
                    var ruleName by remember { mutableStateOf("") }
                    var appKey by remember { mutableStateOf("whatsapp") }
                    var textKey by remember { mutableStateOf("") }
                    var replyTpl by remember { mutableStateOf("") }
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        border = BorderStroke(1.dp, RoseBorder)
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Notification Auto-Reply Rule", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = InkText)
                            OutlinedTextField(value = ruleName, onValueChange = { ruleName = it }, label = { Text("Rule Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = appKey, onValueChange = { appKey = it }, label = { Text("App (e.g. whatsapp, gmail)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = textKey, onValueChange = { textKey = it }, label = { Text("Trigger Keyword") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = replyTpl, onValueChange = { replyTpl = it }, label = { Text("Reply Text") }, modifier = Modifier.fillMaxWidth())
                            Button(
                                onClick = {
                                    NotificationRuleEngine.addRule(context, ruleName, appKey, textKey, replyTpl).onSuccess {
                                        ruleName = ""; textKey = ""; replyTpl = ""; refreshTick++
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = Crimson)
                            ) { Text("Add Rule", fontWeight = FontWeight.Bold) }
                        }
                    }
                    rules.forEach { r ->
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            border = BorderStroke(1.dp, RoseBorder)
                        ) {
                            Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("${r.name} (${r.appKeyword})", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = InkText)
                                    Text("If '${r.textKeyword}' -> '${r.replyTemplate}'", fontSize = 11.5.sp, color = MutedText)
                                }
                                Switch(
                                    checked = r.enabled,
                                    onCheckedChange = { NotificationRuleEngine.toggleRule(context, r.id, it); refreshTick++ },
                                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = Crimson)
                                )
                            }
                        }
                    }
                }

                AutonomySubTab.MCP -> {
                    val servers = remember(refreshTick) { McpClientManager.listServers(context) }
                    var mcpName by remember { mutableStateOf("") }
                    var mcpUrl by remember { mutableStateOf("") }
                    var mcpErr by remember { mutableStateOf("") }
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        border = BorderStroke(1.dp, RoseBorder)
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("MCP Server Registry (HTTPS Only)", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = InkText)
                            OutlinedTextField(value = mcpName, onValueChange = { mcpName = it; mcpErr = "" }, label = { Text("Server Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = mcpUrl, onValueChange = { mcpUrl = it; mcpErr = "" }, label = { Text("HTTPS Endpoint URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            if (mcpErr.isNotBlank()) Text(mcpErr, fontSize = 11.sp, color = Crimson)
                            Button(
                                onClick = {
                                    McpClientManager.addServer(context, mcpName, mcpUrl).fold(
                                        onSuccess = { mcpName = ""; mcpUrl = ""; refreshTick++ },
                                        onFailure = { mcpErr = it.message ?: "Invalid URL" }
                                    )
                                },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = Crimson)
                            ) { Text("Register MCP Server", fontWeight = FontWeight.Bold) }
                        }
                    }
                    servers.forEach { s ->
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            border = BorderStroke(1.dp, RoseBorder)
                        ) {
                            Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(s.name, fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = InkText)
                                    Text("${s.endpointUrl} • ${if (s.trusted) "Trusted" else "Untrusted"}", fontSize = 11.sp, color = MutedText)
                                }
                                Switch(
                                    checked = s.trusted,
                                    onCheckedChange = { McpClientManager.setTrusted(context, s.id, it); refreshTick++ },
                                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = Crimson)
                                )
                            }
                        }
                    }
                }

                AutonomySubTab.TRACE -> {
                    val traces = remember(refreshTick) { MomoDiagnosticsLog.recent(20) }
                    val tasks = remember(refreshTick) { TaskQueueManager.listTasks(context) }
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        border = BorderStroke(1.dp, RoseBorder)
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Local Execution Trace (${traces.size})", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = InkText)
                                OutlinedButton(onClick = { MomoDiagnosticsLog.clear(); refreshTick++ }) {
                                    Text("Clear", fontSize = 11.sp, color = Crimson)
                                }
                            }
                            Text(
                                traces.joinToString("\n").ifBlank { "No trace events recorded yet." },
                                fontSize = 11.sp,
                                color = MutedText,
                                lineHeight = 16.sp
                            )
                        }
                    }
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        border = BorderStroke(1.dp, RoseBorder)
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Background Task Queue (${tasks.size})", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = InkText)
                            if (tasks.isEmpty()) {
                                Text("No scheduled tasks.", fontSize = 12.sp, color = MutedText)
                            } else {
                                tasks.forEach { t ->
                                    Text("• [${t.status}] ${t.title} — ${t.checkpointNote}", fontSize = 11.5.sp, color = InkText)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MomoTerminalScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val root = remember { MomoTerminalEngine.workspaceRoot(context) }
    var currentDir by remember { mutableStateOf(root) }
    var aiMode by remember { mutableStateOf(true) }
    var input by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    val entries = remember {
        mutableStateListOf(
            MomoTerminalEngine.TerminalEntry(
                MomoTerminalEngine.EntryKind.SYSTEM,
                "MOMO Code Terminal ready (${MomoTerminalEngine.formatRelativeCwd(root, root)}). Switch between AI Agent & Shell."
            )
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0B0E17))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = MomoTerminalEngine.formatRelativeCwd(root, currentDir),
                color = Color(0xFF64F3E5),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = aiMode,
                    onClick = { aiMode = true },
                    label = { Text("AI Agent", fontSize = 11.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Color(0xFF7C3AED),
                        selectedLabelColor = Color.White,
                        labelColor = Color(0xFFCBD5E1)
                    )
                )
                FilterChip(
                    selected = !aiMode,
                    onClick = { aiMode = false },
                    label = { Text("Shell", fontSize = 11.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Crimson,
                        selectedLabelColor = Color.White,
                        labelColor = Color(0xFFCBD5E1)
                    )
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF111625))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(entries) { entry ->
                val color = when (entry.kind) {
                    MomoTerminalEngine.EntryKind.PROMPT -> Color(0xFF64F3E5)
                    MomoTerminalEngine.EntryKind.OUTPUT -> Color(0xFFE5E7EB)
                    MomoTerminalEngine.EntryKind.ERROR -> Color(0xFFFCA5A5)
                    MomoTerminalEngine.EntryKind.AI -> Color(0xFFC4B5FD)
                    MomoTerminalEngine.EntryKind.SYSTEM -> Color(0xFF94A3B8)
                }
                Text(
                    text = entry.text,
                    color = color,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                )
            }
        }

        if (running) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color = Color(0xFF64F3E5),
                trackColor = Color(0xFF1E293B)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                placeholder = {
                    Text(
                        if (aiMode) "Ask MOMO Code (e.g. create index.html snake game)..." else "Shell command (e.g. ls -la, pwd)...",
                        fontSize = 12.sp,
                        color = Color(0xFF94A3B8)
                    )
                },
                singleLine = true,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = Color(0xFF64F3E5),
                    unfocusedBorderColor = Color(0xFF334155)
                )
            )
            IconButton(
                onClick = {
                    val cmd = input.trim()
                    if (cmd.isBlank() || running) return@IconButton
                    input = ""
                    val prefix = if (aiMode) "ai> " else "$ "
                    entries.add(MomoTerminalEngine.TerminalEntry(MomoTerminalEngine.EntryKind.PROMPT, prefix + cmd))
                    running = true
                    scope.launch {
                        if (aiMode) {
                            val recentLog = entries.takeLast(8).joinToString("\n") { it.text }
                            runCatching {
                                MomoTerminalEngine.askCodingAgent(context, currentDir, cmd, recentLog)
                            }.onSuccess { (reply, _) ->
                                entries.add(MomoTerminalEngine.TerminalEntry(MomoTerminalEngine.EntryKind.AI, reply))
                            }.onFailure { err ->
                                entries.add(
                                    MomoTerminalEngine.TerminalEntry(
                                        MomoTerminalEngine.EntryKind.ERROR,
                                        "AI error: ${err.message}"
                                    )
                                )
                            }
                        } else {
                            val res = MomoTerminalEngine.executeCommand(context, currentDir, cmd)
                            currentDir = res.cwd
                            val kind = if (res.exitCode == 0) MomoTerminalEngine.EntryKind.OUTPUT else MomoTerminalEngine.EntryKind.ERROR
                            entries.add(
                                MomoTerminalEngine.TerminalEntry(
                                    kind,
                                    res.output.ifBlank { "(exit ${res.exitCode})" }
                                )
                            )
                        }
                        running = false
                    }
                },
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(if (aiMode) Color(0xFF7C3AED) else Crimson)
            ) {
                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Run", tint = Color.White)
            }
        }
    }
}
