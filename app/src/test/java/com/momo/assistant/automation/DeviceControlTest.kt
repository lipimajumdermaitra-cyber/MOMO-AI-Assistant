package com.momo.assistant.automation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceControlTest {

    @Test
    fun deviceSettingsCatalogCoversCoreControls() {
        val required = listOf("wifi", "bluetooth", "display", "sound", "battery", "location", "storage", "accessibility")
        required.forEach { key ->
            assertTrue("Missing device setting key: $key", DeviceControl.settingsActions.containsKey(key))
        }
    }

    @Test
    fun knownAppCatalogIncludesMajorApps() {
        val required = listOf("instagram", "whatsapp", "youtube", "spotify", "gmail", "chrome", "maps")
        required.forEach { app ->
            assertTrue("Missing app package mapping: $app", DeviceControl.knownAppPackages.containsKey(app))
        }
    }

    @Test
    fun actionExecutorAllowlistIncludesNativeAndScreenPrimitives() {
        val expected = listOf(
            "send_whatsapp", "send_email", "make_call", "send_sms",
            "device_setting", "media_control", "set_alarm", "set_timer",
            "toggle_flashlight", "find_file", "global_action", "pet_action",
            "tap_first", "type_and_submit"
        )
        expected.forEach { type ->
            assertTrue("Missing step type in allowlist: $type", type in ActionExecutor.allowedTypes)
        }
        assertFalse("Arbitrary shell execution must never be allowed", "shell" in ActionExecutor.allowedTypes)
    }
}
