package com.momo.assistant

import com.momo.assistant.ai.AiProviderRegistry
import com.momo.assistant.ai.GeminiProvider
import com.momo.assistant.ai.GroqFallbackProvider
import com.momo.assistant.automation.engine.UIHierarchyParser
import com.momo.assistant.automation.engine.UiElement
import com.momo.assistant.catalog.SkillMarkdownCodec
import com.momo.assistant.data.MomoDiagnosticsLog
import com.momo.assistant.data.SafetyMode
import com.momo.assistant.mcp.McpClientManager
import com.momo.assistant.memory.MemoryStore
import com.momo.assistant.state.AssistantState
import com.momo.assistant.state.AssistantStateMachine
import com.momo.assistant.tools.ToolRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutonomyUpgradeTest {

    @Test
    fun assistantStateSupportsPlanningAndExecuting() {
        assertEquals(
            AssistantState.PLANNING,
            AssistantStateMachine.transition(AssistantState.THINKING, AssistantState.PLANNING)
        )
        assertEquals(
            AssistantState.EXECUTING,
            AssistantStateMachine.transition(AssistantState.PLANNING, AssistantState.EXECUTING)
        )
        assertTrue(AssistantState.PLANNING.isActiveVoiceOrAi)
        assertTrue(AssistantState.EXECUTING.isActiveVoiceOrAi)
    }

    @Test
    fun safetyModeDefaultsAndParsesCleanly() {
        assertEquals(SafetyMode.OBSERVE, SafetyMode.fromName("observe"))
        assertEquals(SafetyMode.AUTONOMOUS, SafetyMode.fromName("AUTONOMOUS"))
        assertEquals(SafetyMode.ASSISTED, SafetyMode.fromName("unknown"))
    }

    @Test
    fun geminiProviderDefaultsToConfiguredModelAndAnalyzesErrors() {
        val provider = GeminiProvider()
        assertEquals("gemini-3.5-flash-lite", provider.defaultModel)
        assertTrue(AiProviderRegistry.availableGeminiModels.contains("gemini-3.5-flash-lite"))
        assertTrue(provider.analyzeFailure(IllegalStateException("HTTP 401")).contains("authentication"))
        assertTrue(provider.analyzeFailure(IllegalStateException("HTTP 429")).contains("Rate limit"))
    }

    @Test
    fun uiHierarchyParserSummarizesInteractiveNodes() {
        val summary = UIHierarchyParser.summarizeElements(
            listOf(
                UiElement("Search", "", "id/search", "TextView", clickable = true, editable = false, scrollable = false, bounds = "0,0-100,50"),
                UiElement("", "Comment box", "id/comment", "EditText", clickable = true, editable = true, scrollable = false, bounds = "0,100-500,160")
            )
        )
        assertTrue(summary.contains("[tap] Search"))
        assertTrue(summary.contains("[tap,input] Comment box"))
    }

    @Test
    fun toolRegistryExposesExpectedCategories() {
        val names = ToolRegistry.catalog.map { it.name }.toSet()
        assertTrue(names.contains("screen.read"))
        assertTrue(names.contains("ui.tap"))
        assertTrue(names.contains("app.launch"))
        assertTrue(names.contains("memory.store"))
        assertTrue(names.contains("task.schedule"))
        assertTrue(ToolRegistry.catalog.size >= 25)
    }

    @Test
    fun skillMarkdownCodecRoundTripsCleanly() {
        val skill = SkillMarkdownCodec.MarkdownSkill(
            name = "Morning Briefing",
            description = "Read unread notifications and weather.",
            triggers = listOf("morning briefing", "start my day"),
            requiredTools = listOf("notification.read", "browser.search"),
            permissions = listOf("Notification Access"),
            instructions = "Read recent notifications and summarize.",
            expectedResult = "Spoken morning summary.",
            errorHandling = "Ask user to enable Notification Access if disabled."
        )
        val md = SkillMarkdownCodec.exportToMarkdown(skill)
        val parsed = SkillMarkdownCodec.parseFromMarkdown(md).getOrThrow()
        assertEquals(skill.name, parsed.name)
        assertEquals(skill.triggers, parsed.triggers)
        assertEquals(skill.requiredTools, parsed.requiredTools)
    }

    @Test
    fun memoryStoreBlocksSecretsAndOtps() {
        assertTrue(MemoryStore.containsSensitiveSecret("My OTP is 491820"))
        assertTrue(MemoryStore.containsSensitiveSecret("password=hunter2"))
        assertTrue(MemoryStore.containsSensitiveSecret("sk_1234567890abcdef"))
        assertFalse(MemoryStore.containsSensitiveSecret("User prefers dark neon theme and Bengali voice."))
    }

    @Test
    fun diagnosticsLogRedactsSecretsAndKeepsBoundedTrace() {
        MomoDiagnosticsLog.clear()
        MomoDiagnosticsLog.record("AI", "Used key sk_secret1234567890 and gsk_abcdefghijklmnop")
        val summary = MomoDiagnosticsLog.exportSummary(5)
        assertFalse(summary.contains("sk_secret1234567890"))
        assertFalse(summary.contains("gsk_abcdefghijklmnop"))
        assertTrue(summary.contains("[REDACTED]"))
        assertEquals("groq", GroqFallbackProvider().providerId)
    }

    @Test
    fun mcpClientManagerEnforcesHttpsAndUntrustedDefault() {
        assertTrue(McpClientManager.isValidEndpointUrl("https://mcp.example.com/sse"))
        assertFalse(McpClientManager.isValidEndpointUrl("http://insecure.example.com"))
        val server = McpClientManager.McpServerConfig(
            id = "m1",
            name = "Local MCP",
            endpointUrl = "https://mcp.example.com"
        )
        assertFalse(server.trusted)
        assertFalse(server.connected)
    }
}
