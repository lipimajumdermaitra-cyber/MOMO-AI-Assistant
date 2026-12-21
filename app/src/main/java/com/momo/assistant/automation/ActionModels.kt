package com.momo.assistant.automation

/** A model-proposed action. Every field is revalidated on-device before execution. */
data class ActionStep(
    val type: String,
    val target: String = "",
    val value: String = "",
    val direction: String = "forward",
    val waitMs: Long = 500L,
    val sensitive: Boolean = false,
    val description: String = "",
    /** Visible postcondition required before the executor reports a sensitive tap as verified. */
    val verifyText: String = ""
) {
    fun isSensitiveByContent(): Boolean {
        if (type in setOf(
                "send_whatsapp", "send_email", "make_call", "send_sms",
                "delete_file", "install_apk", "uninstall_app", "run_termux",
                "reply_notification", "share_file"
            )
        ) {
            return true
        }
        val riskyLabels = Regex(
            "\\b(send|follow|like|comment|gif|sticker|share|post|publish|delete|remove|block|unblock|buy|purchase|pay|transfer|submit|confirm|reply)\\b",
            RegexOption.IGNORE_CASE
        )
        val bengaliRiskLabels = listOf(
            "পাঠা", "মেসেজ", "ফলো", "লাইক", "কমেন্ট", "শেয়ার", "শেয়ার",
            "পোস্ট", "ডিলিট", "মুছ", "ব্লক", "কিন", "পেমেন্ট", "টাকা", "ইমেইল", "কল"
        )
        val label = when (type) {
            "tap_text", "tap_text_any", "tap_text_if_missing", "type_text", "tap_first" -> "$target $description"
            else -> ""
        }
        return sensitive || riskyLabels.containsMatchIn(label) ||
            bengaliRiskLabels.any { label.contains(it, ignoreCase = true) }
    }
}

data class ActionPlan(
    val reply: String,
    val emotion: String,
    val requiresConfirmation: Boolean,
    val steps: List<ActionStep>,
    val screenFingerprint: Int = 0,
    val createdAtMillis: Long = System.currentTimeMillis()
) {
    fun needsHumanApproval(userRequest: String): Boolean {
        val riskyIntent = Regex(
            "\\b(send|sent|message|massage|msg|dm|email|mail|call|dial|sms|follow|like|comment|gif|share|shear|post|publish|delete|remove|buy|purchase|pay|payment|transfer|block|unblock|submit|subscribe|unsubscribe)\\b",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(userRequest)
        val bengaliRiskIntent = listOf(
            "পাঠা", "মেসেজ", "বার্তা", "ইমেইল", "মেল", "কল", "ফোন", "ফলো", "লাইক", "কমেন্ট", "শেয়ার", "শেয়ার",
            "পোস্ট", "ডিলিট", "মুছ", "ব্লক", "কেনা", "কিনে", "পেমেন্ট", "টাকা", "সাবস্ক্রাইব"
        ).any { userRequest.contains(it, ignoreCase = true) }
        val romanizedRiskIntent = Regex(
            "\\b(pathao|pathiye|likhe\\s*pathao|follow\\s*koro|like\\s*dao|comment\\s*koro|share\\s*koro|call\\s*koro|email\\s*koro)\\b",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(userRequest)
        return requiresConfirmation || riskyIntent || bengaliRiskIntent || romanizedRiskIntent ||
            steps.any { it.isSensitiveByContent() }
    }

    fun shortSummary(): String = steps.mapIndexed { index, step ->
        val details = step.description.ifBlank { step.type.replace('_', ' ') }
        val targetPreview = step.target.takeIf { it.isNotBlank() }?.let { "\n   Target: $it" }.orEmpty()
        val valuePreview = when {
            step.type == "type_text" && step.value.isNotBlank() -> "\n   Exact text: \"${step.value}\""
            step.type in setOf("send_whatsapp", "send_email", "send_sms") && step.value.isNotBlank() ->
                "\n   Content: \"${step.value.replace("||", " — ")}\""
            step.type == "tap_text_if_missing" && step.value.isNotBlank() ->
                "\n   Skip if already: ${step.value}"
            step.type in setOf("google_search", "youtube_search", "spotify_search", "play_store_search", "open_maps") && step.value.isNotBlank() ->
                "\n   Query: ${step.value}"
            else -> ""
        }
        val verifyPreview = step.verifyText.takeIf { it.isNotBlank() }?.let { "\n   Verify on screen: $it" }.orEmpty()
        "${index + 1}. $details$targetPreview$valuePreview$verifyPreview" + if (step.isSensitiveByContent()) "  [CONFIRM]" else ""
    }.joinToString("\n")
}
