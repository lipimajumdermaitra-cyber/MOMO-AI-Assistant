package com.momo.assistant.overlay

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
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
        targetValue = -5f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = 1200,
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

    Box(
        modifier = Modifier
            .size(112.dp)
            .pointerInput(Unit) {
                detectDragGestures { change, drag ->
                    change.consume()
                    onDrag(drag.x, drag.y)
                }
            }
            .clickable {
                onMic()
            },
        contentAlignment = Alignment.Center
    ) {
        Crossfade(
            targetState = avatarRes,
            animationSpec = tween(380),
            label = "momo-emotion"
        ) { res ->
            Image(
                painter = painterResource(res),
                contentDescription = "Momo floating assistant. Tap for voice, drag to move.",
                modifier = Modifier
                    .size(100.dp)
                    .graphicsLayer {
                        translationY = floatY
                    },
                contentScale = ContentScale.Fit
            )
        }
    }
}
