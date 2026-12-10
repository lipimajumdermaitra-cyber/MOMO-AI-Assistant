package com.momo.assistant.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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

private val Ink = Color(0xFF08111F)
private val Panel = Color(0xFF14243A)
private val Muted = Color(0xFFA8B8CD)
private val Aqua = Color(0xFF75E3D9)

@Composable
fun MainScreen(
    initialApiKey: String,
    overlayGranted: Boolean,
    accessibilityEnabled: Boolean,
    permissionRevision: Int,
    contactsPermissionGranted: Boolean,
    syncedContactCount: Int,
    onSaveKey: (String) -> Unit,
    onClearKey: () -> Unit,
    onStartAssistant: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onSyncContacts: () -> Unit
) {
    val permissionRefreshKey = remember(permissionRevision) { permissionRevision }
    var apiKey by remember(initialApiKey) { mutableStateOf(initialApiKey) }
    var savedMessage by remember { mutableStateOf("") }

    Surface(modifier = Modifier.fillMaxSize(), color = Ink) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF142D49), Color(0xFF091726), Ink)
                    )
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(15.dp)
            ) {
                @Suppress("UNUSED_VARIABLE") val refresh = permissionRefreshKey

                // Hero
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(30.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                ) {
                    Box(
                        modifier = Modifier
                            .background(Brush.linearGradient(listOf(Color(0xFF214C68), Color(0xFF172B49), Color(0xFF17233B))))
                            .padding(18.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                Text("✦ YOUR PERSONAL AI", color = Aqua, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.5.sp)
                                Text("MOMO AI", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Black)
                                Text("A little companion. A smarter phone.", color = Color(0xFFD3E1EF), fontSize = 12.sp, lineHeight = 17.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    StatusPill("GEMINI 3.5 FLASH-LITE", Aqua)
                                    StatusPill("v1.5.0", Color(0xFFFFD68A))
                                }
                            }
                            Image(
                                painter = painterResource(R.drawable.momo_happy),
                                contentDescription = "Momo mascot",
                                modifier = Modifier.size(124.dp),
                                contentScale = ContentScale.Fit
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    StatusTile("FLOATING", if (overlayGranted) "READY" else "SETUP", overlayGranted, Modifier.weight(1f))
                    StatusTile("SCREEN CONTROL", if (accessibilityEnabled) "READY" else "SETUP", accessibilityEnabled, Modifier.weight(1f))
                    StatusTile("CONTACTS", if (syncedContactCount > 0) "$syncedContactCount" else "LOCAL", syncedContactCount > 0, Modifier.weight(1f))
                }

                SectionTitle("01", "Connect Momo's brain", "Your Gemini key is stored encrypted on this device.")
                Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = Panel)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                        Text("Gemini API key", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        OutlinedTextField(
                            value = apiKey,
                            onValueChange = { apiKey = it; savedMessage = "" },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Paste your API key") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            shape = RoundedCornerShape(15.dp)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    if (apiKey.isNotBlank()) {
                                        onSaveKey(apiKey.trim())
                                        savedMessage = "API key securely saved on this phone."
                                    } else savedMessage = "API key cannot be blank."
                                },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF168E86)),
                                shape = RoundedCornerShape(14.dp)
                            ) { Text("Save key", fontWeight = FontWeight.Bold) }
                            OutlinedButton(
                                onClick = { apiKey = ""; onClearKey(); savedMessage = "Saved key cleared." },
                                shape = RoundedCornerShape(14.dp)
                            ) { Text("Clear") }
                        }
                        if (savedMessage.isNotBlank()) Text(savedMessage, color = Aqua, fontSize = 11.sp)
                        Text("Model: gemini-3.5-flash-lite", color = Aqua, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                SectionTitle("02", "Your people, on your phone", "Momo can use local contact names when you ask for a call or message.")
                Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = Panel)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(42.dp).clip(CircleShape).background(Color(0xFF1E5962)), contentAlignment = Alignment.Center) {
                                Text("♧", color = Aqua, fontSize = 23.sp)
                            }
                            Column(Modifier.weight(1f).padding(start = 11.dp)) {
                                Text(if (contactsPermissionGranted) "Contacts permission granted" else "Contacts not connected", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text(if (syncedContactCount > 0) "$syncedContactCount contacts indexed locally" else "Nothing is uploaded by contact sync", color = Muted, fontSize = 11.sp)
                            }
                        }
                        Button(
                            onClick = onSyncContacts,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF245B86)),
                            shape = RoundedCornerShape(14.dp)
                        ) { Text(if (contactsPermissionGranted) "Sync contacts on this phone" else "Allow & sync my contacts") }
                        Text(
                            "Privacy: Momo reads contacts only after you allow it. The full address book and phone numbers are not sent to Gemini; a few matching display names may be used as context for a contact-related request. The local index stays in app memory. Re-sync after adding or editing contacts.",
                            color = Muted, fontSize = 10.sp, lineHeight = 15.sp
                        )
                    }
                }

                SectionTitle("03", "Make Momo float", "Give Momo permission to stay beside your apps.")
                Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = Panel)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        PermissionLine("Display over other apps", overlayGranted, "Floating character and chat bubble")
                        OutlinedButton(onClick = onOpenOverlaySettings, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(13.dp)) {
                            Text(if (overlayGranted) "Manage overlay permission" else "Grant overlay permission")
                        }
                        PermissionLine("Accessibility service", accessibilityEnabled, "Read visible labels and perform approved actions")
                        OutlinedButton(onClick = onOpenAccessibilitySettings, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(13.dp)) {
                            Text(if (accessibilityEnabled) "Manage accessibility" else "Enable Momo screen control")
                        }
                    }
                }

                SectionTitle("04", "Talk to Momo", "Start Momo while the phone is unlocked, then use the floating controls.")
                Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF1B3049))) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        Text("“Hello Momo” wake phrase", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text(
                            "An experimental wake-phrase mode is available in the floating panel after Momo starts. It keeps the microphone active and shows Android's mic indicator/notification. Android may use an on-device recognizer or a remote provider depending on what the phone supports. Screen-off recognition may stop. It cannot power on a fully shut-down phone or unlock a secured lock screen.",
                            color = Muted, fontSize = 11.sp, lineHeight = 16.sp
                        )
                        Text("For reliable always-on hotword while screen is off, Android's selected system voice assistant and supported hotword hardware are needed.", color = Color(0xFFFFD68A), fontSize = 10.sp, lineHeight = 15.sp)
                    }
                }

                Button(
                    onClick = onStartAssistant,
                    modifier = Modifier.fillMaxWidth().height(58.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF19A397)),
                    shape = RoundedCornerShape(18.dp)
                ) { Text("✦  START MOMO FLOATING", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp) }

                Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF101E30))) {
                    Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text("Momo's toolkit", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(
                            "13 animated emotions • Bengali voice + spoken replies • Gemini task planning • visual screen analysis • accessibility actions • Instagram/WhatsApp guided workflows • contact-name lookup • approval before sending or account actions",
                            color = Muted, fontSize = 11.sp, lineHeight = 17.sp
                        )
                    }
                }
                Text(
                    "Privacy controls: tap Clear context in the floating panel to erase the current conversation. Turn Wake OFF to stop continuous phrase listening. Close Momo to stop its foreground service.",
                    color = Color(0xFF8293AA), fontSize = 10.sp, lineHeight = 15.sp,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                )
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun SectionTitle(number: String, title: String, subtitle: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(30.dp).clip(CircleShape).background(Color(0xFF245B68)), contentAlignment = Alignment.Center) {
            Text(number, color = Aqua, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text(subtitle, color = Muted, fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun StatusPill(text: String, tint: Color) {
    Box(Modifier.clip(RoundedCornerShape(50)).background(tint.copy(alpha = 0.14f)).padding(horizontal = 9.dp, vertical = 5.dp)) {
        Text(text, color = tint, fontSize = 8.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
private fun StatusTile(label: String, value: String, ready: Boolean, modifier: Modifier = Modifier) {
    Card(modifier = modifier, shape = RoundedCornerShape(17.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF14243A))) {
        Column(Modifier.padding(horizontal = 9.dp, vertical = 11.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, color = Muted, fontSize = 8.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(value, color = if (ready) Aqua else Color(0xFFFFD68A), fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
        }
    }
}

@Composable
private fun PermissionLine(title: String, granted: Boolean, subtitle: String) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(if (granted) Color(0xFF62DFAF) else Color(0xFFFFC46B)))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Text(subtitle, color = Muted, fontSize = 10.sp)
        }
        Text(if (granted) "READY" else "NEEDED", color = if (granted) Aqua else Color(0xFFFFD68A), fontSize = 9.sp, fontWeight = FontWeight.Bold)
    }
}
