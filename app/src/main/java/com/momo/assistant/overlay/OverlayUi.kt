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
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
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
import com.momo.assistant.state.ChatMessage
import com.momo.assistant.state.MessageRole
import com.momo.assistant.state.MessageStatus
import com.momo.assistant.state.OverlaySize
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val PanelBg = Color(0xEB0B1728)
private val PanelBorder = Color(0x5575E3D9)
private val UserBubble = Color(0xFF1A4B6E)
private val AssistantBubble = Color(0xFF14243A)
private val Aqua = Color(0xFF75E3D9)
private val ElectricBlue = Color(0xFF4FA8FF)
private val Violet = Color(0xFF8B6BFF)
private val ErrorRed = Color(0xFFFF7A7A)
private val MutedText = Color(0xFFA8B8CD)

object OverlayUiState {
    var assistantState by mutableStateOf(AssistantState.IDLE)
    var message by mutableStateOf("Hey! Ami Momo. Ki korte pari?")
    var emotion by mutableStateOf("happy")
    var input by mutableStateOf("")
    var busy by mutableStateOf(false)
    var listening by mutableStateOf(false)
    var speaking by mutableStateOf(false)
    var wakePhraseEnabled by mutableStateOf(false)
    var ttsEnabled by mutableStateOf(true)
    var reducedMotion by mutableStateOf(false)
    var panelExpanded by mutableStateOf(false)
    var characterSize by mutableStateOf(OverlaySize.NORMAL)
    var contactsCount by mutableStateOf(0)
    var isRunning by mutableStateOf(false)
    var pendingPlan by mutableStateOf<ActionPlan?>(null)
    val messages = mutableStateListOf<ChatMessage>()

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
    onCancelRequest: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleWakePhrase: () -> Unit,
    onAnalyzeScreen: () -> Unit,
    onClearContext: () -> Unit,
    onTogglePanel: () -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    onClose: () -> Unit,
    onDrag: (Float, Float) -> Unit,
    onDragEnd: () -> Unit = {}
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
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // On-demand compact dark chat & action panel (NOT shown permanently when idle!)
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
                onCancelRequest = onCancelRequest,
                onToggleMute = onToggleMute,
                onToggleWakePhrase = onToggleWakePhrase,
                onAnalyzeScreen = onAnalyzeScreen,
                onClearContext = onClearContext,
                onMinimize = onTogglePanel,
                onConfirm = onConfirm,
                onCancel = onCancel,
                onClose = onClose
            )
        }

        // Transparent floating character row (always clean, no black/white box behind Momo!)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            // Subtle floating pill chip to open/close chat on demand
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = when (activeState) {
                    AssistantState.LISTENING -> Color(0xCC0D4F54)
                    AssistantState.THINKING -> Color(0xCC2C2159)
                    AssistantState.SPEAKING -> Color(0xCC123E69)
                    AssistantState.ERROR -> Color(0xCC5A1E24)
                    else -> Color(0xB30B1728)
                },
                border = BorderStroke(
                    1.dp,
                    when (activeState) {
                        AssistantState.LISTENING -> Aqua
                        AssistantState.THINKING -> Violet
                        AssistantState.SPEAKING -> ElectricBlue
                        AssistantState.ERROR -> ErrorRed
                        else -> Color(0x6675E3D9)
                    }
                ),
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onTogglePanel() }
                    .semantics {
                        contentDescription = if (state.panelExpanded) "Minimize Momo chat panel" else "Open Momo chat panel"
                    }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(
                                when (activeState) {
                                    AssistantState.LISTENING -> Aqua
                                    AssistantState.THINKING -> Violet
                                    AssistantState.SPEAKING -> ElectricBlue
                                    AssistantState.ERROR -> ErrorRed
                                    else -> Color(0xFF62DFAF)
                                }
                            )
                    )
                    Text(
                        text = if (activeState.isActiveVoiceOrAi || activeState == AssistantState.ERROR) {
                            activeState.label
                        } else if (state.panelExpanded) {
                            "Hide"
                        } else {
                            "Chat"
                        },
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }

            // Transparent floating character sprite with AntiGem-style living AI pet physics & VFX
            MomoCharacterBadge(
                avatarRes = avatarRes,
                emotion = state.emotion,
                activeState = activeState,
                sizeDp = state.characterSize.sizeDp,
                reducedMotion = state.reducedMotion,
                onTap = onMic,
                onDrag = onDrag,
                onDragEnd = onDragEnd
            )
        }
    }
}

@Composable
private fun MomoCharacterBadge(
    avatarRes: Int,
    emotion: String,
    activeState: AssistantState,
    sizeDp: Float,
    reducedMotion: Boolean,
    onTap: () -> Unit,
    onDrag: (Float, Float) -> Unit,
    onDragEnd: () -> Unit
) {
    val petSim = remember { MomoLivingPetSim() }
    var frameTick by remember { mutableLongStateOf(0L) }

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
                        AssistantState.LISTENING -> 950
                        AssistantState.THINKING -> 1400
                        AssistantState.SPEAKING -> 520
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

    // Force snapshot read so transform updates every physics frame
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

    var isDragging by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .size((sizeDp + 24f).dp)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = {
                        isDragging = true
                        petSim.onDragStart()
                    },
                    onDragEnd = {
                        isDragging = false
                        petSim.onDragEnd()
                        onDragEnd()
                    },
                    onDragCancel = {
                        isDragging = false
                        petSim.onDragEnd()
                    },
                    onDrag = { change, drag ->
                        change.consume()
                        petSim.onDragDelta(drag.x, drag.y)
                        onDrag(drag.x, drag.y)
                    }
                )
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                if (!isDragging) {
                    petSim.onInteraction(withHop = true, spawnSparkles = true)
                    onTap()
                }
            }
            .semantics {
                contentDescription = "${activeState.contentDescription}. Tap for voice, drag to move."
            },
        contentAlignment = Alignment.Center
    ) {
        // Lightweight procedural Canvas VFX + living pet particle pool (zero black box)
        Canvas(modifier = Modifier.matchParentSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val baseR = size.minDimension * 0.39f
            when (activeState) {
                AssistantState.LISTENING -> {
                    val pulseR = baseR + phase * 10f
                    drawCircle(
                        color = Aqua.copy(alpha = 0.55f - phase * 0.25f),
                        radius = pulseR,
                        center = Offset(cx, cy),
                        style = Stroke(width = 3.5f)
                    )
                }
                AssistantState.THINKING -> {
                    val angle = phase * 2f * PI.toFloat()
                    for (i in 0 until 3) {
                        val a = angle + i * (2f * PI.toFloat() / 3f)
                        val px = cx + cos(a) * (baseR + 5f)
                        val py = cy + sin(a) * (baseR + 5f)
                        drawCircle(
                            color = Violet.copy(alpha = 0.85f),
                            radius = 4.5f,
                            center = Offset(px, py)
                        )
                    }
                }
                AssistantState.SPEAKING -> {
                    drawCircle(
                        color = ElectricBlue.copy(alpha = 0.45f),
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
                            color = ElectricBlue,
                            topLeft = Offset(startX + i * (barW + gap), bottomY - h),
                            size = Size(barW, h),
                            cornerRadius = CornerRadius(3f, 3f)
                        )
                    }
                }
                AssistantState.ERROR -> {
                    drawCircle(
                        color = ErrorRed.copy(alpha = 0.7f),
                        radius = baseR + 2f,
                        center = Offset(cx, cy),
                        style = Stroke(width = 3.5f, cap = StrokeCap.Round)
                    )
                }
                else -> Unit
            }

            // Pooled living-pet particles (hearts, sparkles, dizzy dots, sleep Zzzs)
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
                    PetParticleKind.DOT -> {
                        drawCircle(p.color.copy(alpha = alpha), radius = sz * 0.45f, center = Offset(px, py))
                    }
                }
            }
        }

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

@Composable
private fun MomoChatPanel(
    state: OverlayUiState,
    onSend: (String) -> Unit,
    onMic: () -> Unit,
    onStopSpeech: () -> Unit,
    onCancelRequest: () -> Unit,
    onToggleMute: () -> Unit,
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
        modifier = Modifier.width(292.dp),
        shape = RoundedCornerShape(22.dp),
        color = PanelBg,
        border = BorderStroke(1.dp, PanelBorder),
        shadowElevation = 10.dp
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Header
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "MOMO AI",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Aqua
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    text = state.assistantState.label,
                    fontSize = 10.sp,
                    color = MutedText,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "—",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = MutedText,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { onMinimize() }
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                        .semantics { contentDescription = "Minimize panel" }
                )
                Text(
                    text = "×",
                    fontSize = 19.sp,
                    color = MutedText,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { onClose() }
                        .padding(horizontal = 6.dp)
                        .semantics { contentDescription = "Stop and close Momo assistant" }
                )
            }

            // Scrollable chat messages or fallback status message
            if (state.messages.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(AssistantBubble)
                        .padding(10.dp)
                ) {
                    Text(
                        text = state.message,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = Color(0xFFE6EEF8)
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 60.dp, max = 180.dp),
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
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isUser) UserBubble else AssistantBubble)
                                    .padding(horizontal = 9.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = msg.text,
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.sp,
                                    color = if (msg.status == MessageStatus.FAILED) ErrorRed else Color(0xFFF0F6FC)
                                )
                                if (msg.status == MessageStatus.SENDING || msg.status == MessageStatus.CANCELLED) {
                                    Text(
                                        text = if (msg.status == MessageStatus.SENDING) "Sending…" else "Cancelled",
                                        fontSize = 9.sp,
                                        color = MutedText
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Action plan review card (only when confirmation required)
            state.pendingPlan?.let { plan ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF1E2D45))
                        .border(1.dp, Color(0x66FFD68A), RoundedCornerShape(12.dp))
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = "Review before confirming",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFFFD68A)
                    )
                    Text(
                        text = plan.shortSummary().take(420),
                        fontSize = 10.sp,
                        lineHeight = 14.sp,
                        color = Color(0xFFE4ECF5),
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MiniButton(text = "Confirm", active = true, modifier = Modifier.weight(1f), onClick = onConfirm)
                        MiniButton(text = "Cancel", modifier = Modifier.weight(1f), onClick = onCancel)
                    }
                }
            }

            // Composer
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF132236))
                    .border(1.dp, Color(0x3375E3D9), RoundedCornerShape(14.dp))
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
                    cursorBrush = SolidColor(Aqua),
                    textStyle = TextStyle(color = Color.White, fontSize = 12.sp),
                    decorationBox = { innerTextField ->
                        Box {
                            if (state.input.isEmpty()) {
                                Text("Message Momo…", color = MutedText, fontSize = 11.5.sp)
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
                            .background(Color(0xFFB3404A))
                            .clickable { onCancelRequest() }
                            .wrapContentSize(Alignment.Center)
                            .semantics { contentDescription = "Cancel current AI request" }
                    )
                } else {
                    Text(
                        text = "➤",
                        fontSize = 15.sp,
                        color = Color(0xFF08111F),
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Aqua)
                            .clickable {
                                val message = state.input.trim()
                                if (message.isNotEmpty()) onSend(message)
                            }
                            .wrapContentSize(Alignment.Center)
                            .semantics { contentDescription = "Send message" }
                    )
                }
            }

            // Quick action buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                MiniButton(
                    text = if (state.listening) "Stop" else "Voice",
                    active = state.listening,
                    modifier = Modifier.weight(1f),
                    onClick = onMic
                )
                MiniButton(
                    text = if (state.speaking) "Quiet" else if (state.ttsEnabled) "TTS ON" else "Muted",
                    active = state.speaking,
                    modifier = Modifier.weight(1f),
                    onClick = { if (state.speaking) onStopSpeech() else onToggleMute() }
                )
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

            // Footer utility line
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Tap Momo for voice • Drag to move",
                    fontSize = 9.sp,
                    color = Color(0xFF7D90A8)
                )
                Text(
                    text = "Clear chat",
                    fontSize = 9.5.sp,
                    color = MutedText,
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
        color = if (active) Color(0xFF08111F) else Color(0xFFDCE6F2),
        textAlign = TextAlign.Center,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(if (active) Aqua else Color(0xFF1A2D45))
            .clickable { onClick() }
            .padding(horizontal = 4.dp, vertical = 7.dp)
            .wrapContentHeight(Alignment.CenterVertically)
    )
}
