package com.momo.assistant.overlay

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.momo.assistant.R
import com.momo.assistant.automation.ActionPlan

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
    val infinite = rememberInfiniteTransition(label = "momo-bob")

    val floatY by infinite.animateFloat(
        initialValue = 0f,
        targetValue = -4f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = 1300,
                easing = FastOutSlowInEasing
            ),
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

    Column(
        modifier = Modifier.width(280.dp),
        horizontalAlignment = Alignment.End
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
                .shadow(
                    elevation = 9.dp,
                    shape = RoundedCornerShape(20.dp)
                ),
            shape = RoundedCornerShape(20.dp),
            color = Color.White.copy(alpha = 0.94f),
            border = androidx.compose.foundation.BorderStroke(
                1.dp,
                Color.White
            )
        ) {
            Column(
                modifier = Modifier.padding(11.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "MOMO",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF1677C8)
                    )

                    Spacer(Modifier.width(7.dp))

                    Text(
                        text = when {
                            state.busy -> "Thinking..."
                            state.listening -> "Listening..."
                            else -> "Your AI assistant"
                        },
                        fontSize = 10.sp,
                        color = Color.Gray,
                        modifier = Modifier.weight(1f)
                    )

                    Text(
                        text = "×",
                        fontSize = 21.sp,
                        color = Color.Gray,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { onClose() }
                            .padding(horizontal = 5.dp)
                    )
                }

                Text(
                    text = state.message,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = Color(0xFF252A32),
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(15.dp))
                        .background(Color(0xFFF1F4F8))
                        .padding(start = 11.dp, end = 5.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BasicTextField(
                        value = state.input,
                        onValueChange = { state.input = it },
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 7.dp),
                        singleLine = true,
                        textStyle = TextStyle(
                            color = Color(0xFF20252D),
                            fontSize = 12.sp
                        ),
                        decorationBox = { innerTextField ->
                            Box {
                                if (state.input.isEmpty()) {
                                    Text(
                                        "Message Momo...",
                                        color = Color.Gray,
                                        fontSize = 12.sp
                                    )
                                }
                                innerTextField()
                            }
                        }
                    )

                    Text(
                        text = "➤",
                        fontSize = 18.sp,
                        color = Color.White,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF1685D5))
                            .clickable {
                                val message = state.input.trim()
                                if (message.isNotEmpty()) {
                                    onSend(message)
                                }
                            }
                            .wrapContentSize(Alignment.Center)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MiniButton(
                        text = if (state.listening) "Stop mic" else "Voice",
                        active = state.listening,
                        modifier = Modifier.weight(1f),
                        onClick = onMic
                    )

                    MiniButton(
                        text = if (state.wakePhraseEnabled) "Wake ON" else "Wake",
                        active = state.wakePhraseEnabled,
                        modifier = Modifier.weight(1f),
                        onClick = onToggleWakePhrase
                    )

                    MiniButton(
                        text = "Screen",
                        modifier = Modifier.weight(1f),
                        onClick = onAnalyzeScreen
                    )
                }

                if (state.pendingPlan != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MiniButton(
                            text = "Confirm",
                            active = true,
                            modifier = Modifier.weight(1f),
                            onClick = onConfirm
                        )

                        MiniButton(
                            text = "Cancel",
                            modifier = Modifier.weight(1f),
                            onClick = onCancel
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Text(
                        text = "Clear chat",
                        fontSize = 10.sp,
                        color = Color.Gray,
                        modifier = Modifier.clickable {
                            onClearContext()
                        }.padding(3.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(2.dp))

        Crossfade(
            targetState = avatarRes,
            animationSpec = tween(350),
            label = "momo-emotion"
        ) { res ->
            Image(
                painter = painterResource(res),
                contentDescription = "Momo floating assistant. Tap for voice, drag to move.",
                modifier = Modifier
                    .size(80.dp)
                    .graphicsLayer {
                        translationY = floatY
                    }
                    .pointerInput(Unit) {
                        detectDragGestures { change, drag ->
                            change.consume()
                            onDrag(drag.x, drag.y)
                        }
                    }
                    .clickable {
                        onMic()
                    },
                contentScale = ContentScale.Fit
            )
        }
    }
}

@Composable
private fun MiniButton(
    text: String,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    onClick: () -> Unit
) {
    Text(
        text = text,
        fontSize = 10.sp,
        fontWeight = FontWeight.Medium,
        color = if (active) Color.White else Color(0xFF46515F),
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (active) Color(0xFF1685D5)
                else Color(0xFFEAF0F6)
            )
            .clickable { onClick() }
            .padding(horizontal = 5.dp, vertical = 8.dp)
            .wrapContentHeight(Alignment.CenterVertically)
    )
}
