package com.momo.assistant.catalog

/**
 * Sandboxed Markdown skill codec for importing and exporting user-defined MOMO skills.
 * Never executes arbitrary shell/code blocks automatically.
 */
object SkillMarkdownCodec {
    data class MarkdownSkill(
        val name: String,
        val description: String,
        val triggers: List<String>,
        val requiredTools: List<String>,
        val permissions: List<String>,
        val instructions: String,
        val expectedResult: String,
        val errorHandling: String
    )

    fun exportToMarkdown(skill: MarkdownSkill): String = buildString {
        appendLine("# ${skill.name}")
        appendLine()
        appendLine("## Description")
        appendLine(skill.description)
        appendLine()
        appendLine("## Triggers")
        skill.triggers.forEach { appendLine("- $it") }
        appendLine()
        appendLine("## Required Tools")
        skill.requiredTools.forEach { appendLine("- $it") }
        appendLine()
        appendLine("## Permissions")
        skill.permissions.forEach { appendLine("- $it") }
        appendLine()
        appendLine("## Instructions")
        appendLine(skill.instructions)
        appendLine()
        appendLine("## Expected Result")
        appendLine(skill.expectedResult)
        appendLine()
        appendLine("## Error Handling")
        appendLine(skill.errorHandling)
    }.trim()

    fun parseFromMarkdown(markdown: String): Result<MarkdownSkill> {
        val lines = markdown.lines()
        val name = lines.firstOrNull { it.startsWith("# ") }?.removePrefix("# ")?.trim().orEmpty()
        if (name.isBlank()) {
            return Result.failure(IllegalArgumentException("Markdown skill must start with '# <Skill Name>'."))
        }

        val sections = mutableMapOf<String, MutableList<String>>()
        var currentSection = ""
        for (line in lines) {
            if (line.startsWith("## ")) {
                currentSection = line.removePrefix("## ").trim().lowercase()
                sections.putIfAbsent(currentSection, mutableListOf())
            } else if (currentSection.isNotBlank()) {
                sections[currentSection]?.add(line)
            }
        }

        fun listSection(key: String): List<String> =
            sections[key].orEmpty()
                .map { it.trim().removePrefix("- ").removePrefix("* ").trim() }
                .filter { it.isNotBlank() }

        fun textSection(key: String): String =
            sections[key].orEmpty().joinToString("\n").trim()

        return Result.success(
            MarkdownSkill(
                name = name,
                description = textSection("description"),
                triggers = listSection("triggers"),
                requiredTools = listSection("required tools"),
                permissions = listSection("permissions"),
                instructions = textSection("instructions"),
                expectedResult = textSection("expected result"),
                errorHandling = textSection("error handling")
            )
        )
    }
}
