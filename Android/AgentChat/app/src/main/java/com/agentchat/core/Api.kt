package com.agentchat.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/** OpenAI-совместимый клиент (OpenAI, OpenRouter, DeepSeek, Groq, Mistral, Ollama, Anthropic /v1 compat, Gemini compat…). */
object Api {
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(300, TimeUnit.SECONDS)
        .build()

    private fun base(url: String) = url.trim().trimEnd('/')

    private fun auth(b: Request.Builder, key: String): Request.Builder =
        if (key.isNotBlank()) b.header("Authorization", "Bearer $key") else b

    /** Загрузка списка моделей по ссылке и ключу. */
    suspend fun listModels(baseUrl: String, apiKey: String): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = auth(Request.Builder().url(base(baseUrl) + "/models"), apiKey).build()
            http.newCall(req).execute().use { r ->
                val text = r.body?.string().orEmpty()
                check(r.isSuccessful) { "HTTP ${r.code}: ${text.take(300)}" }
                val j = AppJson.parseToJsonElement(text).jsonObject
                val arr = (j["data"] ?: j["models"])?.jsonArray ?: error("Нет списка моделей в ответе")
                arr.mapNotNull {
                    val o = it as? JsonObject
                    (o?.get("id") ?: o?.get("name"))?.jsonPrimitive?.content?.removePrefix("models/")
                }.sorted()
            }
        }
    }

    sealed interface Delta {
        data class Text(val s: String) : Delta
        data class Reasoning(val s: String) : Delta
        data class Tool(val index: Int, val id: String?, val name: String?, val args: String?) : Delta
    }

    /** Стриминг: каждый кусок приходит в onDelta сразу. Бросает исключение при HTTP-ошибке. */
    suspend fun stream(
        p: ModelProfile,
        messages: JsonArray,
        tools: JsonArray,
        effort: String,
        onDelta: (Delta) -> Unit,
        onUsage: (Usage) -> Unit = {},
    ) = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("model", p.model)
            put("stream", true)
            put("stream_options", buildJsonObject { put("include_usage", true) })
            put("messages", messages)
            if (tools.isNotEmpty()) put("tools", tools)
            if (p.isDeepSeek) {
                // DeepSeek: переключатель размышления и уровень усилия (поля верхнего уровня, как extra_body в SDK)
                if (effort == "off") put("thinking", buildJsonObject { put("type", "disabled") })
                else {
                    put("thinking", buildJsonObject { put("type", "enabled") })
                    put("reasoning_effort", effort)
                }
            }
        }.toString()
        val req = auth(Request.Builder().url(base(p.baseUrl) + "/chat/completions"), p.apiKey)
            .post(body.toRequestBody("application/json".toMediaType())).build()
        val call = http.newCall(req)
        currentCoroutineContext()[Job]?.invokeOnCompletion { call.cancel() }
        try {
            call.execute().use { r ->
                if (!r.isSuccessful) error("HTTP ${r.code}: ${r.body?.string().orEmpty().take(500)}")
                val src = r.body!!.source()
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val line = src.readUtf8Line() ?: break
                    if (!line.startsWith("data:")) continue
                    val data = line.removePrefix("data:").trim()
                    if (data == "[DONE]") break
                    if (data.isEmpty()) continue
                    val j = runCatching { AppJson.parseToJsonElement(data).jsonObject }.getOrNull() ?: continue
                    j["error"]?.let { error(it.toString().take(500)) }
                    (j["usage"] as? JsonObject)?.let { u ->
                        val pt = u["prompt_tokens"]?.jsonPrimitive?.intOrNull ?: 0
                        val ct = u["completion_tokens"]?.jsonPrimitive?.intOrNull ?: 0
                        if (pt > 0 || ct > 0) onUsage(Usage(pt, ct))
                    }
                    val d = j["choices"]?.jsonArray?.firstOrNull()?.jsonObject?.get("delta")?.jsonObject ?: continue
                    d["reasoning_content"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content?.let { if (it.isNotEmpty()) onDelta(Delta.Reasoning(it)) }
                    d["reasoning"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content?.let { if (it.isNotEmpty()) onDelta(Delta.Reasoning(it)) }
                    d["content"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content?.let { if (it.isNotEmpty()) onDelta(Delta.Text(it)) }
                    d["tool_calls"]?.jsonArray?.forEach { tc ->
                        val o = tc.jsonObject
                        val f = o["function"]?.jsonObject
                        onDelta(Delta.Tool(
                            o["index"]?.jsonPrimitive?.intOrNull ?: 0,
                            o["id"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content,
                            f?.get("name")?.takeIf { it !is JsonNull }?.jsonPrimitive?.content,
                            f?.get("arguments")?.takeIf { it !is JsonNull }?.jsonPrimitive?.content,
                        ))
                    }
                }
            }
        } catch (e: java.io.IOException) {
            if (!currentCoroutineContext().isActive) throw CancellationException("cancelled")
            throw e
        }
    }
}
