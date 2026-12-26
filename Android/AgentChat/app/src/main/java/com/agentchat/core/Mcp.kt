package com.agentchat.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

data class McpTool(val server: McpServer, val name: String, val description: String, val schema: JsonObject)

/** Настоящие MCP-коннекторы (Streamable HTTP / JSON-RPC). Инструменты отдаются самой ИИ через API. */
class McpClient(private var server: McpServer) {
    private var session: String? = null
    private var nextId = 1
    private var ready = false

    private fun post(payload: JsonObject, expectResponse: Boolean): JsonObject? {
        val b = Request.Builder().url(server.url)
            .header("Accept", "application/json, text/event-stream")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
        if (server.oauthToken.isNotBlank()) b.header("Authorization", "Bearer ${server.oauthToken}")
        else if (server.headerValue.isNotBlank()) b.header(server.headerName.ifBlank { "Authorization" }, server.headerValue)
        session?.let { b.header("Mcp-Session-Id", it) }
        Api.http.newCall(b.build()).execute().use { r ->
            r.header("Mcp-Session-Id")?.let { session = it }
            val text = r.body?.string().orEmpty()
            if (r.code == 401) error("401: нужна авторизация — нажмите «Войти» у коннектора")
            if (!r.isSuccessful) error("MCP HTTP ${r.code}: ${text.take(300)}")
            if (!expectResponse || text.isBlank()) return null
            val json = if (r.header("Content-Type").orEmpty().contains("event-stream")) {
                text.lineSequence().filter { it.startsWith("data:") }.map { it.removePrefix("data:").trim() }
                    .lastOrNull { it.isNotEmpty() } ?: return null
            } else text
            val o = AppJson.parseToJsonElement(json).jsonObject
            o["error"]?.let { error(it.toString().take(300)) }
            return o["result"]?.jsonObject
        }
    }

    private fun rpc(method: String, params: JsonObject = buildJsonObject {}): JsonObject? =
        post(buildJsonObject {
            put("jsonrpc", "2.0"); put("id", nextId++); put("method", method); put("params", params)
        }, true)

    /** Обновляет OAuth-токен, если он скоро истечёт. */
    private fun ensureToken() {
        if (server.oauthToken.isBlank() || server.oauthRefresh.isBlank()) return
        if (server.oauthExpires == 0L || server.oauthExpires > System.currentTimeMillis() + 60_000) return
        McpOAuth.refresh(server)?.let { server = it; McpHub.onUpdate?.invoke(it) }
    }

    private fun init() {
        ensureToken()
        if (ready) return
        rpc("initialize", buildJsonObject {
            put("protocolVersion", "2025-03-26")
            put("capabilities", buildJsonObject {})
            put("clientInfo", buildJsonObject { put("name", "AgentChat"); put("version", "1.0") })
        })
        post(buildJsonObject { put("jsonrpc", "2.0"); put("method", "notifications/initialized") }, false)
        ready = true
    }

    suspend fun tools(): Result<List<McpTool>> = withContext(Dispatchers.IO) {
        runCatching {
            init()
            val arr = rpc("tools/list")?.get("tools")?.jsonArray ?: JsonArray(emptyList())
            arr.map {
                val o = it.jsonObject
                McpTool(
                    server,
                    o["name"]!!.jsonPrimitive.content,
                    o["description"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    o["inputSchema"] as? JsonObject ?: buildJsonObject { put("type", "object") },
                )
            }
        }
    }

    suspend fun call(tool: String, args: JsonObject): String = withContext(Dispatchers.IO) {
        runCatching {
            init()
            val res = rpc("tools/call", buildJsonObject { put("name", tool); put("arguments", args) })
            res?.get("content")?.jsonArray?.joinToString("\n") {
                it.jsonObject["text"]?.jsonPrimitive?.contentOrNull ?: it.toString()
            } ?: res.toString()
        }.getOrElse { "Ошибка MCP: ${it.message}" }
    }
}

object McpHub {
    private val clients = HashMap<String, McpClient>()
    /** Вызывается, когда токен обновился — ChatVM сохраняет его в настройках. */
    var onUpdate: ((McpServer) -> Unit)? = null
    fun client(s: McpServer) = clients.getOrPut(s.id + s.url + s.headerValue + s.oauthToken) { McpClient(s) }
}
