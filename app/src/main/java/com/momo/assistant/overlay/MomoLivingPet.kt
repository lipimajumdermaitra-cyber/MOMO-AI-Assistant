package com.momo.assistant.overlay

import androidx.compose.ui.graphics.Color
import com.momo.assistant.state.AssistantState
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Damped harmonic spring (semi-implicit Euler) for living-pet squash, tilt, sprout & feet physics. */
class Spring1 {
    var v: Float = 0f
    var vel: Float = 0f
    private var target: Float = 0f

    fun step(target: Float, stiffness: Float, damping: Float, dt: Float) {
        this.target = target
        vel += (stiffness * (target - v) - damping * vel) * dt
        v += vel * dt
    }

    fun impulse(dv: Float) {
        vel += dv
    }

    fun settled(eps: Float): Boolean = abs(vel) < eps * 4f && abs(v - target) < eps

    fun reset() {
        v = 0f
        vel = 0f
        target = 0f
    }
}

enum class PetParticleKind { HEART, SPARKLE, ZZZ, DOT, NOTE }

/** Zero-allocation pooled particle entry for MOMO's living pet reactions. */
class PetParticle {
    var alive: Boolean = false
    var kind: PetParticleKind = PetParticleKind.SPARKLE
    var x: Float = 0f
    var y: Float = 0f
    var vx: Float = 0f
    var vy: Float = 0f
    var age: Float = 0f
    var maxAge: Float = 1f
    var size: Float = 6f
    var color: Color = Color.White
}

enum class PetTrick { NONE, HOP, WIGGLE, DANCE, WAVE, YAWN, SPIN, LOVE }

/**
 * AntiGem-inspired living AI pet simulation for MOMO.
 * Drives damped springs for squash-and-stretch, drag tilt, springy sprout antenna lag,
 * leg swing, gravity hop, shake-to-dizzy, autonomous micro-tricks (hop/wiggle/wave/yawn),
 * auto-nap with rising Zzzs, and pooled heart/sparkle/note particles.
 */
class MomoLivingPetSim {
    companion object {
        const val MAX_PARTICLES = 20
        const val SLEEP_AFTER_SECONDS = 55f
        const val TRICK_MIN_DELAY = 14f
        const val TRICK_MAX_DELAY = 28f
    }

    val squash = Spring1() // >0 flatter/wider, <0 thinner/taller
    val tilt = Spring1() // body lean degrees
    val antenna = Spring1() // sprout/leaf spring lag degrees
    val legs = Spring1() // dangling feet swing degrees
    val particles = Array(MAX_PARTICLES) { PetParticle() }

    var time: Float = 0f
        private set
    var hopOffsetY: Float = 0f // negative = up
        private set
    private var hopVel: Float = 0f

    var held: Boolean = false
        private set
    var sleeping: Boolean = false
        private set
    var dizzyUntil: Float = 0f
        private set
    var activeTrick: PetTrick = PetTrick.NONE
        private set
    var spinDeg: Float = 0f
        private set
    var waveAmount: Float = 0f
        private set
    var yawnAmount: Float = 0f
        private set
    private var trickTime: Float = 0f
    private var trickDuration: Float = 0f

    private var lastInteraction: Float = 0f
    private var nextTrickAt: Float = 10f
    private var nextZzzAt: Float = 0f
    var dragVx: Float = 0f
        private set
    var dragVy: Float = 0f
        private set
    private var shakeFlips: Float = 0f
    private var lastDragSign: Int = 0
    private var lastEmotion: String = "happy"
    private var lastState: AssistantState = AssistantState.IDLE

    val isDizzy: Boolean get() = time < dizzyUntil

    fun onInteraction(withHop: Boolean = false, spawnSparkles: Boolean = false) {
        val wasSleeping = sleeping
        sleeping = false
        yawnAmount = 0f
        lastInteraction = time
        nextTrickAt = time + randRange(TRICK_MIN_DELAY, TRICK_MAX_DELAY)
        if (wasSleeping || withHop) {
            hop(210f)
            squash.impulse(-3.2f)
            antenna.impulse(280f)
        }
        if (wasSleeping || spawnSparkles) {
            spawnBurst(PetParticleKind.SPARKLE, count = 4, color = Color(0xFFD92332))
        }
    }

    fun onDragStart() {
        held = true
        dragVx = 0f
        dragVy = 0f
        onInteraction(withHop = false, spawnSparkles = false)
        squash.impulse(-2.0f)
        antenna.impulse(-160f)
    }

    fun onDragDelta(dx: Float, dy: Float, dt: Float = 0.016f) {
        val safeDt = dt.coerceIn(0.004f, 0.05f)
        dragVx = dragVx * 0.55f + (dx / safeDt) * 0.45f
        dragVy = dragVy * 0.55f + (dy / safeDt) * 0.45f
        val sign = when {
            dx > 7f -> 1
            dx < -7f -> -1
            else -> 0
        }
        if (sign != 0 && sign != lastDragSign) {
            if (lastDragSign != 0) shakeFlips += 1f
            lastDragSign = sign
        }
        if (shakeFlips >= 4.2f) {
            dizzyUntil = time + 2.5f
            shakeFlips = 0f
            squash.impulse(3.6f)
            antenna.impulse(420f)
            spawnBurst(PetParticleKind.DOT, count = 5, color = Color(0xFFF59E0B))
        }
    }

    fun onDragEnd(): Pair<Float, Float> {
        held = false
        lastDragSign = 0
        lastInteraction = time
        squash.impulse(2.6f)
        antenna.impulse(-dragVx * 0.12f)
        val throwVx = dragVx.coerceIn(-2600f, 2600f)
        val throwVy = dragVy.coerceIn(-2600f, 2600f)
        dragVx = 0f
        dragVy = 0f
        return throwVx to throwVy
    }

    fun onWallBounce(impactSpeed: Float, horizontal: Boolean) {
        val strength = (impactSpeed / 450f).coerceIn(1.2f, 4.5f)
        squash.impulse(if (horizontal) -strength else strength)
        tilt.impulse(if (horizontal) strength * 45f else 0f)
        antenna.impulse(strength * 140f)
        spawnBurst(PetParticleKind.SPARKLE, count = 3, color = Color(0xFFD92332))
    }

    fun spin() {
        onInteraction(withHop = true, spawnSparkles = true)
        activeTrick = PetTrick.SPIN
        trickTime = 0f
        trickDuration = 0.75f
        spawnBurst(PetParticleKind.SPARKLE, count = 4, color = Color(0xFFF59E0B))
    }

    fun wave() {
        onInteraction(withHop = false, spawnSparkles = true)
        activeTrick = PetTrick.WAVE
        trickTime = 0f
        trickDuration = 1.25f
    }

    fun love() {
        onInteraction(withHop = true, spawnSparkles = false)
        activeTrick = PetTrick.LOVE
        trickTime = 0f
        trickDuration = 1.5f
        spawnBurst(PetParticleKind.HEART, count = 6, color = Color(0xFFFF4D5A))
    }

    fun nap() {
        sleeping = true
        activeTrick = PetTrick.NONE
        spawnZzz()
    }

    fun hop(speed: Float = 195f) {
        if (hopOffsetY >= -1f && hopVel >= 0f) {
            hopVel = -speed
            squash.impulse(-2.8f)
            antenna.impulse(210f)
        }
    }

    fun celebrate() {
        onInteraction(withHop = true, spawnSparkles = false)
        activeTrick = PetTrick.DANCE
        trickTime = 0f
        trickDuration = 2.0f
        spawnBurst(PetParticleKind.HEART, count = 5, color = Color(0xFFFF4D5A))
        spawnBurst(PetParticleKind.NOTE, count = 3, color = Color(0xFFD92332))
        spawnBurst(PetParticleKind.SPARKLE, count = 3, color = Color(0xFFF59E0B))
    }

    fun step(
        dtRaw: Float,
        assistantState: AssistantState,
        emotion: String,
        reducedMotion: Boolean
    ) {
        val dt = dtRaw.coerceIn(0.001f, 0.05f)
        time += dt

        if (assistantState != lastState) {
            val prev = lastState
            lastState = assistantState
            if (assistantState.isActiveVoiceOrAi) {
                onInteraction(withHop = assistantState == AssistantState.LISTENING, spawnSparkles = false)
            } else if (assistantState == AssistantState.ERROR && prev != AssistantState.ERROR) {
                sleeping = false
                lastInteraction = time
                tilt.impulse(240f)
                squash.impulse(2.8f)
                antenna.impulse(-320f)
            }
        }
        if (emotion != lastEmotion) {
            lastEmotion = emotion
            if (emotion == "cheering" || emotion == "love") {
                celebrate()
            } else if (emotion == "laughing" && !sleeping) {
                hop(165f)
                spawnBurst(PetParticleKind.SPARKLE, count = 3, color = Color(0xFFF59E0B))
            }
        }

        if (reducedMotion) {
            squash.reset()
            tilt.reset()
            antenna.reset()
            legs.reset()
            hopOffsetY = 0f
            hopVel = 0f
            waveAmount = 0f
            yawnAmount = 0f
            activeTrick = PetTrick.NONE
            return
        }

        dragVx *= max(0f, 1f - dt * 6f)
        dragVy *= max(0f, 1f - dt * 6f)
        shakeFlips = max(0f, shakeFlips - dt * 1.4f)

        // Gravity hop physics
        if (hopOffsetY < 0f || hopVel != 0f) {
            hopVel += 1180f * dt
            hopOffsetY += hopVel * dt
            if (hopOffsetY >= 0f) {
                if (hopVel > 90f) {
                    squash.impulse(min(hopVel / 82f, 3.8f))
                    antenna.impulse(min(hopVel * 0.8f, 260f))
                }
                hopOffsetY = 0f
                hopVel = 0f
            }
        }

        // Active trick progression
        waveAmount = 0f
        yawnAmount = 0f
        spinDeg = 0f
        if (activeTrick != PetTrick.NONE) {
            trickTime += dt
            val p = (trickTime / max(trickDuration, 0.01f)).coerceIn(0f, 1f)
            if (trickTime >= trickDuration) {
                activeTrick = PetTrick.NONE
            } else {
                when (activeTrick) {
                    PetTrick.HOP -> if (trickTime > 0.35f && hopOffsetY == 0f) hop(155f)
                    PetTrick.DANCE -> {
                        waveAmount = sin(trickTime * 11f) * 0.5f + 0.5f
                        if (hopOffsetY == 0f && (trickTime * 2.5f).toInt() % 2 == 0) hop(135f)
                    }
                    PetTrick.SPIN -> {
                        val eased = 1f - (1f - p) * (1f - p)
                        spinDeg = 360f * eased
                    }
                    PetTrick.LOVE -> {
                        waveAmount = sin(p * 3.14159f) * 0.7f
                    }
                    PetTrick.WAVE -> waveAmount = sin(p * 3.14159f)
                    PetTrick.YAWN -> yawnAmount = sin(p * 3.14159f)
                    else -> Unit
                }
            }
        }

        // Damped springs (AntiGem PetSim feel: body lean, springy antenna lag, dangling legs)
        val tiltTarget = when {
            held -> (dragVx * 0.022f).coerceIn(-28f, 28f)
            isDizzy -> sin(time * 22f) * 16f
            activeTrick == PetTrick.DANCE -> sin(trickTime * 11f) * 15f
            activeTrick == PetTrick.WIGGLE -> sin(trickTime * 16f) * 11f
            sleeping -> sin(time * 1.2f) * 3f
            else -> 0f
        }
        tilt.step(tiltTarget, stiffness = 165f, damping = 11f, dt = dt)

        val antennaTarget = when {
            held -> (-dragVx * 0.028f).coerceIn(-36f, 36f)
            activeTrick == PetTrick.DANCE -> -sin(trickTime * 11f) * 22f
            else -> sin(time * 2.6f) * 7f
        }
        antenna.step(antennaTarget, stiffness = 95f, damping = 5.2f, dt = dt)

        val legsTarget = if (held) (dragVx * 0.035f).coerceIn(-40f, 40f) else 0f
        legs.step(legsTarget, stiffness = 115f, damping = 6.2f, dt = dt)

        val breathTarget = when {
            sleeping -> sin(time * 1.4f) * 0.032f
            assistantState == AssistantState.SPEAKING -> sin(time * 14f) * 0.048f
            assistantState == AssistantState.LISTENING -> sin(time * 6f) * 0.028f
            else -> sin(time * 2.5f) * 0.022f
        }
        squash.step(breathTarget, stiffness = 260f, damping = 13.5f, dt = dt)

        // Idle autonomous behavior (nap or playful micro-trick)
        val canIdle = !held && !assistantState.isActiveVoiceOrAi && assistantState != AssistantState.ERROR
        if (canIdle) {
            val idleFor = time - lastInteraction
            if (!sleeping && idleFor > SLEEP_AFTER_SECONDS) {
                sleeping = true
                activeTrick = PetTrick.NONE
                nextZzzAt = time + 0.5f
            } else if (sleeping && time >= nextZzzAt) {
                spawnZzz()
                nextZzzAt = time + 2.0f
            } else if (!sleeping && activeTrick == PetTrick.NONE && time >= nextTrickAt) {
                nextTrickAt = time + randRange(TRICK_MIN_DELAY, TRICK_MAX_DELAY)
                when (Random.nextInt(4)) {
                    0 -> {
                        activeTrick = PetTrick.HOP
                        trickTime = 0f
                        trickDuration = 0.8f
                        hop(165f)
                    }
                    1 -> {
                        activeTrick = PetTrick.WIGGLE
                        trickTime = 0f
                        trickDuration = 0.9f
                        spawnBurst(PetParticleKind.SPARKLE, count = 2, color = Color(0xFFD92332))
                    }
                    2 -> {
                        activeTrick = PetTrick.WAVE
                        trickTime = 0f
                        trickDuration = 1.2f
                        spawnBurst(PetParticleKind.HEART, count = 2, color = Color(0xFFFF4D5A))
                    }
                    else -> {
                        activeTrick = PetTrick.YAWN
                        trickTime = 0f
                        trickDuration = 1.1f
                    }
                }
            }
        }

        for (p in particles) {
            if (!p.alive) continue
            p.age += dt
            if (p.age >= p.maxAge) {
                p.alive = false
                continue
            }
            p.x += p.vx * dt
            p.y += p.vy * dt
            if (p.kind == PetParticleKind.ZZZ || p.kind == PetParticleKind.NOTE) {
                p.vx = sin(p.age * 3.5f) * 12f
            } else {
                p.vx *= max(0f, 1f - dt * 1.6f)
            }
        }
    }

    private fun spawnZzz() {
        val p = particles.firstOrNull { !it.alive } ?: return
        p.alive = true
        p.kind = PetParticleKind.ZZZ
        p.x = 18f + randRange(-4f, 6f)
        p.y = -20f
        p.vx = 6f
        p.vy = -22f
        p.age = 0f
        p.maxAge = 2.2f
        p.size = 11f
        p.color = Color(0xFF94A3B8)
    }

    fun spawnBurst(kind: PetParticleKind, count: Int, color: Color) {
        var spawned = 0
        for (p in particles) {
            if (p.alive) continue
            val angle = randRange(0f, 6.28318f)
            val speed = randRange(24f, 58f)
            p.alive = true
            p.kind = kind
            p.x = cos(angle) * 10f
            p.y = -14f + sin(angle) * 6f
            p.vx = cos(angle) * speed * 0.7f
            p.vy = -abs(sin(angle) * speed) - 22f
            p.age = 0f
            p.maxAge = randRange(0.8f, 1.4f)
            p.size = randRange(5f, 8.5f)
            p.color = color
            spawned++
            if (spawned >= count) break
        }
    }

    private fun randRange(min: Float, max: Float): Float = min + Random.nextFloat() * (max - min)
}
