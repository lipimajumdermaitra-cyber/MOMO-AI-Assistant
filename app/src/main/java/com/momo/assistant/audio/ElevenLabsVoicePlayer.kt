package com.momo.assistant.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import com.momo.assistant.data.SecurePrefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.resume

/**
 * ElevenLabs natural-voice TTS player via secure backend proxy + native Android MediaPlayer.
 * - Never embeds or logs ElevenLabs API keys in the APK.
 * - Preserves Bengali, Hindi, and English via `eleven_multilingual_v2`.
 * - Splits long responses safely into sentence-aligned chunks and plays sequentially.
 * - Supports Play / Pause / Resume / Stop / Release and falls back cleanly to system TTS.
 */
class ElevenLabsVoicePlayer(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private var activeJob: Job? = null
    private var mediaPlayer: MediaPlayer? = null
    private var paused = false

    val isPaused: Boolean
        get() = paused

    fun isConfigured(): Boolean =
        SecurePrefs.getElevenLabsProxyUrl(context).startsWith("https://", ignoreCase = true)

    fun speak(
        text: String,
        onStarted: () -> Unit,
        onCompleted: () -> Unit,
        onFallbackToSystemTts: (reason: String) -> Unit
    ) {
        val clean = text.trim()
        if (clean.isBlank()) {
            onCompleted()
            return
        }
        val proxyUrl = SecurePrefs.getElevenLabsProxyUrl(context)
        if (!proxyUrl.startsWith("https://", ignoreCase = true)) {
            onFallbackToSystemTts("ElevenLabs HTTPS proxy URL not configured.")
            return
        }

        stop()
        paused = false
        val voiceId = SecurePrefs.getElevenLabsVoiceId(context)
        val proxyToken = SecurePrefs.getApiKey(context, SecurePrefs.ApiSlot.ELEVENLABS_PROXY_TOKEN).orEmpty()
        val chunks = splitIntoSpeechChunks(clean, maxChunkChars = 750)

        activeJob = scope.launch {
            var startedAny = false
            try {
                for (chunk in chunks) {
                    val audioBytes = fetchAudioFromProxy(
                        proxyBaseUrl = proxyUrl,
                        proxyToken = proxyToken,
                        text = chunk,
                        voiceId = voiceId
                    )
                    if (!startedAny) {
                        startedAny = true
                        onStarted()
                    }
                    playMp3Bytes(audioBytes)
                }
                onCompleted()
            } catch (_: CancellationException) {
                // Stopped by user or superseded by a newer voice request
            } catch (err: Exception) {
                val safeMsg = redactSecrets(err.message ?: "ElevenLabs playback failed")
                if (!startedAny) {
                    onFallbackToSystemTts(safeMsg)
                } else {
                    onCompleted()
                }
            }
        }
    }

    fun pause() {
        val mp = mediaPlayer ?: return
        runCatching {
            if (mp.isPlaying) {
                mp.pause()
                paused = true
            }
        }
    }

    fun resume() {
        val mp = mediaPlayer ?: return
        runCatching {
            if (paused) {
                mp.start()
                paused = false
            }
        }
    }

    fun togglePause(): Boolean {
        if (paused) resume() else pause()
        return paused
    }

    fun stop() {
        activeJob?.cancel()
        activeJob = null
        paused = false
        releaseCurrentPlayer()
    }

    fun release() {
        stop()
    }

    private fun releaseCurrentPlayer() {
        mediaPlayer?.let { mp ->
            runCatching { if (mp.isPlaying) mp.stop() }
            runCatching { mp.reset() }
            runCatching { mp.release() }
        }
        mediaPlayer = null
    }

    private suspend fun fetchAudioFromProxy(
        proxyBaseUrl: String,
        proxyToken: String,
        text: String,
        voiceId: String
    ): ByteArray = withContext(Dispatchers.IO) {
        val endpoint = "${proxyBaseUrl.trimEnd('/')}/api/tts"
        val payload = buildProxyRequestJsonString(text, voiceId)
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 35_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "audio/mpeg")
            if (proxyToken.isNotBlank()) {
                setRequestProperty("x-momo-proxy-token", proxyToken)
            }
        }
        try {
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("Proxy HTTP $code")
            }
            val bytes = conn.inputStream.use { it.readBytes() }
            if (bytes.isEmpty()) throw IllegalStateException("Empty audio stream")
            bytes
        } finally {
            conn.disconnect()
        }
    }

    private suspend fun playMp3Bytes(bytes: ByteArray) {
        val tempFile = withContext(Dispatchers.IO) {
            File.createTempFile("momo_tts_", ".mp3", context.cacheDir).apply {
                writeBytes(bytes)
            }
        }
        try {
            suspendCancellableCoroutine { cont ->
                releaseCurrentPlayer()
                val mp = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    setDataSource(tempFile.absolutePath)
                    setOnPreparedListener { player ->
                        if (cont.isActive) player.start()
                    }
                    setOnCompletionListener {
                        if (cont.isActive) cont.resume(Unit)
                    }
                    setOnErrorListener { _, what, extra ->
                        if (cont.isActive) cont.resumeWith(
                            Result.failure(IllegalStateException("MediaPlayer error $what/$extra"))
                        )
                        true
                    }
                    prepareAsync()
                }
                mediaPlayer = mp
                cont.invokeOnCancellation {
                    releaseCurrentPlayer()
                }
            }
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    companion object {
        fun detectLanguageCode(text: String): String {
            var bnCount = 0
            var hiCount = 0
            for (ch in text) {
                when (ch.code) {
                    in 0x0980..0x09FF -> bnCount++
                    in 0x0900..0x097F -> hiCount++
                }
            }
            return when {
                bnCount >= 2 && bnCount >= hiCount -> "bn"
                hiCount >= 2 -> "hi"
                else -> "en"
            }
        }

        fun splitIntoSpeechChunks(text: String, maxChunkChars: Int = 750): List<String> {
            val clean = text.trim()
            if (clean.isEmpty()) return emptyList()
            if (clean.length <= maxChunkChars) return listOf(clean)

            val chunks = mutableListOf<String>()
            var start = 0
            while (start < clean.length) {
                val hardEnd = minOf(start + maxChunkChars, clean.length)
                if (hardEnd == clean.length) {
                    chunks += clean.substring(start).trim()
                    break
                }
                var splitAt = -1
                for (i in hardEnd - 1 downTo start + (maxChunkChars / 3)) {
                    val c = clean[i]
                    if (c == '.' || c == '!' || c == '?' || c == '।' || c == '\n') {
                        splitAt = i + 1
                        break
                    }
                }
                if (splitAt <= start) {
                    val spaceIdx = clean.lastIndexOf(' ', hardEnd - 1)
                    splitAt = if (spaceIdx > start) spaceIdx + 1 else hardEnd
                }
                val piece = clean.substring(start, splitAt).trim()
                if (piece.isNotEmpty()) chunks += piece
                start = splitAt
            }
            return chunks
        }

        fun buildProxyRequestJsonString(text: String, voiceId: String): String {
            val cleanVoice = voiceId.trim().ifBlank { SecurePrefs.DEFAULT_ELEVENLABS_VOICE_ID }
            val lang = detectLanguageCode(text)
            return """{"text":${jsonString(text.trim())},"voiceId":${jsonString(cleanVoice)},"language":${jsonString(lang)},"model_id":"eleven_multilingual_v2"}"""
        }

        private fun jsonString(value: String): String {
            val sb = StringBuilder(value.length + 4).append('"')
            for (ch in value) {
                when (ch) {
                    '"' -> sb.append("\\\"")
                    '\\' -> sb.append("\\\\")
                    '\n' -> sb.append("\\n")
                    '\r' -> sb.append("\\r")
                    '\t' -> sb.append("\\t")
                    else -> if (ch.code < 0x20) sb.append(String.format("\\u%04x", ch.code)) else sb.append(ch)
                }
            }
            return sb.append('"').toString()
        }

        fun redactSecrets(message: String): String =
            message
                .replace(Regex("sk_[A-Za-z0-9_-]{8,}"), "sk_***")
                .replace(Regex("xi-api-key\\s*[:=]\\s*\\S+", RegexOption.IGNORE_CASE), "xi-api-key=***")
    }
}
