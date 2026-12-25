package com.momo.assistant.state

import java.util.UUID

/**
 * Single authoritative state model for MOMO AI Assistant.
 * Prevents impossible combinations such as listening=true && speaking=true.
 */
enum class AssistantState(val label: String, val contentDescription: String) {
    HIDDEN("Hidden", "Momo overlay is hidden"),
    IDLE("Ready", "Momo is ready"),
    PRESSED("Active", "Momo is pressed"),
    LISTENING("Listening...", "Momo is listening for your voice"),
    THINKING("Thinking...", "Momo is thinking about your request"),
    PLANNING("Planning...", "Momo is planning the next steps"),
    EXECUTING("Executing...", "Momo is executing an action"),
    SPEAKING("Speaking...", "Momo is speaking a reply"),
    PAUSED("Paused", "Momo is paused"),
    ERROR("Attention", "Momo encountered an error"),
    DISABLED("Disabled", "Momo floating assistant is disabled");

    val isActiveVoiceOrAi: Boolean
        get() = this == LISTENING || this == THINKING || this == PLANNING || this == EXECUTING || this == SPEAKING
}

object AssistantStateMachine {
    private val allowedTransitions: Map<AssistantState, Set<AssistantState>> = mapOf(
        AssistantState.HIDDEN to setOf(AssistantState.IDLE, AssistantState.DISABLED),
        AssistantState.IDLE to setOf(
            AssistantState.PRESSED,
            AssistantState.LISTENING,
            AssistantState.THINKING,
            AssistantState.SPEAKING,
            AssistantState.PAUSED,
            AssistantState.ERROR,
            AssistantState.HIDDEN,
            AssistantState.DISABLED
        ),
        AssistantState.PRESSED to setOf(
            AssistantState.IDLE,
            AssistantState.LISTENING,
            AssistantState.THINKING,
            AssistantState.PAUSED,
            AssistantState.ERROR,
            AssistantState.HIDDEN,
            AssistantState.DISABLED
        ),
        AssistantState.LISTENING to setOf(
            AssistantState.IDLE,
            AssistantState.THINKING,
            AssistantState.SPEAKING,
            AssistantState.ERROR,
            AssistantState.PAUSED,
            AssistantState.HIDDEN,
            AssistantState.DISABLED
        ),
        AssistantState.THINKING to setOf(
            AssistantState.IDLE,
            AssistantState.PLANNING,
            AssistantState.EXECUTING,
            AssistantState.SPEAKING,
            AssistantState.ERROR,
            AssistantState.PAUSED,
            AssistantState.HIDDEN,
            AssistantState.DISABLED
        ),
        AssistantState.PLANNING to setOf(
            AssistantState.IDLE,
            AssistantState.EXECUTING,
            AssistantState.SPEAKING,
            AssistantState.ERROR,
            AssistantState.PAUSED,
            AssistantState.HIDDEN,
            AssistantState.DISABLED
        ),
        AssistantState.EXECUTING to setOf(
            AssistantState.IDLE,
            AssistantState.THINKING,
            AssistantState.PLANNING,
            AssistantState.SPEAKING,
            AssistantState.ERROR,
            AssistantState.PAUSED,
            AssistantState.HIDDEN,
            AssistantState.DISABLED
        ),
        AssistantState.SPEAKING to setOf(
            AssistantState.IDLE,
            AssistantState.LISTENING,
            AssistantState.THINKING,
            AssistantState.ERROR,
            AssistantState.PAUSED,
            AssistantState.HIDDEN,
            AssistantState.DISABLED
        ),
        AssistantState.PAUSED to setOf(
            AssistantState.IDLE,
            AssistantState.LISTENING,
            AssistantState.HIDDEN,
            AssistantState.DISABLED
        ),
        AssistantState.ERROR to setOf(
            AssistantState.IDLE,
            AssistantState.LISTENING,
            AssistantState.THINKING,
            AssistantState.PAUSED,
            AssistantState.HIDDEN,
            AssistantState.DISABLED
        ),
        AssistantState.DISABLED to setOf(AssistantState.IDLE, AssistantState.HIDDEN)
    )

    fun canTransition(from: AssistantState, to: AssistantState): Boolean {
        if (from == to) return true
        return allowedTransitions[from]?.contains(to) == true
    }

    fun transition(from: AssistantState, to: AssistantState): AssistantState {
        return if (canTransition(from, to)) to else from
    }

    /** Safe idle target after user cancellation from any active state. */
    fun afterCancel(current: AssistantState): AssistantState = when (current) {
        AssistantState.DISABLED -> AssistantState.DISABLED
        AssistantState.HIDDEN -> AssistantState.HIDDEN
        AssistantState.PAUSED -> AssistantState.PAUSED
        else -> AssistantState.IDLE
    }
}

enum class MessageRole { USER, ASSISTANT, SYSTEM }

enum class MessageStatus { SENDING, COMPLETED, CANCELLED, FAILED }

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: MessageRole,
    val text: String,
    val timestampMillis: Long = System.currentTimeMillis(),
    val status: MessageStatus = MessageStatus.COMPLETED
)

enum class VoiceLanguage(val tag: String, val displayName: String) {
    BENGALI("bn-IN", "বাংলা (Bengali)"),
    HINDI("hi-IN", "हिन्दी (Hindi)"),
    ENGLISH("en-IN", "English (India)"),
    SYSTEM_DEFAULT("", "System Default");

    companion object {
        fun fromTag(tag: String?): VoiceLanguage =
            entries.firstOrNull { it.tag.equals(tag, ignoreCase = true) } ?: BENGALI
    }
}

enum class OverlaySize(val sizeDp: Float, val displayName: String) {
    COMPACT(68f, "Small"),
    NORMAL(82f, "Medium"),
    LARGE(102f, "Large");

    companion object {
        fun fromName(name: String?): OverlaySize =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: NORMAL
    }
}

enum class CharacterStyle(val displayName: String) {
    LIVING_PET("Living Pet"),
    CLASSIC_PNG("Classic PNG");

    companion object {
        fun fromName(name: String?): CharacterStyle =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: LIVING_PET
    }
}
