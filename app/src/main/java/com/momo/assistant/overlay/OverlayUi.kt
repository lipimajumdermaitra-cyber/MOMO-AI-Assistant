package com.momo.assistant.overlay

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.momo.assistant.R
import com.momo.assistant.automation.ActionPlan
import com.momo.assistant.state.AssistantState
import com.momo.assistant.state.CharacterStyle
import com.momo.assistant.state.ChatMessage
import com.momo.assistant.state.MessageRole
import com.momo.assistant.state.MessageStatus
import com.momo.assistant.state.OverlaySize
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// Clean Red + White Professional Palette
private val PanelBg = Color(0xFAFFFFFF)
private val PanelBorder = Color(0x55D92332)
private val Crimson = Color(0xFFD92332)
private val CrimsonDark = Color(0xFFB91C28)
private val RoseSurface = Color(0xFFFFF4F5)
private val RoseTint = Color(0xFFFFE4E6)
private val TextDark = Color(0xFF18181B)
private val TextMuted = Color(0xFF6B7280)
private val ErrorRed = Color(0xFFDC2626)

object OverlayUiState {
    var assistantState by mutableStateOf(AssistantState.IDLE)
    var message by mutableStateOf("Hey! Ami MOMO. Bolo ki korte hobe?")
    var emotion by mutableStateOf("happy")
    var input by mutableStateOf("")
    var busy by mutableStateOf(false)
    var listening by mutableStateOf(false)
    var speaking by mutableStateOf(false)
    var speechPaused by mutableStateOf(false)
    var micLevel by mutableStateOf(0f)
    var voiceCallActive by mutableStateOf(false)
    var wakePhraseEnabled by mutableStateOf(false)
    var ttsEnabled by mutableStateOf(true)
    var reducedMotion by mutableStateOf(false)
    var panelExpanded by mutableStateOf(false)
    var characterSize by mutableStateOf(OverlaySize.NORMAL)
    var characterStyle by mutableStateOf(CharacterStyle.LIVING_PET)
    var contactsCount by mutableStateOf(0)
    var isRunning by mutableStateOf(false)
    var allTimeScreenAnalysis by mutableStateOf(true)
    var liveForegroundApp by mutableStateOf("")
    var liveScreenSummary by mutableStateOf("")
    var petDanceToken by mutableStateOf(0L)
    var petHopToken by mutableStateOf(0L)
    var petSpinToken by mutableStateOf(0L)
    var petWaveToken by mutableStateOf(0L)
    var petLoveToken by mutableStateOf(0L)
    var petNapToken by mutableStateOf(0L)
    var wallBounceToken by mutableStateOf(0L)
    var wallBounceImpact by mutableStateOf(0f)
    var wallBounceHorizontal by mutableStateOf(true)
    var pendingPlan by mutableStateOf<ActionPlan?>(null)
    val messages = mutableStateListOf<ChatMessage>()

    fun triggerPetDance() { petDanceToken++ }
    fun triggerPetHop() { petHopToken++ }
    fun triggerPetSpin() { petSpinToken++ }
    fun triggerPetWave() { petWaveToken++ }
    fun triggerPetLove() { petLoveToken++ }
    fun triggerPetNap() { petNapToken++ }
    fun triggerWallBounce(impactSpeed: Float, horizontal: Boolean) {
        wallBounceImpact = impactSpeed
        wallBounceHorizontal = horizontal
        wallBounceToken++
    }

    fun addMessage(role: MessageRole, text: String, status: MessageStatus = MessageStatus.COMPLETED): String {
        val msg = ChatMessage(role = role, text = text, status = status)
        messages.add(msg)
        while (messages.size > 40) messages.removeAt(0)
        return msg.id
    }

    fun updateMessage(id: String, text: String, status: MessageStatus) {
        val idx = messages.indexOfFirst { it.id == id }
        if (idx >= 0) {
            messages[idx] = messages[idx].copy(text = text, status = status)
        }
    }

    fun clearMessages() {
        messages.clear()
    }
}

@Composable
fun MomoOverlayContent(
    state: OverlayUiState = OverlayUiState,
    onSend: (String) -> Unit,
    onMic: () -> Unit,
    onStopSpeech: () -> Unit,
    onTogglePauseSpeech: () -> Unit = {},
    onCancelRequest: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleVoiceCall: () -> Unit = {},
    onToggleWakePhrase: () -> Unit,
    onAnalyzeScreen: () -> Unit,
    onClearContext: () -> Unit,
    onTogglePanel: () -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    onClose: () -> Unit,
    onDrag: (Float, Float) -> Unit,
    onDragEnd: () -> Unit = {},
    onFling: (Float, Float) -> Unit = { _, _ -> }
) {
    val showPanel = state.panelExpanded || state.pendingPlan != null
    val activeState = state.assistantState

    val avatarRes = when {
        activeState == AssistantState.LISTENING -> R.drawable.momo_wink
        activeState == AssistantState.THINKING -> R.drawable.momo_work_deep_thinking
        activeState == AssistantState.ERROR -> R.drawable.momo_crying
        else -> when (state.emotion) {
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
    }

    Column(
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        AnimatedVisibility(
            visible = showPanel,
            enter = fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.92f),
            exit = fadeOut(tween(140)) + scaleOut(tween(140), targetScale = 0.92f)
        ) {
            MomoChatPanel(
                state = state,
                onSend = onSend,
                onMic = onMic,
                onStopSpeech = onStopSpeech,
                onTogglePauseSpeech = onTogglePauseSpeech,
                onCancelRequest = onCancelRequest,
                onToggleMute = onToggleMute,
                onToggleVoiceCall = onToggleVoiceCall,
                onToggleWakePhrase = onToggleWakePhrase,
                onAnalyzeScreen = onAnalyzeScreen,
                onClearContext = onClearContext,
                onMinimize = onTogglePanel,
                onConfirm = onConfirm,
                onCancel = onCancel,
                onClose = onClose
            )
        }

        // Tiny live status pill ONLY while listening/thinking/speaking/error & panel is minimized
        if (!showPanel && (activeState.isActiveVoiceOrAi || activeState == AssistantState.ERROR)) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0xF5FFFFFF),
                border = BorderStroke(1.dp, if (activeState == AssistantState.ERROR) ErrorRed else Crimson),
                shadowElevation = 4.dp,
                modifier = Modifier
                    .width(210.dp)
                    .clickable { onTogglePanel() }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (activeState == AssistantState.ERROR) ErrorRed else Crimson)
                    )
                    Text(
                        text = state.message,
                        color = TextDark,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Pure transparent floating living pet (tap = voice, double-tap/long-press = chat, drag = move)
        MomoCharacterBadge(
            avatarRes = avatarRes,
            emotion = state.emotion,
            activeState = activeState,
            micLevel = state.micLevel,
            sizeDp = state.characterSize.sizeDp,
            characterStyle = state.characterStyle,
            reducedMotion = state.reducedMotion,
            petDanceToken = state.petDanceToken,
            petHopToken = state.petHopToken,
            petSpinToken = state.petSpinToken,
            petWaveToken = state.petWaveToken,
            petLoveToken = state.petLoveToken,
            petNapToken = state.petNapToken,
            wallBounceToken = state.wallBounceToken,
            wallBounceImpact = state.wallBounceImpact,
            wallBounceHorizontal = state.wallBounceHorizontal,
            onTap = onToggleVoiceCall,
            onOpenPanel = onTogglePanel,
            onDrag = onDrag,
            onDragEnd = onDragEnd,
            onFling = onFling
        )
    }
}

@Composable
private fun MomoCharacterBadge(
    avatarRes: Int,
    emotion: String,
    activeState: AssistantState,
    micLevel: Float,
    sizeDp: Float,
    characterStyle: CharacterStyle,
    reducedMotion: Boolean,
    petDanceToken: Long,
    petHopToken: Long,
    petSpinToken: Long,
    petWaveToken: Long,
    petLoveToken: Long,
    petNapToken: Long,
    wallBounceToken: Long,
    wallBounceImpact: Float,
    wallBounceHorizontal: Boolean,
    onTap: () -> Unit,
    onOpenPanel: () -> Unit,
    onDrag: (Float, Float) -> Unit,
    onDragEnd: () -> Unit,
    onFling: (Float, Float) -> Unit
) {
    val petSim = remember { MomoLivingPetSim() }
    val haptics = LocalHapticFeedback.current
    var frameTick by remember { mutableLongStateOf(0L) }

    LaunchedEffect(petDanceToken) { if (petDanceToken > 0L) petSim.celebrate() }
    LaunchedEffect(petHopToken) { if (petHopToken > 0L) petSim.onInteraction(withHop = true, spawnSparkles = true) }
    LaunchedEffect(petSpinToken) { if (petSpinToken > 0L) petSim.spin() }
    LaunchedEffect(petWaveToken) { if (petWaveToken > 0L) petSim.wave() }
    LaunchedEffect(petLoveToken) { if (petLoveToken > 0L) petSim.love() }
    LaunchedEffect(petNapToken) { if (petNapToken > 0L) petSim.nap() }
    LaunchedEffect(wallBounceToken) {
        if (wallBounceToken > 0L) petSim.onWallBounce(wallBounceImpact, wallBounceHorizontal)
    }

    LaunchedEffect(reducedMotion, activeState, emotion) {
        if (reducedMotion) {
            petSim.step(0.016f, activeState, emotion, reducedMotion = true)
            frameTick++
            return@LaunchedEffect
        }
        var lastNanos = 0L
        while (true) {
            withFrameNanos { nanos ->
                val dt = if (lastNanos == 0L) 0.016f else (nanos - lastNanos) / 1_000_000_000f
                lastNanos = nanos
                petSim.step(dt, activeState, emotion, reducedMotion = false)
                frameTick++
            }
        }
    }

    val shouldAnimate = !reducedMotion && (activeState == AssistantState.IDLE || activeState.isActiveVoiceOrAi)
    val infinite = if (shouldAnimate) rememberInfiniteTransition(label = "momo-vfx") else null

    val phase = if (infinite != null) {
        val value by infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = when (activeState) {
                        AssistantState.LISTENING -> 900
                        AssistantState.THINKING -> 1250
                        AssistantState.SPEAKING -> 500
                        else -> 2200
                    },
                    easing = if (activeState == AssistantState.THINKING) LinearEasing else FastOutSlowInEasing
                ),
                repeatMode = if (activeState == AssistantState.THINKING) RepeatMode.Restart else RepeatMode.Reverse
            ),
            label = "momo-phase"
        )
        value
    } else 0f

    @Suppress("UNUSED_VARIABLE") val tick = frameTick
    val effectiveAvatarRes = when {
        activeState == AssistantState.IDLE && petSim.sleeping -> R.drawable.momo_sleepy
        petSim.isDizzy && activeState == AssistantState.IDLE -> R.drawable.momo_crying
        else -> avatarRes
    }

    val sq = petSim.squash.v.coerceIn(-0.18f, 0.22f)
    val scaleX = 1f + sq
    val scaleY = 1f - sq * 0.85f
    val rotZ = petSim.tilt.v.coerceIn(-28f, 28f)
    val hopY = petSim.hopOffsetY

    Box(
        modifier = Modifier
            .size((sizeDp + 24f).dp)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = {
                        petSim.onInteraction(withHop = true, spawnSparkles = true)
                        onTap()
                    },
                    onDoubleTap = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        petSim.onInteraction(withHop = true, spawnSparkles = true)
                        onOpenPanel()
                    },
                    onLongPress = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        petSim.onInteraction(withHop = false, spawnSparkles = true)
                        onOpenPanel()
                    }
                )
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = {
                        petSim.onDragStart()
                    },
                    onDragEnd = {
                        val (vx, vy) = petSim.onDragEnd()
                        onDragEnd()
                        if (kotlin.math.hypot(vx, vy) > 220f) {
                            onFling(vx, vy)
                        }
                    },
                    onDragCancel = {
                        petSim.onDragEnd()
                    },
                    onDrag = { change, drag ->
                        change.consume()
                        petSim.onDragDelta(drag.x, drag.y, 0.016f)
                        onDrag(drag.x, drag.y)
                    }
                )
            }
            .semantics {
                contentDescription = "${activeState.contentDescription}. Tap for voice, double-tap or long-press for chat, drag to move."
            },
        contentAlignment = Alignment.Center
    ) {
        // Procedural Red + White VFX halos + living pet particle pool
        Canvas(modifier = Modifier.matchParentSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val baseR = size.minDimension * 0.39f
            when (activeState) {
                AssistantState.LISTENING -> {
                    val levelBoost = micLevel.coerceIn(0f, 1f) * 14f
                    val pulseR = baseR + phase * 8f + levelBoost
                    drawCircle(
                        color = Crimson.copy(alpha = 0.65f - phase * 0.22f),
                        radius = pulseR,
                        center = Offset(cx, cy),
                        style = Stroke(width = 4.2f)
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.7f),
                        radius = baseR + levelBoost * 0.5f,
                        center = Offset(cx, cy),
                        style = Stroke(width = 2f)
                    )
                }
                AssistantState.THINKING -> {
                    val angle = phase * 2f * PI.toFloat()
                    for (i in 0 until 3) {
                        val a = angle + i * (2f * PI.toFloat() / 3f)
                        val px = cx + cos(a) * (baseR + 5f)
                        val py = cy + sin(a) * (baseR + 5f)
                        drawCircle(
                            color = if (i % 2 == 0) Crimson else Color.White,
                            radius = 5f,
                            center = Offset(px, py)
                        )
                    }
                }
                AssistantState.SPEAKING -> {
                    drawCircle(
                        color = Crimson.copy(alpha = 0.50f),
                        radius = baseR + 2f + phase * 5f,
                        center = Offset(cx, cy),
                        style = Stroke(width = 3f)
                    )
                    val barCount = 5
                    val barW = 4.5f
                    val gap = 4.5f
                    val totalW = barCount * barW + (barCount - 1) * gap
                    val startX = cx - totalW / 2f
                    val bottomY = size.height - 6f
                    for (i in 0 until barCount) {
                        val wave = sin((phase * 2f * PI + i * 1.1).toFloat()).let { (it + 1f) / 2f }
                        val h = 6f + wave * 12f
                        drawRoundRect(
                            color = Crimson,
                            topLeft = Offset(startX + i * (barW + gap), bottomY - h),
                            size = Size(barW, h),
                            cornerRadius = CornerRadius(3f, 3f)
                        )
                    }
                }
                AssistantState.ERROR -> {
                    drawCircle(
                        color = ErrorRed.copy(alpha = 0.85f),
                        radius = baseR + 2f,
                        center = Offset(cx, cy),
                        style = Stroke(width = 4f, cap = StrokeCap.Round)
                    )
                }
                else -> Unit
            }

            // Pooled living-pet particles
            for (p in petSim.particles) {
                if (!p.alive) continue
                val life = (p.age / p.maxAge).coerceIn(0f, 1f)
                val alpha = (1f - life).coerceIn(0f, 1f)
                val px = cx + p.x
                val py = cy + p.y
                val sz = p.size * (0.7f + 0.5f * sin(life * PI.toFloat()))
                when (p.kind) {
                    PetParticleKind.HEART -> {
                        val path = Path().apply {
                            moveTo(px, py + sz * 0.45f)
                            cubicTo(px - sz, py - sz * 0.1f, px - sz * 0.55f, py - sz * 0.9f, px, py - sz * 0.35f)
                            cubicTo(px + sz * 0.55f, py - sz * 0.9f, px + sz, py - sz * 0.1f, px, py + sz * 0.45f)
                        }
                        drawPath(path, p.color.copy(alpha = alpha))
                    }
                    PetParticleKind.SPARKLE -> {
                        drawLine(p.color.copy(alpha = alpha), Offset(px - sz, py), Offset(px + sz, py), strokeWidth = 2.2f, cap = StrokeCap.Round)
                        drawLine(p.color.copy(alpha = alpha), Offset(px, py - sz), Offset(px, py + sz), strokeWidth = 2.2f, cap = StrokeCap.Round)
                    }
                    PetParticleKind.ZZZ -> {
                        val s = sz * 0.55f
                        drawLine(p.color.copy(alpha = alpha), Offset(px - s, py - s), Offset(px + s, py - s), strokeWidth = 2.2f, cap = StrokeCap.Round)
                        drawLine(p.color.copy(alpha = alpha), Offset(px + s, py - s), Offset(px - s, py + s), strokeWidth = 2.2f, cap = StrokeCap.Round)
                        drawLine(p.color.copy(alpha = alpha), Offset(px - s, py + s), Offset(px + s, py + s), strokeWidth = 2.2f, cap = StrokeCap.Round)
                    }
                    PetParticleKind.NOTE -> {
                        drawCircle(p.color.copy(alpha = alpha), radius = sz * 0.38f, center = Offset(px, py + sz * 0.3f))
                        drawLine(p.color.copy(alpha = alpha), Offset(px + sz * 0.32f, py + sz * 0.3f), Offset(px + sz * 0.32f, py - sz * 0.65f), strokeWidth = 2.2f, cap = StrokeCap.Round)
                        drawLine(p.color.copy(alpha = alpha), Offset(px + sz * 0.32f, py - sz * 0.65f), Offset(px + sz * 0.85f, py - sz * 0.45f), strokeWidth = 2.4f, cap = StrokeCap.Round)
                    }
                    PetParticleKind.DOT -> {
                        drawCircle(p.color.copy(alpha = alpha), radius = sz * 0.45f, center = Offset(px, py))
                    }
                }
            }
        }

        if (characterStyle == CharacterStyle.LIVING_PET) {
            Canvas(modifier = Modifier.matchParentSize()) {
                with(MomoVectorPetRenderer) {
                    drawMomoPet(
                        centerX = size.width / 2f,
                        centerY = size.height / 2f,
                        radius = size.minDimension * 0.31f,
                        time = petSim.time,
                        assistantState = activeState,
                        emotion = emotion,
                        sleeping = petSim.sleeping && activeState == AssistantState.IDLE,
                        dizzy = petSim.isDizzy && activeState == AssistantState.IDLE,
                        held = petSim.held,
                        hopOffsetY = hopY,
                        squash = petSim.squash.v,
                        tiltDeg = rotZ,
                        spinDeg = petSim.spinDeg,
                        antennaDeg = petSim.antenna.v,
                        legsDeg = petSim.legs.v,
                        waveAmount = petSim.waveAmount,
                        yawnAmount = petSim.yawnAmount,
                        reducedMotion = reducedMotion
                    )
                }
            }
        } else {
            Crossfade(
                targetState = effectiveAvatarRes,
                animationSpec = tween(if (reducedMotion) 0 else 280),
                label = "momo-emotion"
            ) { res ->
                Image(
                    painter = painterResource(res),
                    contentDescription = null,
                    modifier = Modifier
                        .size(sizeDp.dp)
                        .graphicsLayer {
                            translationY = hopY
                            rotationZ = rotZ
                            this.scaleX = scaleX
                            this.scaleY = scaleY
                        },
                    contentScale = ContentScale.Fit
                )
            }
        }
    }
}

@Composable
private fun MomoChatPanel(
    state: OverlayUiState,
    onSend: (String) -> Unit,
    onMic: () -> Unit,
    onStopSpeech: () -> Unit,
    onTogglePauseSpeech: () -> Unit,
    onCancelRequest: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleVoiceCall: () -> Unit,
    onToggleWakePhrase: () -> Unit,
    onAnalyzeScreen: () -> Unit,
    onClearContext: () -> Unit,
    onMinimize: () -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    onClose: () -> Unit
) {
    val listState = rememberLazyListState()
    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }

    Surface(
        modifier = Modifier.width(296.dp),
        shape = RoundedCornerShape(22.dp),
        color = PanelBg,
        border = BorderStroke(1.2.dp, PanelBorder),
        shadowElevation = 12.dp
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Header
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(Crimson)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "MOMO AI",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Crimson
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    text = state.assistantState.label,
                    fontSize = 10.sp,
                    color = TextMuted,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "—",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextMuted,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { onMinimize() }
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                        .semantics { contentDescription = "Minimize panel" }
                )
                Text(
                    text = "×",
                    fontSize = 19.sp,
                    color = TextMuted,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { onClose() }
                        .padding(horizontal = 6.dp)
                        .semantics { contentDescription = "Stop and close Momo assistant" }
                )
            }

            // Messages list (bounded so Confirm/Cancel & Composer ALWAYS remain visible!)
            if (state.messages.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(RoseSurface)
                        .padding(10.dp)
                ) {
                    Text(
                        text = state.message,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = TextDark
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp, max = 165.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(state.messages, key = { it.id }) { msg ->
                        val isUser = msg.role == MessageRole.USER
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth(0.88f)
                                    .clip(RoundedCornerShape(13.dp))
                                    .background(if (isUser) Crimson else RoseSurface)
                                    .border(
                                        width = if (isUser) 0.dp else 1.dp,
                                        color = if (isUser) Color.Transparent else Color(0xFFF3D7DA),
                                        shape = RoundedCornerShape(13.dp)
                                    )
                                    .padding(horizontal = 10.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = msg.text,
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.sp,
                                    color = when {
                                        isUser -> Color.White
                                        msg.status == MessageStatus.FAILED -> ErrorRed
                                        else -> TextDark
                                    }
                                )
                                if (msg.status == MessageStatus.SENDING || msg.status == MessageStatus.CANCELLED) {
                                    Text(
                                        text = if (msg.status == MessageStatus.SENDING) "Working…" else "Cancelled",
                                        fontSize = 9.sp,
                                        color = if (isUser) Color(0xFFFFE4E6) else TextMuted
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Sticky Action Plan Review Card
            state.pendingPlan?.let { plan ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(13.dp))
                        .background(Color(0xFFFFF1F2))
                        .border(1.dp, Crimson.copy(alpha = 0.45f), RoundedCornerShape(13.dp))
                        .padding(9.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Review & Confirm Action",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = CrimsonDark
                    )
                    Text(
                        text = plan.shortSummary().take(360),
                        fontSize = 10.sp,
                        lineHeight = 14.sp,
                        color = TextDark,
                        maxLines = 5,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MiniButton(text = "Confirm", active = true, modifier = Modifier.weight(1f), onClick = onConfirm)
                        MiniButton(
                            text = "Change",
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val firstStep = plan.steps.firstOrNull()
                                state.input = firstStep?.value?.ifBlank { firstStep.target } ?: plan.reply
                                onCancel()
                            }
                        )
                        MiniButton(text = "Cancel", modifier = Modifier.weight(1f), onClick = onCancel)
                    }
                }
            }

            // Composer
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFFF9FAFB))
                    .border(1.dp, Color(0xFFE5E7EB), RoundedCornerShape(14.dp))
                    .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BasicTextField(
                    value = state.input,
                    onValueChange = { state.input = it },
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 6.dp),
                    singleLine = true,
                    cursorBrush = SolidColor(Crimson),
                    textStyle = TextStyle(color = TextDark, fontSize = 12.sp),
                    decorationBox = { innerTextField ->
                        Box {
                            if (state.input.isEmpty()) {
                                Text("Command or message Momo…", color = TextMuted, fontSize = 11.5.sp)
                            }
                            innerTextField()
                        }
                    }
                )
                if (state.busy) {
                    Text(
                        text = "■",
                        fontSize = 13.sp,
                        color = Color.White,
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(CrimsonDark)
                            .clickable { onCancelRequest() }
                            .wrapContentSize(Alignment.Center)
                            .semantics { contentDescription = "Cancel current AI request" }
                    )
                } else {
                    Text(
                        text = "➤",
                        fontSize = 15.sp,
                        color = Color.White,
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Crimson)
                            .clickable {
                                val message = state.input.trim()
                                if (message.isNotEmpty()) onSend(message)
                            }
                            .wrapContentSize(Alignment.Center)
                            .semantics { contentDescription = "Send message" }
                    )
                }
            }

            // Quick controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                MiniButton(
                    text = if (state.voiceCallActive) "End Call" else "Call",
                    active = state.voiceCallActive,
                    modifier = Modifier.weight(1f),
                    onClick = onToggleVoiceCall
                )
                MiniButton(
                    text = if (state.speaking) "Quiet" else if (state.ttsEnabled) "TTS" else "Mute",
                    active = state.speaking,
                    modifier = Modifier.weight(1f),
                    onClick = { if (state.speaking) onStopSpeech() else onToggleMute() }
                )
                if (state.speaking) {
                    MiniButton(
                        text = if (state.speechPaused) "Resume" else "Pause",
                        active = state.speechPaused,
                        modifier = Modifier.weight(1f),
                        onClick = onTogglePauseSpeech
                    )
                }
                MiniButton(
                    text = "Screen",
                    modifier = Modifier.weight(1f),
                    onClick = onAnalyzeScreen
                )
                MiniButton(
                    text = if (state.wakePhraseEnabled) "Wake*" else "Wake",
                    active = state.wakePhraseEnabled,
                    modifier = Modifier.weight(1f),
                    onClick = onToggleWakePhrase
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Tap = live call • Hold/2x tap = chat • Drag = move",
                    fontSize = 8.5.sp,
                    color = TextMuted
                )
                Text(
                    text = "Clear chat",
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Crimson,
                    modifier = Modifier
                        .clickable { onClearContext() }
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }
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
        fontWeight = FontWeight.SemiBold,
        color = if (active) Color.White else TextDark,
        textAlign = TextAlign.Center,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(if (active) Crimson else RoseTint)
            .clickable { onClick() }
            .padding(horizontal = 4.dp, vertical = 7.dp)
            .wrapContentHeight(Alignment.CenterVertically)
    )
}
