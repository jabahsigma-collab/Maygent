package com.agentchat.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request

/** GitHub Device Flow: приложение показывает код → пользователь подтверждает на github.com/login/device. */
object GitHub {
    private val http = OkHttpClient()

    data class DeviceCode(val deviceCode: String, val userCode: String, val url: String, val interval: Int)

    private fun post(url: String, form: Map<String, String>): JsonObject {
        val body = FormBody.Builder().apply { form.forEach { (k, v) -> add(k, v) } }.build()
        val req = Request.Builder().url(url).header("Accept", "application/json").post(body).build()
        http.newCall(req).execute().use { return AppJson.parseToJsonElement(it.body!!.string()).jsonObject }
    }

    suspend fun start(clientId: String): Result<DeviceCode> = withContext(Dispatchers.IO) {
        runCatching {
            val j = post("https://github.com/login/device/code", mapOf("client_id" to clientId, "scope" to "repo workflow read:user"))
            j["error"]?.let { error(j["error_description"]?.jsonPrimitive?.content ?: it.jsonPrimitive.content) }
            DeviceCode(
                j["device_code"]!!.jsonPrimitive.content,
                j["user_code"]!!.jsonPrimitive.content,
                j["verification_uri"]!!.jsonPrimitive.content,
                j["interval"]?.jsonPrimitive?.content?.toIntOrNull() ?: 5,
            )
        }
    }

    /** Опрашивает GitHub, пока пользователь не подтвердит. Возвращает токен. */
    suspend fun waitForToken(clientId: String, d: DeviceCode): Result<String> {
        var interval = d.interval
        repeat(120) {
            delay(interval * 1000L)
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    post("https://github.com/login/oauth/access_token", mapOf(
                        "client_id" to clientId,
                        "device_code" to d.deviceCode,
                        "grant_type" to "urn:ietf:params:oauth:grant-type:device_code",
                    ))
                }
            }.getOrElse { return Result.failure(it) }
            r["access_token"]?.let { return Result.success(it.jsonPrimitive.content) }
            when (r["error"]?.jsonPrimitive?.content) {
                "authorization_pending" -> {}
                "slow_down" -> interval += 5
                else -> return Result.failure(Exception(r["error_description"]?.jsonPrimitive?.content ?: "Отказано"))
            }
        }
        return Result.failure(Exception("Время ожидания вышло"))
    }
}
