package com.momo.assistant.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores all 4 AI provider API keys encrypted on-device with Android Keystore AES-GCM.
 * Keys never leave the phone except to their respective HTTPS provider endpoints, and are
 * never committed to source control or bundled in the APK.
 */
object SecurePrefs {
    enum class ApiSlot(
        val id: String,
        val title: String,
        val purpose: String,
        val lockable: Boolean
    ) {
        GEMINI_PRIMARY("api", "Slot 1 · Gemini Primary", "Chat, Vision, Screen & Action Planning", false),
        GEMINI_LIVE_CALL("gemini_live", "Slot 2 · Gemini Live Call", "Real-time Voice Call & Image Gen", true),
        GROQ_SUPPORT("groq", "Slot 3 · Groq External Support", "Ultra-fast fallback & external reasoning", true),
        MANUS_CODING("manus", "Slot 4 · Manus AI Coding", "HTML, Games, Websites & Termux coding", true),
        ELEVENLABS_PROXY_TOKEN("eleven_token", "Slot 5 · ElevenLabs Proxy Token", "Optional auth token for secure ElevenLabs proxy", true)
    }

    const val DEFAULT_ELEVENLABS_VOICE_ID = "7b9mYhmnp0y2qSH1FnBL"
    private const val KEY_ELEVEN_PROXY_URL = "eleven_proxy_url"
    private const val KEY_ELEVEN_VOICE_ID = "eleven_voice_id"

    private const val STORE = "momo_private_store"
    private const val KEY_ALIAS = "momo_gemini_key_v1"
    private const val CIPHER = "AES/GCM/NoPadding"
    private const val ANDROID_KEY_STORE = "AndroidKeyStore"

    fun saveApiKey(context: Context, apiKey: String, slot: ApiSlot = ApiSlot.GEMINI_PRIMARY) {
        require(apiKey.isNotBlank()) { "API key cannot be empty." }
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val encrypted = cipher.doFinal(apiKey.trim().toByteArray(Charsets.UTF_8))
        context.getSharedPreferences(STORE, Context.MODE_PRIVATE).edit()
            .putString("${slot.id}_iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .putString("${slot.id}_ciphertext", Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .apply()
    }

    fun getApiKey(context: Context, slot: ApiSlot = ApiSlot.GEMINI_PRIMARY): String? {
        val prefs = context.getSharedPreferences(STORE, Context.MODE_PRIVATE)
        val iv = prefs.getString("${slot.id}_iv", null) ?: return null
        val ciphertext = prefs.getString("${slot.id}_ciphertext", null) ?: return null
        return runCatching {
            val cipher = Cipher.getInstance(CIPHER)
            cipher.init(
                Cipher.DECRYPT_MODE,
                getOrCreateSecretKey(),
                GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP))
            )
            String(cipher.doFinal(Base64.decode(ciphertext, Base64.NO_WRAP)), Charsets.UTF_8)
        }.getOrNull()
    }

    fun clearApiKey(context: Context, slot: ApiSlot = ApiSlot.GEMINI_PRIMARY) {
        context.getSharedPreferences(STORE, Context.MODE_PRIVATE).edit()
            .remove("${slot.id}_iv")
            .remove("${slot.id}_ciphertext")
            .remove("${slot.id}_locked")
            .apply()
    }

    fun setSlotLocked(context: Context, slot: ApiSlot, locked: Boolean) {
        context.getSharedPreferences(STORE, Context.MODE_PRIVATE).edit()
            .putBoolean("${slot.id}_locked", locked)
            .apply()
    }

    fun isSlotLocked(context: Context, slot: ApiSlot): Boolean {
        val prefs = context.getSharedPreferences(STORE, Context.MODE_PRIVATE)
        return prefs.getBoolean("${slot.id}_locked", false) && !getApiKey(context, slot).isNullOrBlank()
    }

    fun hasAnyKey(context: Context, slot: ApiSlot): Boolean = !getApiKey(context, slot).isNullOrBlank()

    fun saveElevenLabsProxyUrl(context: Context, url: String) {
        context.getSharedPreferences(STORE, Context.MODE_PRIVATE).edit()
            .putString(KEY_ELEVEN_PROXY_URL, url.trim().trimEnd('/'))
            .apply()
    }

    fun getElevenLabsProxyUrl(context: Context): String =
        context.getSharedPreferences(STORE, Context.MODE_PRIVATE)
            .getString(KEY_ELEVEN_PROXY_URL, "")
            .orEmpty()
            .trim()
            .trimEnd('/')

    fun saveElevenLabsVoiceId(context: Context, voiceId: String) {
        val clean = voiceId.trim().replace(Regex("[^A-Za-z0-9_-]"), "")
        context.getSharedPreferences(STORE, Context.MODE_PRIVATE).edit()
            .putString(KEY_ELEVEN_VOICE_ID, clean.ifBlank { DEFAULT_ELEVENLABS_VOICE_ID })
            .apply()
    }

    fun getElevenLabsVoiceId(context: Context): String =
        context.getSharedPreferences(STORE, Context.MODE_PRIVATE)
            .getString(KEY_ELEVEN_VOICE_ID, DEFAULT_ELEVENLABS_VOICE_ID)
            ?.ifBlank { DEFAULT_ELEVENLABS_VOICE_ID }
            ?: DEFAULT_ELEVENLABS_VOICE_ID

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }
}
