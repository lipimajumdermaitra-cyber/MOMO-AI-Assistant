package com.momo.assistant.overlay

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.gestures.detectDragGestures
import com.momo.assistant.R
import com.momo.assistant.automation.ActionPlan
import kotlin.math.roundToInt

object OverlayUiState {
    var message by mutableStateOf("Hey! Ami Momo. Ki korte pari?")
    var emotion by mutableStateOf("happy")
    var input by mutableStateOf("")
    var busy by mutableStateOf(false)
    var listening by mutableStateOf(false)
    var wakePhraseEnabled by mutableStateOf(false)
    var contactsCount by mutableStateOf(0)
    var pendingPlan by mutableStateOf<ActionPlan?>(null)
}

@Composable
fun MomoOverlayContent(
    state: OverlayUiState = OverlayUiState,
    onSend: (String) -> Unit,
    onMic: () -> Unit,
    onToggleWakePhrase: () -> Unit,
    onAnalyzeScreen: () -> Unit,
    onClearContext: () -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    onClose: () -> Unit,
    onDrag: (Float, Float) -> Unit
) {
    val context = LocalContext.current
    val infinite = rememberInfiniteTransition(label = "momo-bob")
    val floatY by infinite.animateFloat(
        initialValue = 0f,
        targetValue = -5f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "momo-float"
    )
    val avatarRes = when (state.emotion) {
        "thinking" -> R.drawable.momo_thinking
        "working" -> R.drawable.momo_work_thinking
        "deep_thinking" -> R.drawable.momo_work_deep_thinking
        "coding" -> R.drawable.momo_work_coding
        "recharging" -> R.drawable.momo_work_recharging
        "cheering" -> R.drawable.momo_cheering
        "wink" -> R.drawable.momo_wink
        "laughing" -> R.drawable.momo_laughing
        "sleepy" -> R.drawable.momo_sleepy
        "angry" -> R.drawable.momo_angry
        "crying" -> R.drawable.momo_crying
        "love" -> R.drawable.momo_love
        else -> R.drawable.momo_happy
    }

    Surface(
        modifier = Modifier.widthIn(max = 304.dp),
        color = Color.Transparent,
        shadowElevation = 12.dp,
        shape = RoundedCornerShape(24.dp)
    ) {
        Column(
            modifier = Modifier
                .background(Color(0xEE101B2D), RoundedCornerShape(24.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .pointerInput(Unit) {
                        detectDragGestures { change, drag ->
                            change.consume()
                            onDrag(drag.x, drag.y)
                        }
                    }
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("✦ MOMO AI", color = Color(0xFF8CEAE3), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Spacer(Modifier.weight(1f))
                Text(if (state.wakePhraseEnabled) "● WAKE ON" else "● READY", color = if (state.wakePhraseEnabled) Color(0xFFFFD68A) else Color(0xFF7DE5A5), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(8.dp))
                Text("✕", color = Color.White, modifier = Modifier.clickable { onClose() }.padding(4.dp))
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1D2A40)),
                shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomEnd = 18.dp, bottomStart = 5.dp)
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text(state.message, color = Color(0xFFF2F6FF), fontSize = 13.sp, lineHeight = 18.sp)
                    if (state.listening) {
                        Spacer(Modifier.height(7.dp))
                        Text("● Listening… bolo, ami shunchi", color = Color(0xFF8CEAE3), fontSize = 11.sp)
                    }
                }
            }

            val pending = state.pendingPlan
            if (pending != null) {
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF263650))) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Review before I do this", color = Color(0xFFFFD68A), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        Text(
                            pending.shortSummary().ifBlank { "No device actions." },
                            modifier = Modifier.heightIn(max = 170.dp).verticalScroll(rememberScrollState()),
                            color = Color.White,
                            fontSize = 11.sp,
                            lineHeight = 15.sp
                        )
                        Text("Review expires after 90 seconds. Any screen change cancels it.", color = Color(0xFFB7C5D8), fontSize = 9.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onConfirm,
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF147D76)),
                                modifier = Modifier.weight(1f)
                            ) { Text("Confirm", fontSize = 12.sp) }
                            OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) {
                                Text("Cancel", fontSize = 12.sp, color = Color.White)
                            }
                        }
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Crossfade(targetState = avatarRes, animationSpec = tween(380), label = "momo-emotion") { res ->
                    Image(
                        painter = painterResource(res),
                        contentDescription = "Momo assistant character",
                        modifier = Modifier
                            .size(94.dp)
                            .graphicsLayer { translationY = floatY },
                        contentScale = ContentScale.Fit
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = state.input,
                        onValueChange = { state.input = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("Ask Momo…", fontSize = 12.sp, color = Color(0xFF9AA8BC)) },
                        textStyle = MaterialTheme.typography.bodySmall.copy(color = Color.White),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send, keyboardType = KeyboardType.Text),
                        keyboardActions = KeyboardActions(onSend = {
                            val text = state.input.trim()
                            if (text.isNotEmpty()) onSend(text)
                        }),
                        shape = RoundedCornerShape(16.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            onClick = { onMic() },
                            enabled = !state.busy,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = if (state.listening) Color(0xFFB94343) else Color(0xFF245B86))
                        ) { Text(if (state.listening) "Stop" else "🎙 Voice", fontSize = 11.sp) }
                        Button(
                            onClick = {
                                val text = state.input.trim()
                                if (text.isNotEmpty()) onSend(text)
                            },
                            enabled = !state.busy && state.input.isNotBlank(),
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF147D76))
                        ) { Text(if (state.busy) "…" else "Send ➤", fontSize = 11.sp) }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onAnalyzeScreen, enabled = !state.busy) {
                        Text("◉ Screen", color = Color(0xFF8CEAE3), fontSize = 10.sp)
                    }
                    TextButton(onClick = onClearContext, enabled = !state.busy) {
                        Text("Clear", color = Color(0xFFB7C5D8), fontSize = 10.sp)
                    }
                    TextButton(onClick = onToggleWakePhrase, enabled = !state.busy) {
                        Text(if (state.wakePhraseEnabled) "Wake ON" else "Wake OFF", color = if (state.wakePhraseEnabled) Color(0xFFFFD68A) else Color(0xFFB7C5D8), fontSize = 10.sp)
                    }
                }
            }
            if (state.contactsCount > 0) {
                Text("♧ ${state.contactsCount} contacts indexed on this phone • local only", color = Color(0xFF8CEAE3), fontSize = 9.sp)
            }
            Text("Wake phrase uses the microphone continuously only when enabled. Android may suspend it while screen is off.", color = Color(0xFF8392A8), fontSize = 8.sp, lineHeight = 11.sp)
        }
    }
}
