package com.momo.assistant.state

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantStateMachineTest {

    @Test
    fun disabledCannotTransitionDirectlyToListeningOrSpeaking() {
        assertFalse(AssistantStateMachine.canTransition(AssistantState.DISABLED, AssistantState.LISTENING))
        assertFalse(AssistantStateMachine.canTransition(AssistantState.DISABLED, AssistantState.SPEAKING))
        assertEquals(
            AssistantState.DISABLED,
            AssistantStateMachine.transition(AssistantState.DISABLED, AssistantState.LISTENING)
        )
    }

    @Test
    fun hiddenCanOnlyEnableToIdleOrDisabled() {
        assertTrue(AssistantStateMachine.canTransition(AssistantState.HIDDEN, AssistantState.IDLE))
        assertTrue(AssistantStateMachine.canTransition(AssistantState.HIDDEN, AssistantState.DISABLED))
        assertFalse(AssistantStateMachine.canTransition(AssistantState.HIDDEN, AssistantState.THINKING))
    }

    @Test
    fun activeVoiceAiLifecycleTransitionsAreValid() {
        assertEquals(AssistantState.LISTENING, AssistantStateMachine.transition(AssistantState.IDLE, AssistantState.LISTENING))
        assertEquals(AssistantState.THINKING, AssistantStateMachine.transition(AssistantState.LISTENING, AssistantState.THINKING))
        assertEquals(AssistantState.SPEAKING, AssistantStateMachine.transition(AssistantState.THINKING, AssistantState.SPEAKING))
        assertEquals(AssistantState.IDLE, AssistantStateMachine.transition(AssistantState.SPEAKING, AssistantState.IDLE))
    }

    @Test
    fun cancelReturnsSafeState() {
        assertEquals(AssistantState.IDLE, AssistantStateMachine.afterCancel(AssistantState.LISTENING))
        assertEquals(AssistantState.IDLE, AssistantStateMachine.afterCancel(AssistantState.THINKING))
        assertEquals(AssistantState.IDLE, AssistantStateMachine.afterCancel(AssistantState.SPEAKING))
        assertEquals(AssistantState.PAUSED, AssistantStateMachine.afterCancel(AssistantState.PAUSED))
        assertEquals(AssistantState.DISABLED, AssistantStateMachine.afterCancel(AssistantState.DISABLED))
        assertEquals(AssistantState.HIDDEN, AssistantStateMachine.afterCancel(AssistantState.HIDDEN))
    }

    @Test
    fun voiceLanguageAndOverlaySizeFallbackSafely() {
        assertEquals(VoiceLanguage.HINDI, VoiceLanguage.fromTag("hi-IN"))
        assertEquals(VoiceLanguage.ENGLISH, VoiceLanguage.fromTag("EN-IN"))
        assertEquals(VoiceLanguage.BENGALI, VoiceLanguage.fromTag("unknown-lang"))
        assertEquals(OverlaySize.LARGE, OverlaySize.fromName("LARGE"))
        assertEquals(OverlaySize.NORMAL, OverlaySize.fromName(null))
    }

    @Test
    fun chatMessageSupportsUnicodeAndUniqueIds() {
        val m1 = ChatMessage(role = MessageRole.USER, text = "হ্যালো মোমো! नमस्ते 🤖")
        val m2 = ChatMessage(role = MessageRole.ASSISTANT, text = "হ্যালো! আমি প্রস্তুত।")
        assertNotEquals(m1.id, m2.id)
        assertTrue(m1.text.contains("মোমো"))
        assertTrue(m1.text.contains("नमस्ते"))
    }
}
