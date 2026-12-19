package com.momo.assistant.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.momo.assistant.R

/**
 * Low-latency native SoundPool player for MOMO's original synthesized UI/voice sound effects.
 * Respects user mute/enabled settings and fails silently on devices without audio output.
 */
class MomoSfxPlayer(context: Context) {
    enum class Cue {
        START, STOP, LISTENING, VOICE_STOP, RECOGNIZED, VOICE_ERROR,
        RESPONSE, SENT, SUCCESS, ERROR, CLICK, WAKE
    }

    private val appContext = context.applicationContext
    private var pool: SoundPool? = null
    private val loadedIds = mutableMapOf<Cue, Int>()
    @Volatile var enabled: Boolean = true
    @Volatile var volume: Float = 0.55f

    init {
        runCatching {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            pool = SoundPool.Builder()
                .setMaxStreams(3)
                .setAudioAttributes(attrs)
                .build()
                .also { sp ->
                    loadedIds[Cue.START] = sp.load(appContext, R.raw.momo_sfx_start, 1)
                    loadedIds[Cue.STOP] = sp.load(appContext, R.raw.momo_sfx_stop, 1)
                    loadedIds[Cue.LISTENING] = sp.load(appContext, R.raw.momo_sfx_listening, 1)
                    loadedIds[Cue.VOICE_STOP] = sp.load(appContext, R.raw.momo_sfx_voice_stop, 1)
                    loadedIds[Cue.RECOGNIZED] = sp.load(appContext, R.raw.momo_sfx_recognized, 1)
                    loadedIds[Cue.VOICE_ERROR] = sp.load(appContext, R.raw.momo_sfx_voice_error, 1)
                    loadedIds[Cue.RESPONSE] = sp.load(appContext, R.raw.momo_sfx_response, 1)
                    loadedIds[Cue.SENT] = sp.load(appContext, R.raw.momo_sfx_sent, 1)
                    loadedIds[Cue.SUCCESS] = sp.load(appContext, R.raw.momo_sfx_success, 1)
                    loadedIds[Cue.ERROR] = sp.load(appContext, R.raw.momo_sfx_error, 1)
                    loadedIds[Cue.CLICK] = sp.load(appContext, R.raw.momo_sfx_click, 1)
                    loadedIds[Cue.WAKE] = sp.load(appContext, R.raw.momo_sfx_wake, 1)
                }
        }
    }

    fun play(cue: Cue) {
        if (!enabled) return
        val soundId = loadedIds[cue] ?: return
        val v = volume.coerceIn(0f, 1f)
        if (v <= 0.01f) return
        runCatching { pool?.play(soundId, v, v, 1, 0, 1f) }
    }

    fun release() {
        runCatching { pool?.release() }
        pool = null
        loadedIds.clear()
    }
}
