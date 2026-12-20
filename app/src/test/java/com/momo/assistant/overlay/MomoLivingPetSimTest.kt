package com.momo.assistant.overlay

import com.momo.assistant.state.AssistantState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MomoLivingPetSimTest {

    @Test
    fun springSettlesTowardTarget() {
        val spring = Spring1()
        repeat(120) { spring.step(1f, stiffness = 200f, damping = 16f, dt = 0.016f) }
        assertTrue(spring.settled(0.02f))
        assertEquals(1f, spring.v, 0.03f)
    }

    @Test
    fun idlePetFallsAsleepAndWakesOnInteraction() {
        val sim = MomoLivingPetSim()
        repeat(1200) { sim.step(0.05f, AssistantState.IDLE, "happy", reducedMotion = false) }
        assertTrue("Expected Momo to fall asleep after 60s idle", sim.sleeping)

        sim.onInteraction()
        assertFalse("Expected Momo to wake up immediately on tap", sim.sleeping)
    }

    @Test
    fun rapidShakingMakesMomoDizzy() {
        val sim = MomoLivingPetSim()
        sim.onDragStart()
        repeat(8) { i ->
            sim.onDragDelta(if (i % 2 == 0) 24f else -24f, 0f)
        }
        assertTrue("Expected Momo to become dizzy when shaken", sim.isDizzy)
    }

    @Test
    fun celebrateSpawnsHeartsAndSparkles() {
        val sim = MomoLivingPetSim()
        sim.celebrate()
        assertEquals(PetTrick.DANCE, sim.activeTrick)
        assertTrue(sim.particles.any { it.alive && it.kind == PetParticleKind.HEART })
        assertTrue(sim.particles.any { it.alive && it.kind == PetParticleKind.SPARKLE })
        assertTrue(sim.particles.any { it.alive && it.kind == PetParticleKind.NOTE })
    }

    @Test
    fun antennaAndLegsSpringsReactToDragAndSettle() {
        val sim = MomoLivingPetSim()
        sim.onDragStart()
        sim.onDragDelta(28f, 0f)
        repeat(15) { sim.step(0.016f, AssistantState.IDLE, "happy", reducedMotion = false) }
        sim.onDragEnd()
        repeat(140) { sim.step(0.016f, AssistantState.IDLE, "happy", reducedMotion = false) }
        assertTrue(sim.tilt.settled(0.5f))
        assertTrue(sim.legs.settled(0.5f))
    }
}
