package com.momo.assistant.data

import android.content.Context
import com.momo.assistant.state.CharacterStyle
import com.momo.assistant.state.OverlaySize
import com.momo.assistant.state.VoiceLanguage

enum class SafetyMode(val label: String, val description: String) {
    OBSERVE("Observe", "Read permitted screen content only; no device modifications."),
    ASSISTED("Assisted", "Propose actions & require approval before important changes."),
    AUTONOMOUS("Autonomous", "Execute reversible low-risk actions; pause before sensitive ones.");

    companion object {
        fun fromName(name: String?): SafetyMode =
            entries.firstOrNull { it.name.equals(name, true) } ?: ASSISTED
    }
}

/**
 * Versioned preferences store for non-secret user settings.
 * Never stores API keys (use [SecurePrefs]) and never persists transient LISTENING/THINKING/SPEAKING states.
 */
object AssistantSettings {
    private const val PREFS_NAME = "momo_settings_v1"
    private const val KEY_SCHEMA_VERSION = "schema_version"
    private const val CURRENT_SCHEMA_VERSION = 1

    private const val KEY_OVERLAY_X_RATIO = "overlay_x_ratio"
    private const val KEY_OVERLAY_Y_RATIO = "overlay_y_ratio"
    private const val KEY_OVERLAY_SIZE = "overlay_size"
    private const val KEY_VOICE_LANGUAGE = "voice_language"
    private const val KEY_TTS_ENABLED = "tts_enabled"
    private const val KEY_TTS_RATE = "tts_rate"
    private const val KEY_SFX_ENABLED = "sfx_enabled"
    private const val KEY_REDUCED_MOTION = "reduced_motion"
    private const val KEY_CHARACTER_STYLE = "character_style"
    private const val KEY_ALL_TIME_SCREEN = "all_time_screen_analysis"
    private const val KEY_ELEVENLABS_ENABLED = "elevenlabs_enabled"
    private const val KEY_GEMINI_MODEL = "gemini_model"
    private const val KEY_SAFETY_MODE = "safety_mode"
    private const val KEY_DARK_NEON_THEME = "dark_neon_theme"

    data class Snapshot(
        val overlayXRatio: Float = 0.96f,
        val overlayYRatio: Float = 0.28f,
        val overlaySize: OverlaySize = OverlaySize.NORMAL,
        val characterStyle: CharacterStyle = CharacterStyle.LIVING_PET,
        val voiceLanguage: VoiceLanguage = VoiceLanguage.BENGALI,
        val ttsEnabled: Boolean = true,
        val ttsRate: Float = 0.95f,
        val sfxEnabled: Boolean = true,
        val reducedMotion: Boolean = false,
        val allTimeScreenAnalysis: Boolean = true,
        val elevenLabsEnabled: Boolean = true,
        val geminiModel: String = "gemini-3.5-flash-lite",
        val safetyMode: SafetyMode = SafetyMode.ASSISTED,
        val darkNeonTheme: Boolean = false
    )

    fun load(context: Context): Snapshot {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return runCatching {
            Snapshot(
                overlayXRatio = clampRatio(prefs.getFloat(KEY_OVERLAY_X_RATIO, 0.96f)),
                overlayYRatio = clampRatio(prefs.getFloat(KEY_OVERLAY_Y_RATIO, 0.28f)),
                overlaySize = OverlaySize.fromName(prefs.getString(KEY_OVERLAY_SIZE, OverlaySize.NORMAL.name)),
                characterStyle = CharacterStyle.fromName(prefs.getString(KEY_CHARACTER_STYLE, CharacterStyle.LIVING_PET.name)),
                voiceLanguage = VoiceLanguage.fromTag(prefs.getString(KEY_VOICE_LANGUAGE, VoiceLanguage.BENGALI.tag)),
                ttsEnabled = prefs.getBoolean(KEY_TTS_ENABLED, true),
                ttsRate = clampSpeechRate(prefs.getFloat(KEY_TTS_RATE, 0.95f)),
                sfxEnabled = prefs.getBoolean(KEY_SFX_ENABLED, true),
                reducedMotion = prefs.getBoolean(KEY_REDUCED_MOTION, false),
                allTimeScreenAnalysis = prefs.getBoolean(KEY_ALL_TIME_SCREEN, true),
                elevenLabsEnabled = prefs.getBoolean(KEY_ELEVENLABS_ENABLED, true),
                geminiModel = prefs.getString(KEY_GEMINI_MODEL, "gemini-3.5-flash-lite")
                    ?.ifBlank { "gemini-3.5-flash-lite" } ?: "gemini-3.5-flash-lite",
                safetyMode = SafetyMode.fromName(prefs.getString(KEY_SAFETY_MODE, SafetyMode.ASSISTED.name)),
                darkNeonTheme = prefs.getBoolean(KEY_DARK_NEON_THEME, false)
            )
        }.getOrDefault(Snapshot())
    }

    fun saveOverlayPositionRatio(context: Context, xRatio: Float, yRatio: Float) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_SCHEMA_VERSION, CURRENT_SCHEMA_VERSION)
            .putFloat(KEY_OVERLAY_X_RATIO, clampRatio(xRatio))
            .putFloat(KEY_OVERLAY_Y_RATIO, clampRatio(yRatio))
            .apply()
    }

    fun saveOverlaySize(context: Context, size: OverlaySize) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_SCHEMA_VERSION, CURRENT_SCHEMA_VERSION)
            .putString(KEY_OVERLAY_SIZE, size.name)
            .apply()
    }

    fun saveVoiceLanguage(context: Context, language: VoiceLanguage) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_SCHEMA_VERSION, CURRENT_SCHEMA_VERSION)
            .putString(KEY_VOICE_LANGUAGE, language.tag)
            .apply()
    }

    fun saveTtsEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_SCHEMA_VERSION, CURRENT_SCHEMA_VERSION)
            .putBoolean(KEY_TTS_ENABLED, enabled)
            .apply()
    }

    fun saveTtsRate(context: Context, rate: Float) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_SCHEMA_VERSION, CURRENT_SCHEMA_VERSION)
            .putFloat(KEY_TTS_RATE, clampSpeechRate(rate))
            .apply()
    }

    fun saveSfxEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_SCHEMA_VERSION, CURRENT_SCHEMA_VERSION)
            .putBoolean(KEY_SFX_ENABLED, enabled)
            .apply()
    }

    fun saveReducedMotion(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_SCHEMA_VERSION, CURRENT_SCHEMA_VERSION)
            .putBoolean(KEY_REDUCED_MOTION, enabled)
            .apply()
    }

    fun saveCharacterStyle(context: Context, style: CharacterStyle) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_SCHEMA_VERSION, CURRENT_SCHEMA_VERSION)
            .putString(KEY_CHARACTER_STYLE, style.name)
            .apply()
    }

    fun saveAllTimeScreenAnalysis(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_SCHEMA_VERSION, CURRENT_SCHEMA_VERSION)
            .putBoolean(KEY_ALL_TIME_SCREEN, enabled)
            .apply()
    }

    fun saveElevenLabsEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_SCHEMA_VERSION, CURRENT_SCHEMA_VERSION)
            .putBoolean(KEY_ELEVENLABS_ENABLED, enabled)
            .apply()
    }

    fun saveGeminiModel(context: Context, model: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_SCHEMA_VERSION, CURRENT_SCHEMA_VERSION)
            .putString(KEY_GEMINI_MODEL, model.trim().ifBlank { "gemini-3.5-flash-lite" })
            .apply()
    }

    fun saveSafetyMode(context: Context, mode: SafetyMode) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_SCHEMA_VERSION, CURRENT_SCHEMA_VERSION)
            .putString(KEY_SAFETY_MODE, mode.name)
            .apply()
    }

    fun saveDarkNeonTheme(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_SCHEMA_VERSION, CURRENT_SCHEMA_VERSION)
            .putBoolean(KEY_DARK_NEON_THEME, enabled)
            .apply()
    }

    fun clampRatio(value: Float): Float {
        if (value.isNaN() || value.isInfinite()) return 0.5f
        return value.coerceIn(0f, 1f)
    }

    fun clampSpeechRate(rate: Float): Float {
        if (rate.isNaN() || rate.isInfinite()) return 0.95f
        return rate.coerceIn(0.75f, 1.35f)
    }
}
