package com.momo.assistant.overlay

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import com.momo.assistant.state.AssistantState
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * AntiGem-style procedural living vector pet renderer for MOMO.
 * Renders crisp, DPI-independent vector art with springy sprout antenna, dangling feet,
 * natural eye blinking, gaze tracking, animated speaking mouth, wave & yawn expressions.
 */
object MomoVectorPetRenderer {
    private val BodyTop = Color(0xFFFFFFFF)
    private val BodyMid = Color(0xFFFFF3E4)
    private val BodyBottom = Color(0xFFF6D9B2)
    private val Outline = Color(0xFF6B3412)
    private val PleatColor = Color(0xFFD59B62)
    private val EyeColor = Color(0xFF28150A)
    private val BlushColor = Color(0xFFFF7A8A)
    private val MouthInside = Color(0xFF9E1F2E)
    private val TongueColor = Color(0xFFFF6B7A)
    private val SproutLeaf = Color(0xFF4CD486)
    private val SproutStem = Color(0xFF2B8A56)
    private val ScarfRed = Color(0xFFD92332)

    fun DrawScope.drawMomoPet(
        centerX: Float,
        centerY: Float,
        radius: Float,
        time: Float,
        assistantState: AssistantState,
        emotion: String,
        sleeping: Boolean,
        dizzy: Boolean,
        held: Boolean,
        hopOffsetY: Float,
        squash: Float,
        tiltDeg: Float,
        spinDeg: Float,
        antennaDeg: Float,
        legsDeg: Float,
        waveAmount: Float,
        yawnAmount: Float,
        reducedMotion: Boolean
    ) {
        val r = radius
        val strokeW = (r * 0.085f).coerceAtLeast(2.2f)
        val sx = 1f + squash.coerceIn(-0.18f, 0.22f)
        val sy = 1f - squash.coerceIn(-0.18f, 0.22f) * 0.85f

        val blinkCycle = time % 3.8f
        val isBlinking = !reducedMotion && !sleeping && !dizzy && yawnAmount < 0.1f && blinkCycle in 3.62f..3.78f

        val lookX = if (reducedMotion || sleeping) 0f else when (assistantState) {
            AssistantState.THINKING -> 0.16f
            AssistantState.LISTENING -> 0f
            else -> sin(time * 0.7f) * 0.11f
        }
        val lookY = if (reducedMotion || sleeping) 0f else when (assistantState) {
            AssistantState.THINKING -> -0.18f
            else -> cos(time * 0.5f) * 0.06f
        }

        val footSwing = if (reducedMotion || sleeping) 0f else when {
            held -> sin(time * 16f) * r * 0.09f
            hopOffsetY < -2f -> -r * 0.06f
            else -> sin(time * 3.2f) * r * 0.03f
        }

        // Ground shadow (shrinks during hops)
        val shadowScale = (1f + hopOffsetY / (r * 3f)).coerceIn(0.45f, 1f)
        drawOval(
            color = Color(0x30000000),
            topLeft = Offset(centerX - r * 0.72f * shadowScale, centerY + r * 0.82f),
            size = Size(r * 1.44f * shadowScale, r * 0.24f * shadowScale)
        )

        withTransform({
            translate(centerX, centerY + hopOffsetY)
            rotate(tiltDeg + spinDeg, pivot = Offset.Zero)
            scale(sx, sy, pivot = Offset.Zero)
        }) {
            // 1) Bouncing/dangling feet driven by legs spring
            withTransform({
                rotate(legsDeg * 0.65f, pivot = Offset(0f, r * 0.55f))
            }) {
                val footW = r * 0.30f
                val footH = r * 0.20f
                val footY = r * 0.68f
                drawFoot(Offset(-r * 0.34f, footY + footSwing), footW, footH, strokeW)
                drawFoot(Offset(r * 0.34f, footY - footSwing), footW, footH, strokeW)
            }

            // 2) Springy AI Sprout Antenna (lags behind motion like AntiGem's pet antenna!)
            withTransform({
                rotate(antennaDeg, pivot = Offset(0f, -r * 0.84f))
            }) {
                drawLine(
                    color = SproutStem,
                    start = Offset(0f, -r * 0.84f),
                    end = Offset(0f, -r * 1.09f),
                    strokeWidth = strokeW * 0.78f,
                    cap = StrokeCap.Round
                )
                drawLeaf(Offset(0f, -r * 1.06f), -r * 0.24f, -r * 0.15f, strokeW * 0.55f)
                drawLeaf(Offset(0f, -r * 1.06f), r * 0.24f, -r * 0.15f, strokeW * 0.55f)
            }

            // 3) Dumpling body silhouette
            val bodyPath = Path().apply {
                moveTo(0f, -r * 0.88f)
                cubicTo(r * 0.16f, -r * 0.62f, r * 0.76f, -r * 0.44f, r * 0.90f, r * 0.08f)
                cubicTo(r * 0.98f, r * 0.50f, r * 0.68f, r * 0.78f, 0f, r * 0.78f)
                cubicTo(-r * 0.68f, r * 0.78f, -r * 0.98f, r * 0.50f, -r * 0.90f, r * 0.08f)
                cubicTo(-r * 0.76f, -r * 0.44f, -r * 0.16f, -r * 0.62f, 0f, -r * 0.88f)
                close()
            }
            drawPath(
                path = bodyPath,
                brush = Brush.verticalGradient(
                    colors = listOf(BodyTop, BodyMid, BodyBottom),
                    startY = -r * 0.88f,
                    endY = r * 0.78f
                )
            )
            drawPath(
                path = bodyPath,
                color = Outline,
                style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            // 4) Dumpling pleats
            val pleatStroke = Stroke(width = strokeW * 0.55f, cap = StrokeCap.Round)
            drawPath(
                Path().apply {
                    moveTo(0f, -r * 0.76f)
                    quadraticTo(-r * 0.14f, -r * 0.52f, -r * 0.24f, -r * 0.42f)
                    moveTo(0f, -r * 0.76f)
                    lineTo(0f, -r * 0.38f)
                    moveTo(0f, -r * 0.76f)
                    quadraticTo(r * 0.14f, -r * 0.52f, r * 0.24f, -r * 0.42f)
                },
                color = PleatColor,
                style = pleatStroke
            )

            // Subtle signature Red-White AI scarf/collar accent at bottom chin
            drawRoundRect(
                color = ScarfRed,
                topLeft = Offset(-r * 0.38f, r * 0.52f),
                size = Size(r * 0.76f, r * 0.12f),
                cornerRadius = CornerRadius(r * 0.06f, r * 0.06f)
            )
            drawCircle(
                color = Color.White,
                radius = r * 0.065f,
                center = Offset(0f, r * 0.58f)
            )

            // 5) Rosy cheeks
            drawOval(
                color = BlushColor.copy(alpha = 0.58f),
                topLeft = Offset(-r * 0.64f, r * 0.18f),
                size = Size(r * 0.26f, r * 0.14f)
            )
            drawOval(
                color = BlushColor.copy(alpha = 0.58f),
                topLeft = Offset(r * 0.38f, r * 0.18f),
                size = Size(r * 0.26f, r * 0.14f)
            )

            // 6) Eyes
            val eyeY = r * 0.05f
            val eyeDX = r * 0.34f
            val eyeR = r * 0.15f
            val isHappyArc = emotion in setOf("cheering", "laughing", "love") &&
                assistantState != AssistantState.ERROR && !sleeping && !dizzy
            val isAngry = (assistantState == AssistantState.ERROR || emotion == "angry") && !sleeping

            when {
                sleeping || yawnAmount > 0.25f -> {
                    drawClosedEye(Offset(-eyeDX, eyeY), eyeR, strokeW * 0.8f, smileDown = true)
                    drawClosedEye(Offset(eyeDX, eyeY), eyeR, strokeW * 0.8f, smileDown = true)
                }
                dizzy -> {
                    drawDizzyEye(Offset(-eyeDX, eyeY), eyeR * 0.85f, strokeW * 0.75f)
                    drawDizzyEye(Offset(eyeDX, eyeY), eyeR * 0.85f, strokeW * 0.75f)
                }
                isBlinking -> {
                    drawClosedEye(Offset(-eyeDX, eyeY), eyeR, strokeW * 0.8f, smileDown = false)
                    drawClosedEye(Offset(eyeDX, eyeY), eyeR, strokeW * 0.8f, smileDown = false)
                }
                isHappyArc -> {
                    drawClosedEye(Offset(-eyeDX, eyeY), eyeR, strokeW * 0.85f, smileDown = false)
                    drawClosedEye(Offset(eyeDX, eyeY), eyeR, strokeW * 0.85f, smileDown = false)
                }
                emotion == "wink" || assistantState == AssistantState.LISTENING -> {
                    drawOpenEye(Offset(-eyeDX, eyeY), eyeR, lookX, lookY)
                    if (emotion == "wink" && assistantState != AssistantState.LISTENING) {
                        drawClosedEye(Offset(eyeDX, eyeY), eyeR, strokeW * 0.8f, smileDown = false)
                    } else {
                        drawOpenEye(Offset(eyeDX, eyeY), eyeR * 1.08f, lookX, lookY)
                    }
                }
                else -> {
                    drawOpenEye(Offset(-eyeDX, eyeY), eyeR, lookX, lookY)
                    drawOpenEye(Offset(eyeDX, eyeY), eyeR, lookX, lookY)
                }
            }

            if (isAngry) {
                drawLine(Outline, Offset(-eyeDX - eyeR, eyeY - eyeR * 1.45f), Offset(-eyeDX + eyeR * 0.7f, eyeY - eyeR * 1.05f), strokeW * 0.7f, StrokeCap.Round)
                drawLine(Outline, Offset(eyeDX + eyeR, eyeY - eyeR * 1.45f), Offset(eyeDX - eyeR * 0.7f, eyeY - eyeR * 1.05f), strokeW * 0.7f, StrokeCap.Round)
            } else if (assistantState == AssistantState.THINKING) {
                drawLine(Outline, Offset(-eyeDX - eyeR * 0.7f, eyeY - eyeR * 1.35f), Offset(-eyeDX + eyeR * 0.7f, eyeY - eyeR * 1.45f), strokeW * 0.55f, StrokeCap.Round)
                drawLine(Outline, Offset(eyeDX - eyeR * 0.7f, eyeY - eyeR * 1.55f), Offset(eyeDX + eyeR * 0.7f, eyeY - eyeR * 1.35f), strokeW * 0.55f, StrokeCap.Round)
            }

            // 7) Mouth (animated speaking, yawn, or expression)
            val mouthY = r * 0.25f
            val mouthStroke = Stroke(width = strokeW * 0.75f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            when {
                assistantState == AssistantState.SPEAKING -> {
                    val talkOpen = if (reducedMotion) 0.55f else (abs(sin(time * 14f)) * 0.72f + 0.25f)
                    val mw = r * 0.24f
                    val mh = r * 0.22f * talkOpen
                    drawOval(MouthInside, Offset(-mw * 0.5f, mouthY - mh * 0.3f), Size(mw, mh.coerceAtLeast(strokeW)))
                    drawOval(Outline, Offset(-mw * 0.5f, mouthY - mh * 0.3f), Size(mw, mh.coerceAtLeast(strokeW)), style = mouthStroke)
                }
                yawnAmount > 0.1f -> {
                    val yr = r * (0.08f + 0.10f * yawnAmount)
                    drawCircle(MouthInside, radius = yr, center = Offset(0f, mouthY + r * 0.05f))
                    drawCircle(Outline, radius = yr, center = Offset(0f, mouthY + r * 0.05f), style = mouthStroke)
                }
                sleeping -> {
                    drawCircle(Outline, radius = r * 0.055f, center = Offset(0f, mouthY + r * 0.04f), style = mouthStroke)
                }
                isAngry || emotion == "crying" -> {
                    drawPath(
                        Path().apply {
                            moveTo(-r * 0.14f, mouthY + r * 0.10f)
                            quadraticTo(0f, mouthY - r * 0.05f, r * 0.14f, mouthY + r * 0.10f)
                        },
                        color = Outline,
                        style = mouthStroke
                    )
                }
                assistantState == AssistantState.THINKING -> {
                    drawLine(Outline, Offset(-r * 0.10f, mouthY + r * 0.04f), Offset(r * 0.10f, mouthY + r * 0.01f), strokeW * 0.7f, StrokeCap.Round)
                }
                isHappyArc -> {
                    val openSmile = Path().apply {
                        moveTo(-r * 0.18f, mouthY)
                        lineTo(r * 0.18f, mouthY)
                        quadraticTo(0f, mouthY + r * 0.28f, -r * 0.18f, mouthY)
                        close()
                    }
                    drawPath(openSmile, MouthInside)
                    drawOval(TongueColor, Offset(-r * 0.09f, mouthY + r * 0.08f), Size(r * 0.18f, r * 0.09f))
                    drawPath(openSmile, Outline, style = mouthStroke)
                }
                else -> {
                    drawPath(
                        Path().apply {
                            moveTo(-r * 0.14f, mouthY)
                            quadraticTo(-r * 0.07f, mouthY + r * 0.11f, 0f, mouthY + r * 0.02f)
                            quadraticTo(r * 0.07f, mouthY + r * 0.11f, r * 0.14f, mouthY)
                        },
                        color = Outline,
                        style = mouthStroke
                    )
                }
            }

            // 8) Cute hands (wave smoothly during wave trick, dance, or speech)
            val rightWave = when {
                reducedMotion -> 0f
                waveAmount > 0.01f -> -r * 0.34f * waveAmount - sin(time * 14f) * r * 0.10f * waveAmount
                assistantState == AssistantState.SPEAKING -> sin(time * 10f) * r * 0.12f
                else -> 0f
            }
            val leftWave = if (!reducedMotion && assistantState == AssistantState.SPEAKING) -sin(time * 10f) * r * 0.06f else 0f
            drawHand(Offset(-r * 0.56f, r * 0.42f + leftWave), r * 0.17f, strokeW)
            drawHand(Offset(r * 0.56f, r * 0.42f + rightWave), r * 0.17f, strokeW)

            // 9) Expressive Emotion VFX Overlays
            if (!reducedMotion && !sleeping) {
                val emo = emotion.lowercase()
                when {
                    assistantState == AssistantState.THINKING || emo.contains("think") || emo.contains("work") -> {
                        for (i in 0..2) {
                            val angle = time * 3.4f + i * 2.09f
                            val dotX = cos(angle) * r * 0.92f
                            val dotY = -r * 0.55f + sin(angle) * r * 0.22f
                            drawCircle(
                                color = Color(0xFF42E8D8).copy(alpha = 0.85f),
                                radius = r * 0.065f,
                                center = Offset(dotX, dotY)
                            )
                        }
                    }
                    emo.contains("angry") -> {
                        val puff = (sin(time * 7f) + 1f) * 0.5f
                        drawCircle(
                            color = Color(0xFFFF6B7A).copy(alpha = 0.55f + puff * 0.35f),
                            radius = r * (0.09f + puff * 0.04f),
                            center = Offset(r * 0.68f, -r * 0.48f - puff * r * 0.10f)
                        )
                    }
                    emo.contains("cry") || emo.contains("sad") -> {
                        val dropY = (time * 1.4f % 1f) * r * 0.24f
                        drawCircle(
                            color = Color(0xFF60A5FA).copy(alpha = 0.85f),
                            radius = r * 0.055f,
                            center = Offset(-r * 0.34f, r * 0.20f + dropY)
                        )
                    }
                    emo.contains("cheer") || emo.contains("love") || emo.contains("happy") -> {
                        val pulse = (sin(time * 5f) + 1f) * 0.5f
                        drawCircle(
                            color = Color(0xFFFFD166).copy(alpha = 0.55f + pulse * 0.35f),
                            radius = r * 0.06f,
                            center = Offset(-r * 0.78f, -r * 0.32f - pulse * r * 0.08f)
                        )
                        drawCircle(
                            color = Color(0xFFFF6B8B).copy(alpha = 0.55f + pulse * 0.35f),
                            radius = r * 0.06f,
                            center = Offset(r * 0.78f, -r * 0.28f - pulse * r * 0.08f)
                        )
                    }
                }
            }
        }
    }

    private fun DrawScope.drawOpenEye(center: Offset, radius: Float, lookX: Float, lookY: Float) {
        drawCircle(color = EyeColor, radius = radius, center = center)
        drawCircle(
            color = Color.White,
            radius = radius * 0.34f,
            center = Offset(center.x - radius * 0.28f + lookX * radius, center.y - radius * 0.28f + lookY * radius)
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.72f),
            radius = radius * 0.16f,
            center = Offset(center.x + radius * 0.25f + lookX * radius, center.y + radius * 0.28f + lookY * radius)
        )
    }

    private fun DrawScope.drawClosedEye(center: Offset, radius: Float, strokeW: Float, smileDown: Boolean) {
        val dir = if (smileDown) 1f else -1f
        drawPath(
            Path().apply {
                moveTo(center.x - radius, center.y)
                quadraticTo(center.x, center.y + dir * radius * 0.85f, center.x + radius, center.y)
            },
            color = Outline,
            style = Stroke(width = strokeW, cap = StrokeCap.Round)
        )
    }

    private fun DrawScope.drawDizzyEye(center: Offset, radius: Float, strokeW: Float) {
        drawLine(Outline, Offset(center.x - radius, center.y - radius), Offset(center.x + radius, center.y + radius), strokeW, StrokeCap.Round)
        drawLine(Outline, Offset(center.x + radius, center.y - radius), Offset(center.x - radius, center.y + radius), strokeW, StrokeCap.Round)
    }

    private fun DrawScope.drawFoot(center: Offset, w: Float, h: Float, strokeW: Float) {
        val topLeft = Offset(center.x - w / 2f, center.y - h / 2f)
        drawRoundRect(BodyBottom, topLeft, Size(w, h), CornerRadius(h / 2f, h / 2f))
        drawRoundRect(Outline, topLeft, Size(w, h), CornerRadius(h / 2f, h / 2f), style = Stroke(width = strokeW * 0.85f))
    }

    private fun DrawScope.drawHand(center: Offset, radius: Float, strokeW: Float) {
        drawCircle(BodyMid, radius = radius, center = center)
        drawCircle(Outline, radius = radius, center = center, style = Stroke(width = strokeW * 0.85f))
    }

    private fun DrawScope.drawLeaf(stemTip: Offset, dx: Float, dy: Float, strokeW: Float) {
        val leaf = Path().apply {
            moveTo(stemTip.x, stemTip.y)
            quadraticTo(stemTip.x + dx * 0.6f, stemTip.y + dy * 1.4f, stemTip.x + dx, stemTip.y + dy * 0.5f)
            quadraticTo(stemTip.x + dx * 0.4f, stemTip.y + dy * 0.1f, stemTip.x, stemTip.y)
            close()
        }
        drawPath(leaf, SproutLeaf)
        drawPath(leaf, Outline, style = Stroke(width = strokeW, join = StrokeJoin.Round))
    }
}
