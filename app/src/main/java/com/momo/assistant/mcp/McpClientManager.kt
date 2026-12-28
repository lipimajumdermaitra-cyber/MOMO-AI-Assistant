package com.momo.assistant.mcp

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Optional Model Context Protocol (MCP) client registry & permission gate.
 * External MCP servers are untrusted by default until explicitly approved by the user.
 */
object McpClientManager {
    private const val PREFS_NAME = "momo_mcp_v1"
    private const val KEY_SERVERS = "servers_json"
    private const val KEY_LOGS = "logs_json"

    data class McpServerConfig(
        val id: String,
        val name: String,
        val endpointUrl: String,
        val trusted: Boolean = false,
        val connected: Boolean = false,
        val discoveredTools: List<String> = emptyList()
    )

    fun listServers(context: Context): List<McpServerConfig> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SERVERS, "[]") ?: "[]"
        return importConfigJson(raw)
    }

    fun isValidEndpointUrl(endpointUrl: String): Boolean =
        endpointUrl.trim().startsWith("https://", true) && endpointUrl.trim().length > 10

    fun addServer(context: Context, name: String, endpointUrl: String): Result<McpServerConfig> {
        val cleanUrl = endpointUrl.trim()
        if (!isValidEndpointUrl(cleanUrl)) {
            return Result.failure(IllegalArgumentException("Only HTTPS MCP endpoints are allowed."))
        }
        val config = McpServerConfig(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifBlank { cleanUrl.removePrefix("https://").substringBefore('/') },
            endpointUrl = cleanUrl,
            trusted = false,
            connected = false
        )
        saveServers(context, listServers(context) + config)
        appendLog(context, "Added untrusted MCP server: ${config.name}")
        return Result.success(config)
    }

    fun setTrusted(context: Context, serverId: String, trusted: Boolean) {
        val updated = listServers(context).map {
            if (it.id == serverId) it.copy(trusted = trusted, connected = if (!trusted) false else it.connected) else it
        }
        saveServers(context, updated)
        appendLog(context, "Server $serverId trust set to $trusted")
    }

    fun disconnect(context: Context, serverId: String) {
        val updated = listServers(context).map {
            if (it.id == serverId) it.copy(connected = false) else it
        }
        saveServers(context, updated)
        appendLog(context, "Disconnected MCP server $serverId")
    }

    fun removeServer(context: Context, serverId: String) {
        saveServers(context, listServers(context).filterNot { it.id == serverId })
    }

    fun exportConfigJson(context: Context): String = serializeServers(listServers(context))

    fun importConfigJson(raw: String): List<McpServerConfig> = runCatching {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val toolsArr = obj.optJSONArray("discoveredTools") ?: JSONArray()
                val tools = buildList {
                    for (t in 0 until toolsArr.length()) add(toolsArr.optString(t))
                }.filter { it.isNotBlank() }
                add(
                    McpServerConfig(
                        id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                        name = obj.optString("name"),
                        endpointUrl = obj.optString("endpointUrl"),
                        trusted = obj.optBoolean("trusted", false),
                        connected = obj.optBoolean("connected", false),
                        discoveredTools = tools
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    fun getLogs(context: Context): List<String> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LOGS, "[]") ?: "[]"
        val arr = runCatching { JSONArray(raw) }.getOrElse { JSONArray() }
        return buildList {
            for (i in arr.length() - 1 downTo 0) add(arr.optString(i))
        }
    }

    private fun appendLog(context: Context, message: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val arr = runCatching { JSONArray(prefs.getString(KEY_LOGS, "[]") ?: "[]") }.getOrElse { JSONArray() }
        arr.put(message.take(200))
        val trimmed = JSONArray()
        val start = (arr.length() - 40).coerceAtLeast(0)
        for (i in start until arr.length()) trimmed.put(arr.get(i))
        prefs.edit().putString(KEY_LOGS, trimmed.toString()).apply()
    }

    private fun saveServers(context: Context, list: List<McpServerConfig>) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_SERVERS, serializeServers(list)).apply()
    }

    private fun serializeServers(list: List<McpServerConfig>): String {
        val arr = JSONArray()
        list.forEach { s ->
            arr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("name", s.name)
                    .put("endpointUrl", s.endpointUrl)
                    .put("trusted", s.trusted)
                    .put("connected", s.connected)
                    .put("discoveredTools", JSONArray(s.discoveredTools))
            )
        }
        return arr.toString()
    }
}
