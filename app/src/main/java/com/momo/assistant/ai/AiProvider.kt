package com.momo.assistant.ai

import android.content.Context
import com.momo.assistant.automation.ActionPlan
import com.momo.assistant.data.AssistantSettings

/**
 * Provider-agnostic AI Brain interface so Gemini, Groq, or future models can be swapped cleanly.
 */
interface AiProvider {
    val providerId: String
    val defaultModel: String

    suspend fun planTask(context: Context, request: AiRequest): AiResponse
    fun analyzeFailure(error: Throwable?): String
}

data class AiRequest(
    val userText: String,
    val visibleScreenText: String = "",
    val screenJpeg: ByteArray? = null,
    val conversationContext: String = "",
    val plannerInstructions: String = "",
    val maxSteps: Int = 25,
    val modelOverride: String? = null
)

data class AiResponse(
    val plan: ActionPlan,
    val modelUsed: String,
    val providerId: String
)

class GeminiProvider : AiProvider {
    override val providerId: String = "gemini"
    override val defaultModel: String = GeminiClient.DEFAULT_MODEL

    override suspend fun planTask(context: Context, request: AiRequest): AiResponse {
        val model = request.modelOverride?.takeIf { it.isNotBlank() }
            ?: AssistantSettings.load(context).geminiModel
        val plan = GeminiClient.createPlan(
            context = context,
            userText = request.userText,
            visibleScreenText = request.visibleScreenText,
            screenJpeg = request.screenJpeg,
            conversationContext = request.conversationContext,
            plannerInstructions = request.plannerInstructions,
            maxSteps = request.maxSteps,
            modelOverride = model
        )
        return AiResponse(plan = plan, modelUsed = model, providerId = providerId)
    }

    override fun analyzeFailure(error: Throwable?): String {
        val msg = error?.message.orEmpty()
        return when {
            msg.contains("401") || msg.contains("403") -> "API key authentication failed. Check Encrypted API Vault."
            msg.contains("429") -> "Rate limit reached; wait briefly and retry."
            msg.contains("timeout", true) -> "Network timed out; verify internet connectivity."
            else -> msg.ifBlank { "Recoverable AI planning error." }
        }
    }
}

object AiProviderRegistry {
    val availableGeminiModels: List<String> = listOf(
        "gemini-3.5-flash-lite",
        "gemini-2.5-flash-lite",
        "gemini-2.5-flash"
    )

    fun primary(): AiProvider = GeminiProvider()
}
