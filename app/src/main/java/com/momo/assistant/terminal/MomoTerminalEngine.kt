package com.momo.assistant.terminal

import android.content.Context
import com.momo.assistant.ai.AiProviderRegistry
import com.momo.assistant.ai.AiRequest
import com.momo.assistant.data.MomoDiagnosticsLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Sandboxed in-app terminal & AI coding agent (inspired by Antigravity / Claude Code).
 *
 * All shell commands execute strictly via non-root `/system/bin/sh` with working directory
 * scoped to the app's private workspace (`filesDir/momo_workspace`).
 * Secrets are automatically redacted from output before display.
 */
object MomoTerminalEngine {
    private const val WORKSPACE_DIR_NAME = "momo_workspace"
    private const val MAX_OUTPUT_CHARS = 12_000
    private const val COMMAND_TIMEOUT_SECONDS = 15L

    enum class EntryKind { PROMPT, OUTPUT, ERROR, AI, SYSTEM }

    data class TerminalEntry(
        val kind: EntryKind,
        val text: String
    )

    data class CommandResult(
        val exitCode: Int,
        val output: String,
        val cwd: File
    )

    private val blockedCommandPatterns = listOf(
        Regex("\\brm\\s+-[rRfF]*\\s+/(\\s|$)"),
        Regex("\\bsu\\b"),
        Regex("\\bmkfs\\b"),
        Regex("\\bdd\\s+if="),
        Regex("\\breboot\\b"),
        Regex("\\bshutdown\\b"),
        Regex("\\bchmod\\s+777\\s+/")
    )

    fun workspaceRoot(context: Context): File {
        val dir = File(context.filesDir, WORKSPACE_DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun isDangerousCommand(command: String): Boolean {
        val clean = command.trim()
        return blockedCommandPatterns.any { it.containsMatchIn(clean) }
    }

    fun resolveSafeCdTarget(root: File, current: File, targetArg: String): File? {
        val arg = targetArg.trim()
        if (arg.isEmpty() || arg == "~") return root
        val candidate = if (arg.startsWith("/")) File(arg) else File(current, arg)
        val canonicalRoot = root.canonicalFile
        val canonicalCandidate = candidate.canonicalFile
        val insideWorkspace = canonicalCandidate == canonicalRoot ||
            canonicalCandidate.path.startsWith(canonicalRoot.path + File.separator)
        return if (insideWorkspace && canonicalCandidate.exists() && canonicalCandidate.isDirectory) {
            canonicalCandidate
        } else {
            null
        }
    }

    fun formatRelativeCwd(root: File, cwd: File): String {
        val rootPath = root.canonicalPath
        val cwdPath = cwd.canonicalPath
        return if (cwdPath == rootPath) {
            "~/momo_workspace"
        } else {
            "~/momo_workspace/" + cwdPath.removePrefix(rootPath + File.separator)
        }
    }

    fun listWorkspaceSummary(root: File, limit: Int = 25): String {
        if (!root.exists()) return "(empty)"
        val files = root.walkTopDown().maxDepth(3)
            .filter { it != root }
            .take(limit)
            .map { file ->
                val rel = file.relativeTo(root).path
                if (file.isDirectory) "$rel/" else "$rel (${file.length()}B)"
            }
            .toList()
        return if (files.isEmpty()) "(empty workspace)" else files.joinToString("\n")
    }

    fun writeWorkspaceFile(root: File, relativePath: String, content: String): Result<File> {
        val clean = relativePath.trim().trimStart('/').replace("..", "")
        if (clean.isBlank()) return Result.failure(IllegalArgumentException("Filename is empty."))
        val target = File(root, clean).canonicalFile
        val canonicalRoot = root.canonicalFile
        if (!target.path.startsWith(canonicalRoot.path + File.separator)) {
            return Result.failure(SecurityException("Path escapes workspace sandbox."))
        }
        return runCatching {
            target.parentFile?.mkdirs()
            target.writeText(content, Charsets.UTF_8)
            target
        }
    }

    suspend fun executeCommand(
        context: Context,
        currentDir: File,
        rawCommand: String
    ): CommandResult = withContext(Dispatchers.IO) {
        val root = workspaceRoot(context)
        val cmd = rawCommand.trim()
        if (cmd.isEmpty()) return@withContext CommandResult(0, "", currentDir)

        if (isDangerousCommand(cmd)) {
            MomoDiagnosticsLog.record("TERM_BLOCK", "Blocked dangerous command")
            return@withContext CommandResult(
                exitCode = 126,
                output = "Blocked for safety: dangerous system command is not allowed inside the sandbox.",
                cwd = currentDir
            )
        }

        if (cmd == "pwd") {
            return@withContext CommandResult(0, formatRelativeCwd(root, currentDir), currentDir)
        }

        if (cmd == "cd" || cmd.startsWith("cd ")) {
            val arg = cmd.removePrefix("cd").trim()
            val nextDir = resolveSafeCdTarget(root, currentDir, arg)
                ?: return@withContext CommandResult(
                    1,
                    "cd: directory not found or outside workspace sandbox: $arg",
                    currentDir
                )
            return@withContext CommandResult(0, formatRelativeCwd(root, nextDir), nextDir)
        }

        runCatching {
            val process = ProcessBuilder("/system/bin/sh", "-c", cmd)
                .directory(currentDir)
                .redirectErrorStream(true)
                .start()

            val finished = process.waitFor(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                return@runCatching CommandResult(
                    exitCode = 124,
                    output = "Command timed out after ${COMMAND_TIMEOUT_SECONDS}s.",
                    cwd = currentDir
                )
            }

            val rawOutput = process.inputStream.bufferedReader().use { it.readText() }
            val safeOutput = MomoDiagnosticsLog.redact(rawOutput).take(MAX_OUTPUT_CHARS).trimEnd()
            MomoDiagnosticsLog.record("TERM", "cmd exit=${process.exitValue()}")
            CommandResult(process.exitValue(), safeOutput, currentDir)
        }.getOrElse { err ->
            val msg = MomoDiagnosticsLog.redact(err.message ?: "Command failed.")
            CommandResult(1, "Error: $msg", currentDir)
        }
    }

    /**
     * AI Coding Agent helper (Antigravity / Claude Code style).
     * Uses MOMO's configured AI provider (Gemini + Groq fallback) with workspace context
     * and can optionally create files requested by the user inside `momo_workspace`.
     */
    suspend fun askCodingAgent(
        context: Context,
        currentDir: File,
        userPrompt: String,
        recentLog: String
    ): Pair<String, List<String>> = withContext(Dispatchers.IO) {
        val root = workspaceRoot(context)
        val tree = listWorkspaceSummary(root)
        val instructions = """
            You are MOMO Code Agent inside an Android sandboxed terminal (${formatRelativeCwd(root, currentDir)}),
            working like Google Antigravity / Claude Code.
            Respond concisely with actionable guidance or create/update files using `create_file` steps when asked.
            Only use safe, non-root shell commands inside the workspace. Never suggest `su`, `rm -rf /`, or secrets.
            WORKSPACE FILES:
            $tree
            RECENT TERMINAL LOG:
            ${recentLog.take(1800)}
        """.trimIndent()

        val response = AiProviderRegistry.planWithFallback(
            context,
            AiRequest(
                userText = userPrompt,
                visibleScreenText = tree,
                conversationContext = "MODE: IN-APP TERMINAL CODING AGENT",
                plannerInstructions = instructions,
                maxSteps = 5
            )
        )

        val createdFiles = mutableListOf<String>()
        for (step in response.plan.steps) {
            if (step.type == "create_file" && step.target.isNotBlank() && step.value.isNotBlank()) {
                writeWorkspaceFile(root, step.target, step.value).onSuccess { f ->
                    createdFiles += f.relativeTo(root).path
                }
            }
        }
        val reply = buildString {
            append(response.plan.reply.ifBlank { "Done." })
            if (createdFiles.isNotEmpty()) {
                append("\n\nCreated/updated in workspace:\n")
                createdFiles.forEach { appendLine("• $it") }
            }
        }.trim()
        reply to createdFiles
    }
}
