package com.momo.assistant.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Live GitHub Repository (30,000+ / public catalog) & Web Knowledge search client
 * for ChatGPT / SkyDive-grade in-app research.
 */
object WebKnowledgeClient {

    data class RepoResult(
        val fullName: String,
        val description: String,
        val stars: Int,
        val language: String,
        val url: String
    )

    suspend fun searchGitHubRepos(query: String, limit: Int = 5): Result<List<RepoResult>> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isBlank()) return@withContext Result.failure(IllegalArgumentException("Search query empty."))
        runCatching {
            val encoded = URLEncoder.encode(clean, "UTF-8")
            val endpoint = "https://api.github.com/search/repositories?q=$encoded&sort=stars&order=desc&per_page=$limit"
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 12_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "MOMO-AI-Assistant-Android/1.5.1")
            }
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            conn.disconnect()
            if (code !in 200..299) throw IllegalStateException("GitHub API HTTP $code")

            val items = JSONObject(body).optJSONArray("items") ?: return@runCatching emptyList()
            buildList {
                for (i in 0 until items.length()) {
                    val obj = items.optJSONObject(i) ?: continue
                    add(
                        RepoResult(
                            fullName = obj.optString("full_name"),
                            description = obj.optString("description", "No description").take(140),
                            stars = obj.optInt("stargazers_count", 0),
                            language = obj.optString("language", "Code").ifBlank { "Code" },
                            url = obj.optString("html_url")
                        )
                    )
                }
            }
        }
    }

    suspend fun searchWebSummary(query: String): Result<String> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isBlank()) return@withContext Result.failure(IllegalArgumentException("Query empty."))
        runCatching {
            val encoded = URLEncoder.encode(clean, "UTF-8")
            val ddgUrl = "https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1"
            val conn = (URL(ddgUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 12_000
                setRequestProperty("User-Agent", "MOMO-AI-Assistant-Android/1.5.1")
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()
            val json = JSONObject(body)
            val abstractText = json.optString("AbstractText").trim()
            val heading = json.optString("Heading").trim()
            val answer = json.optString("Answer").trim()
            val related = buildList {
                val arr = json.optJSONArray("RelatedTopics")
                if (arr != null) {
                    for (i in 0 until minOf(4, arr.length())) {
                        val t = arr.optJSONObject(i)?.optString("Text")?.trim().orEmpty()
                        if (t.isNotBlank()) add("• $t")
                    }
                }
            }
            buildString {
                if (heading.isNotBlank()) appendLine("**$heading**")
                if (answer.isNotBlank()) appendLine(answer)
                if (abstractText.isNotBlank()) appendLine(abstractText)
                if (related.isNotEmpty()) {
                    appendLine("\nRelated:")
                    related.forEach { appendLine(it) }
                }
                if (isBlank()) append("Direct instant answer paoa jayni — Gemini AI knowledge use kora hochhe.")
            }.trim()
        }
    }
}
