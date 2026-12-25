package com.momo.assistant

import com.momo.assistant.notifications.NotificationRuleEngine
import com.momo.assistant.tasks.RoutinesManager
import com.momo.assistant.update.AppUpdateManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReferenceFeaturesTest {

    @Test
    fun routinesExtractAndFillVariablesCleanly() {
        val tpl = "open instagram search {handle} follow and comment {comment}"
        val vars = RoutinesManager.extractVariables(tpl)
        assertEquals(listOf("handle", "comment"), vars)

        val filled = RoutinesManager.fillTemplate(
            tpl,
            mapOf("handle" to "@ristar", "comment" to "hello")
        )
        assertEquals("open instagram search @ristar follow and comment hello", filled)
        assertTrue(RoutinesManager.builtInSamples.size >= 3)
    }

    @Test
    fun notificationRuleEngineMatchesAppAndKeyword() {
        val rules = listOf(
            NotificationRuleEngine.NotificationRule(
                id = "r1",
                name = "Shop Hours",
                appKeyword = "whatsapp",
                textKeyword = "hours",
                replyTemplate = "We are open 9 AM to 9 PM!",
                mode = NotificationRuleEngine.RuleMode.ASK_FIRST,
                enabled = true
            ),
            NotificationRuleEngine.NotificationRule(
                id = "r2",
                name = "Disabled Rule",
                appKeyword = "gmail",
                textKeyword = "invoice",
                replyTemplate = "Received",
                enabled = false
            )
        )

        val hit = NotificationRuleEngine.findMatchingRule(
            rules,
            appLabel = "WhatsApp",
            packageName = "com.whatsapp",
            title = "Customer",
            text = "What are your opening hours?"
        )
        assertNotNull(hit)
        assertEquals("r1", hit?.id)

        val miss = NotificationRuleEngine.findMatchingRule(
            rules,
            appLabel = "Gmail",
            packageName = "com.google.android.gm",
            title = "Billing",
            text = "Your invoice is ready"
        )
        assertNull(miss)
    }

    @Test
    fun appUpdateManagerComparesSemanticVersionsCorrectly() {
        assertTrue(AppUpdateManager.isNewerVersion("1.6.0", "1.6.1"))
        assertTrue(AppUpdateManager.isNewerVersion("v1.5.1", "v1.6.0"))
        assertFalse(AppUpdateManager.isNewerVersion("1.6.0", "1.6.0"))
        assertFalse(AppUpdateManager.isNewerVersion("1.6.0", "1.5.9"))
    }
}
