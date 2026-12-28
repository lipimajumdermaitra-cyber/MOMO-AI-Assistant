package com.momo.assistant.ai

import android.content.Context
import com.momo.assistant.automation.ActionPlan
import com.momo.assistant.data.AssistantSettings
import com.momo.assistant.data.MomoDiagnosticsLog
import com.momo.assistant.data.SecurePrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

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
            msg.contains("429") -> "Rate limit reached; wait briefly or use Groq fallback."
            msg.contains("timeout", true) -> "Network timed out; verify internet connectivity."
            else -> msg.ifBlank { "Recoverable AI planning error." }
        }
    }
}

/**
 * Ultra-fast Groq fallback provider (Slot 3 · GROQ_SUPPORT) for conversational & reasoning tasks
 * when Gemini is rate-limited or offline.
 */
class GroqFallbackProvider : AiProvider {
    override val providerId: String = "groq"
    override val defaultModel: String = "llama-3.3-70b-versatile"

    override suspend fun planTask(context: Context, request: AiRequest): AiResponse = withContext(Dispatchers.IO) {
        val key = SecurePrefs.getApiKey(context, SecurePrefs.ApiSlot.GROQ_SUPPORT)
            ?: throw IllegalStateException("Groq fallback key not configured in Slot 3.")
        val body = JSONObject()
            .put("model", defaultModel)
            .put("temperature", 0.3)
            .put(
                "messages",
                JSONArray()
                    .put(
                        JSONObject()
                            .put("role", "system")
                            .put(
                                "content",
                                "You are MOMO AI, a helpful Android assistant fluent in Bengali, Hindi, and English. " +
                                    "Reply concisely and naturally in the user's language."
                            )
                    )
                    .put(
                        JSONObject()
                            .put("role", "user")
                            .put(
                                "content",
                                buildString {
                                    append(request.userText)
                                    if (request.visibleScreenText.isNotBlank()) {
                                        append("\n\nScreen context:\n").append(request.visibleScreenText.take(2500))
                                    }
                                }
                            )
                    )
            )

        val conn = (URL("https://api.groq.com/openai/v1/chat/completions").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 30_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Authorization", "Bearer $key")
        }
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw IllegalStateException("Groq HTTP $code")
            val reply = JSONObject(text)
                .optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                ?.trim()
                .orEmpty()
            AiResponse(
                plan = ActionPlan(
                    reply = reply.ifBlank { "Groq response received." },
                    emotion = "happy",
                    requiresConfirmation = false,
                    steps = emptyList()
                ),
                modelUsed = defaultModel,
                providerId = providerId
            )
        } finally {
            conn.disconnect()
        }
    }

    override fun analyzeFailure(error: Throwable?): String =
        error?.message ?: "Groq fallback failed."
}

object AiProviderRegistry {
    val availableGeminiModels: List<String> = listOf(
        "gemini-3.5-flash-lite",
        "gemini-2.5-flash-lite",
        "gemini-2.5-flash"
    )

    fun primary(): AiProvider = GeminiProvider()
    fun groqFallback(): AiProvider = GroqFallbackProvider()

    suspend fun planWithFallback(context: Context, request: AiRequest): AiResponse {
        val primaryProvider = primary()
        return try {
            primaryProvider.planTask(context, request).also {
                MomoDiagnosticsLog.record("AI", "Planned with ${it.providerId}/${it.modelUsed} (${it.plan.steps.size} steps)")
            }
        } catch (primaryErr: Exception) {
            MomoDiagnosticsLog.record("AI_ERR", primaryProvider.analyzeFailure(primaryErr))
            if (SecurePrefs.hasAnyKey(context, SecurePrefs.ApiSlot.GROQ_SUPPORT)) {
                runCatching {
                    groqFallback().planTask(context, request).also {
                        MomoDiagnosticsLog.record("AI", "Recovered via Groq fallback")
                    }
                }.getOrElse { throw primaryErr }
            } else {
                throw primaryErr
            }
        }
    }
}
