package com.momo.assistant.audio

import com.momo.assistant.data.SecurePrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ElevenLabsVoicePlayerTest {

    @Test
    fun detectsBengaliHindiAndEnglishPreservingOriginalLanguage() {
        assertEquals("bn", ElevenLabsVoicePlayer.detectLanguageCode("হ্যালো! আমি মোমো, আপনার এআই সহকারী।"))
        assertEquals("hi", ElevenLabsVoicePlayer.detectLanguageCode("नमस्ते! मैं मोमो हूँ, बताइए कैसे मदद करूँ?"))
        assertEquals("en", ElevenLabsVoicePlayer.detectLanguageCode("Hello! I am MOMO, your friendly AI companion."))
    }

    @Test
    fun splitsEmptyAndLongResponsesSafely() {
        assertTrue(ElevenLabsVoicePlayer.splitIntoSpeechChunks("   ").isEmpty())

        val sentence = "MOMO is helping you with your tasks naturally and warmly. "
        val longText = sentence.repeat(30) // > 1700 chars
        val chunks = ElevenLabsVoicePlayer.splitIntoSpeechChunks(longText, maxChunkChars = 750)
        assertTrue(chunks.size >= 3)
        assertTrue(chunks.all { it.isNotEmpty() && it.length <= 750 })
        assertEquals(longText.trim().length, chunks.joinToString(" ").length)
    }

    @Test
    fun buildsValidProxyPayloadWithConfiguredVoiceId() {
        val json = ElevenLabsVoicePlayer.buildProxyRequestJsonString("আমি ভালো আছি।", "")
        assertTrue(json.contains("\"voiceId\":\"${SecurePrefs.DEFAULT_ELEVENLABS_VOICE_ID}\""))
        assertTrue(json.contains("\"language\":\"bn\""))
        assertTrue(json.contains("\"model_id\":\"eleven_multilingual_v2\""))
    }

    @Test
    fun redactsAnyApiKeyFromErrorMessages() {
        val leaked = "HTTP 401 for xi-api-key=sk_1234567890abcdef and sk_anothersecret1234"
        val safe = ElevenLabsVoicePlayer.redactSecrets(leaked)
        assertFalse(safe.contains("sk_1234567890abcdef"))
        assertFalse(safe.contains("sk_anothersecret1234"))
        assertTrue(safe.contains("sk_***"))
    }
}
