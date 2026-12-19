package com.momo.assistant.overlay

import androidx.compose.ui.graphics.Color
import com.momo.assistant.state.AssistantState
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Damped harmonic spring (semi-implicit Euler) for living-pet squash, tilt & bounce. */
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

enum class PetParticleKind { HEART, SPARKLE, ZZZ, DOT }

/** Zero-allocation pooled particle entry for MOMO's living pet reactions. */
class PetParticle {
    var alive: Boolean = false
    var kind: PetParticleKind = PetParticleKind.SPARKLE
    var x: Float = 0f // relative to center in px
    var y: Float = 0f
    var vx: Float = 0f
    var vy: Float = 0f
    var age: Float = 0f
    var maxAge: Float = 1f
    var size: Float = 6f
    var color: Color = Color.White
}

enum class PetTrick { NONE, HOP, WIGGLE, DANCE }

/**
 * AntiGem-inspired living AI pet simulation for MOMO.
 * Drives squash-and-stretch, drag tilt, shake-to-dizzy, playful idle tricks,
 * auto-nap with rising Zzzs, and pooled heart/sparkle particles without allocating per frame.
 */
class MomoLivingPetSim {
    companion object {
        const val MAX_PARTICLES = 16
        const val SLEEP_AFTER_SECONDS = 55f
        const val TRICK_MIN_DELAY = 16f
        const val TRICK_MAX_DELAY = 32f
    }

    val squash = Spring1() // >0 flatter/wider, <0 thinner/taller
    val tilt = Spring1() // degrees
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
    private var trickTime: Float = 0f
    private var trickDuration: Float = 0f

    private var lastInteraction: Float = 0f
    private var nextTrickAt: Float = 12f
    private var nextZzzAt: Float = 0f
    private var dragVx: Float = 0f
    private var shakeFlips: Float = 0f
    private var lastDragSign: Int = 0
    private var lastEmotion: String = "happy"
    private var lastState: AssistantState = AssistantState.IDLE

    val isDizzy: Boolean get() = time < dizzyUntil

    fun onInteraction(withHop: Boolean = false, spawnSparkles: Boolean = false) {
        val wasSleeping = sleeping
        sleeping = false
        lastInteraction = time
        nextTrickAt = time + randRange(TRICK_MIN_DELAY, TRICK_MAX_DELAY)
        if (wasSleeping || withHop) {
            hop(210f)
            squash.impulse(-3.2f)
        }
        if (wasSleeping || spawnSparkles) {
            spawnBurst(PetParticleKind.SPARKLE, count = 4, color = Color(0xFF75E3D9))
        }
    }

    fun onDragStart() {
        held = true
        onInteraction(withHop = false, spawnSparkles = false)
        squash.impulse(-1.8f)
    }

    fun onDragDelta(dx: Float, dy: Float) {
        dragVx = dragVx * 0.6f + dx * 28f
        val sign = when {
            dx > 7f -> 1
            dx < -7f -> -1
            else -> 0
        }
        if (sign != 0 && sign != lastDragSign) {
            if (lastDragSign != 0) shakeFlips += 1f
            lastDragSign = sign
        }
        if (shakeFlips >= 4.5f) {
            dizzyUntil = time + 2.4f
            shakeFlips = 0f
            squash.impulse(3.5f)
            spawnBurst(PetParticleKind.DOT, count = 5, color = Color(0xFFFFD68A))
        }
    }

    fun onDragEnd() {
        held = false
        lastDragSign = 0
        lastInteraction = time
        squash.impulse(2.4f) // cute squish on drop
    }

    fun hop(speed: Float = 190f) {
        if (hopOffsetY >= -1f && hopVel >= 0f) {
            hopVel = -speed
            squash.impulse(-2.8f)
        }
    }

    fun celebrate() {
        onInteraction(withHop = true, spawnSparkles = false)
        activeTrick = PetTrick.DANCE
        trickTime = 0f
        trickDuration = 1.6f
        spawnBurst(PetParticleKind.HEART, count = 4, color = Color(0xFFFF88B5))
        spawnBurst(PetParticleKind.SPARKLE, count = 3, color = Color(0xFF75E3D9))
    }

    fun step(
        dtRaw: Float,
        assistantState: AssistantState,
        emotion: String,
        reducedMotion: Boolean
    ) {
        val dt = dtRaw.coerceIn(0.001f, 0.05f)
        time += dt

        // React to real state/emotion transitions
        if (assistantState != lastState) {
            val prev = lastState
            lastState = assistantState
            if (assistantState.isActiveVoiceOrAi) {
                onInteraction(withHop = assistantState == AssistantState.LISTENING, spawnSparkles = false)
            } else if (assistantState == AssistantState.ERROR && prev != AssistantState.ERROR) {
                sleeping = false
                lastInteraction = time
                tilt.impulse(220f)
                squash.impulse(2.8f)
            }
        }
        if (emotion != lastEmotion) {
            lastEmotion = emotion
            if (emotion == "cheering" || emotion == "love") {
                celebrate()
            } else if (emotion == "laughing" && !sleeping) {
                hop(160f)
                spawnBurst(PetParticleKind.SPARKLE, count = 3, color = Color(0xFFFFD68A))
            }
        }

        if (reducedMotion) {
            squash.reset()
            tilt.reset()
            hopOffsetY = 0f
            hopVel = 0f
            activeTrick = PetTrick.NONE
            return
        }

        // Decay drag velocity & shake detector
        dragVx *= max(0f, 1f - dt * 10f)
        shakeFlips = max(0f, shakeFlips - dt * 1.4f)

        // Gravity hop physics
        if (hopOffsetY < 0f || hopVel != 0f) {
            hopVel += 1150f * dt
            hopOffsetY += hopVel * dt
            if (hopOffsetY >= 0f) {
                if (hopVel > 90f) squash.impulse(min(hopVel / 85f, 3.6f))
                hopOffsetY = 0f
                hopVel = 0f
            }
        }

        // Active trick progression
        if (activeTrick != PetTrick.NONE) {
            trickTime += dt
            if (trickTime >= trickDuration) {
                activeTrick = PetTrick.NONE
            } else if (activeTrick == PetTrick.HOP && trickTime > 0.35f && hopOffsetY == 0f) {
                hop(150f)
            }
        }

        // Tilt & squash spring targets
        val tiltTarget = when {
            held -> (dragVx * 0.045f).coerceIn(-24f, 24f)
            isDizzy -> sin(time * 22f) * 16f
            activeTrick == PetTrick.DANCE -> sin(trickTime * 11f) * 13f
            activeTrick == PetTrick.WIGGLE -> sin(trickTime * 16f) * 10f
            sleeping -> sin(time * 1.2f) * 3f
            else -> 0f
        }
        tilt.step(tiltTarget, stiffness = 170f, damping = 12f, dt = dt)

        val breathTarget = when {
            sleeping -> sin(time * 1.4f) * 0.032f
            assistantState == AssistantState.SPEAKING -> sin(time * 14f) * 0.045f
            assistantState == AssistantState.LISTENING -> sin(time * 6f) * 0.025f
            else -> sin(time * 2.4f) * 0.022f
        }
        squash.step(breathTarget, stiffness = 260f, damping = 14f, dt = dt)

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
                nextZzzAt = time + 2.1f
            } else if (!sleeping && activeTrick == PetTrick.NONE && time >= nextTrickAt) {
                nextTrickAt = time + randRange(TRICK_MIN_DELAY, TRICK_MAX_DELAY)
                when (Random.nextInt(3)) {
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
                        spawnBurst(PetParticleKind.SPARKLE, count = 2, color = Color(0xFF75E3D9))
                    }
                    else -> {
                        spawnBurst(PetParticleKind.HEART, count = 2, color = Color(0xFFFF88B5))
                        squash.impulse(-1.5f)
                    }
                }
            }
        }

        // Update pooled particles
        for (p in particles) {
            if (!p.alive) continue
            p.age += dt
            if (p.age >= p.maxAge) {
                p.alive = false
                continue
            }
            p.x += p.vx * dt
            p.y += p.vy * dt
            if (p.kind == PetParticleKind.ZZZ) {
                p.vx = sin(p.age * 3f) * 10f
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
        p.color = Color(0xFFA8C7FA)
    }

    fun spawnBurst(kind: PetParticleKind, count: Int, color: Color) {
        var spawned = 0
        for (p in particles) {
            if (p.alive) continue
            val angle = randRange(0f, 6.28318f)
            val speed = randRange(24f, 56f)
            p.alive = true
            p.kind = kind
            p.x = cos(angle) * 10f
            p.y = -14f + sin(angle) * 6f
            p.vx = cos(angle) * speed * 0.7f
            p.vy = -abs(sin(angle) * speed) - 22f
            p.age = 0f
            p.maxAge = randRange(0.75f, 1.35f)
            p.size = randRange(5f, 8.5f)
            p.color = color
            spawned++
            if (spawned >= count) break
        }
    }

    private fun randRange(min: Float, max: Float): Float = min + Random.nextFloat() * (max - min)
}
