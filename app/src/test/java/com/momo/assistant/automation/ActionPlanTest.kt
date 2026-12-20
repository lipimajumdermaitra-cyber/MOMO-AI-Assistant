package com.momo.assistant.automation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionPlanTest {
    @Test
    fun publicSocialActionRequiresApproval() {
        val plan = ActionPlan(
            reply = "I found the profile.",
            emotion = "thinking",
            requiresConfirmation = false,
            steps = listOf(ActionStep(type = "tap_text", target = "Follow"))
        )
        assertTrue(plan.needsHumanApproval("Open the profile and follow this account"))
    }

    @Test
    fun messageRequestRequiresApproval() {
        val plan = ActionPlan(
            reply = "Ready to send.",
            emotion = "thinking",
            requiresConfirmation = false,
            steps = listOf(ActionStep(type = "type_text", value = "Hi Arjiya"))
        )
        assertTrue(plan.needsHumanApproval("WhatsApp e Arjiya-ke message send koro"))
    }

    @Test
    fun simpleSearchDoesNotRequireApproval() {
        val plan = ActionPlan(
            reply = "Searching.",
            emotion = "working",
            requiresConfirmation = false,
            steps = listOf(ActionStep(type = "youtube_search", value = "lofi music"))
        )
        assertFalse(plan.needsHumanApproval("YouTube e lofi music search koro"))
    }

    @Test
    fun bengaliSocialActionRequiresApproval() {
        val plan = ActionPlan(
            reply = "ঠিক আছে।",
            emotion = "thinking",
            requiresConfirmation = false,
            steps = listOf(ActionStep(type = "tap_text", target = "লাইক দিন"))
        )
        assertTrue(plan.needsHumanApproval("Instagram e post ta like dao"))
        assertTrue(ActionStep(type = "tap_text", target = "মেসেজ পাঠান").isSensitiveByContent())
    }

    @Test
    fun romanizedBengaliMessageCommandRequiresApproval() {
        val plan = ActionPlan(
            reply = "Ready.",
            emotion = "thinking",
            requiresConfirmation = false,
            steps = listOf(ActionStep(type = "type_text", value = "Hi"))
        )
        assertTrue(plan.needsHumanApproval("WhatsApp e message pathao"))
    }

    @Test
    fun searchQueryIsShownInReviewSummary() {
        val plan = ActionPlan(
            reply = "Searching.",
            emotion = "working",
            requiresConfirmation = false,
            steps = listOf(ActionStep(type = "youtube_search", value = "Arijit Singh"))
        )
        assertTrue(plan.shortSummary().contains("Query: Arijit Singh"))
    }

    @Test
    fun exactTypedMessageIsIncludedInReviewSummary() {
        val plan = ActionPlan(
            reply = "Please review this.",
            emotion = "thinking",
            requiresConfirmation = true,
            steps = listOf(ActionStep(type = "type_text", value = "Hi Arjiya, kemon achis?"))
        )
        assertTrue(plan.shortSummary().contains("Hi Arjiya, kemon achis?"))
    }
    @Test
    fun instagramFollowLikeCommentShareRequiresApproval() {
        val plan = ActionPlan(
            reply = "Review Instagram actions.",
            emotion = "thinking",
            requiresConfirmation = false,
            steps = listOf(
                ActionStep(type = "tap_text_if_missing", target = "Follow", value = "Following|Requested", verifyText = "Following|Requested", sensitive = true),
                ActionStep(type = "tap_text_if_missing", target = "Like", value = "Unlike|Unlike post", verifyText = "Unlike|Unlike post", sensitive = true),
                ActionStep(type = "tap_text", target = "Post", verifyText = "hi", sensitive = true)
            )
        )
        assertTrue(plan.needsHumanApproval("Open Instagram, follow, like, share and comment hi"))
        assertTrue(plan.steps[0].isSensitiveByContent())
        assertTrue(plan.steps[1].isSensitiveByContent())
    }

    @Test
    fun verificationPostconditionAppearsInReviewSummary() {
        val plan = ActionPlan(
            reply = "Ready to follow.",
            emotion = "thinking",
            requiresConfirmation = true,
            steps = listOf(ActionStep(
                type = "tap_text_if_missing",
                target = "Follow",
                value = "Following|Requested",
                verifyText = "Following|Requested",
                sensitive = true
            ))
        )
        assertTrue(plan.shortSummary().contains("Verify on screen: Following|Requested"))
    }

    @Test
    fun bengaliShareIntentRequiresApproval() {
        val plan = ActionPlan(
            reply = "শেয়ার করার আগে দেখে নাও।",
            emotion = "thinking",
            requiresConfirmation = false,
            steps = listOf(ActionStep(type = "tap_text", target = "Send", sensitive = true, verifyText = "Sent"))
        )
        assertTrue(plan.needsHumanApproval("বন্ধুদের সাথে শেয়ার করে দাও"))
    }

    @Test
    fun visibleDescriptionCanMarkIconTapAsSensitive() {
        val iconTap = ActionStep(
            type = "tap_text",
            target = "heart icon",
            description = "Like this Reel",
            verifyText = "Unlike",
            sensitive = false
        )
        assertTrue(iconTap.isSensitiveByContent())
    }

    @Test
    fun commonShareTypoStillRequiresApproval() {
        val plan = ActionPlan("Ready", "thinking", false, emptyList())
        assertTrue(plan.needsHumanApproval("Instagram e reel ta shear koro"))
    }

    @Test
    fun nativeWhatsAppEmailCallSmsAlwaysRequireApproval() {
        assertTrue(ActionStep(type = "send_whatsapp", target = "Rahul", value = "Hi").isSensitiveByContent())
        assertTrue(ActionStep(type = "send_email", target = "a@b.com", value = "Sub||Body").isSensitiveByContent())
        assertTrue(ActionStep(type = "make_call", target = "Rahul").isSensitiveByContent())
        assertTrue(ActionStep(type = "send_sms", target = "Rahul", value = "Hi").isSensitiveByContent())
        assertTrue(ActionStep(type = "tap_text", target = "GIF", description = "Send haha gif").isSensitiveByContent())

        val waPlan = ActionPlan("Sending WhatsApp", "working", false, listOf(ActionStep(type = "send_whatsapp", target = "Rahul", value = "Hi")))
        assertTrue(waPlan.needsHumanApproval("whatsapp rahul hi"))
        assertTrue(waPlan.shortSummary().contains("[CONFIRM]"))
    }

    @Test
    fun deviceSettingAndPetActionDoNotRequireApproval() {
        val plan = ActionPlan(
            reply = "Opening Wi-Fi settings",
            emotion = "happy",
            requiresConfirmation = false,
            steps = listOf(ActionStep(type = "device_setting", target = "wifi"))
        )
        assertFalse(plan.needsHumanApproval("open wifi settings"))
    }
}
