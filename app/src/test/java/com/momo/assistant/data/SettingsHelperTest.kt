package com.momo.assistant.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsHelperTest {

    @Test
    fun clampRatioHandlesOutOfBoundsAndNonFinite() {
        assertEquals(0f, AssistantSettings.clampRatio(-0.5f), 0.0001f)
        assertEquals(1f, AssistantSettings.clampRatio(2.3f), 0.0001f)
        assertEquals(0.5f, AssistantSettings.clampRatio(Float.NaN), 0.0001f)
        assertEquals(0.5f, AssistantSettings.clampRatio(Float.POSITIVE_INFINITY), 0.0001f)
        assertEquals(0.42f, AssistantSettings.clampRatio(0.42f), 0.0001f)
    }

    @Test
    fun clampSpeechRateStaysInSafeRange() {
        assertEquals(0.75f, AssistantSettings.clampSpeechRate(0.1f), 0.0001f)
        assertEquals(1.35f, AssistantSettings.clampSpeechRate(3.0f), 0.0001f)
        assertEquals(0.95f, AssistantSettings.clampSpeechRate(Float.NaN), 0.0001f)
        assertEquals(1.05f, AssistantSettings.clampSpeechRate(1.05f), 0.0001f)
    }
}
