package com.agentchat.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.*
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * OAuth 2.1 для MCP-серверов: автообнаружение, динамическая регистрация клиента, PKCE.
 * Пользователь подтверждает вход в браузере, браузер возвращает код по ссылке agentchat://oauth.
 */
object McpOAuth {
    const val REDIRECT = "agentchat://oauth"
    private var waiting: CompletableDeferred<Uri>? = null
    private var expectedState = ""

    private data class Meta(val auth: String, val token: String, val reg: String?)

    /** Вызывается из MainActivity, когда браузер вернулся в приложение. */
    fun deliver(uri: Uri) {
        if (uri.getQueryParameter("state") == expectedState) waiting?.complete(uri)
    }

    private fun rnd(n: Int): String {
        val b = ByteArray(n); SecureRandom().nextBytes(b)
        return Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING).take(n)
    }

    private fun getJson(url: String): JsonObject? = runCatching {
        Api.http.newCall(Request.Builder().url(url).header("Accept", "application/json").build()).execute().use {
            if (!it.isSuccessful) null else AppJson.parseToJsonElement(it.body!!.string()).jsonObject
        }
    }.getOrNull()

    private fun JsonObject.str(k: String) = this[k]?.jsonPrimitive?.contentOrNull

    private fun discover(serverUrl: String): Meta {
        val u = Uri.parse(serverUrl)
        val origin = "${u.scheme}://${u.authority}"
        val path = u.path.orEmpty().trimEnd('/')
        val prm = getJson("$origin/.well-known/oauth-protected-resource$path") ?: getJson("$origin/.well-known/oauth-protected-resource")
        val asBase = prm?.get("authorization_servers")?.jsonArray?.firstOrNull()?.jsonPrimitive?.contentOrNull?.trimEnd('/') ?: origin
        val a = Uri.parse(asBase)
        val asOrigin = "${a.scheme}://${a.authority}"
        val asPath = a.path.orEmpty().trimEnd('/')
        val md = getJson("$asOrigin/.well-known/oauth-authorization-server$asPath")
            ?: getJson("$asBase/.well-known/oauth-authorization-server")
            ?: getJson("$asBase/.well-known/openid-configuration")
        return Meta(
            md?.str("authorization_endpoint") ?: "$asBase/authorize",
            md?.str("token_endpoint") ?: "$asBase/token",
            md?.str("registration_endpoint") ?: if (md == null) "$asBase/register" else null,
        )
    }

    private fun register(m: Meta): String {
        val url = m.reg ?: error("Сервер не поддерживает автоматическую регистрацию приложения")
        val body = buildJsonObject {
            put("client_name", "AgentChat")
            put("redirect_uris", buildJsonArray { add(REDIRECT) })
            put("grant_types", buildJsonArray { add("authorization_code"); add("refresh_token") })
            put("response_types", buildJsonArray { add("code") })
            put("token_endpoint_auth_method", "none")
        }.toString()
        val req = Request.Builder().url(url).header("Accept", "application/json")
            .post(body.toRequestBody("application/json".toMediaType())).build()
        Api.http.newCall(req).execute().use { r ->
            val t = r.body?.string().orEmpty()
            check(r.isSuccessful) { "Регистрация клиента: HTTP ${r.code} ${t.take(200)}" }
            return AppJson.parseToJsonElement(t).jsonObject.str("client_id") ?: error("Сервер не вернул client_id")
        }
    }

    private fun tokenRequest(tokenUrl: String, form: Map<String, String>): JsonObject {
        val body = FormBody.Builder().apply { form.forEach { (k, v) -> add(k, v) } }.build()
        val req = Request.Builder().url(tokenUrl).header("Accept", "application/json").post(body).build()
        Api.http.newCall(req).execute().use { r ->
            val t = r.body?.string().orEmpty()
            check(r.isSuccessful) { "Токен: HTTP ${r.code} ${t.take(200)}" }
            return AppJson.parseToJsonElement(t).jsonObject
        }
    }

    private fun applyToken(s: McpServer, j: JsonObject): McpServer {
        val exp = j["expires_in"]?.jsonPrimitive?.longOrNull
        return s.copy(
            oauthToken = j.str("access_token") ?: error("Нет access_token"),
            oauthRefresh = j.str("refresh_token") ?: s.oauthRefresh,
            oauthExpires = if (exp != null) System.currentTimeMillis() + exp * 1000 else 0,
        )
    }

    /** Блокирующий вызов (из IO-потока). */
    fun refresh(s: McpServer): McpServer? = runCatching {
        applyToken(s, tokenRequest(s.oauthTokenUrl, mapOf(
            "grant_type" to "refresh_token", "refresh_token" to s.oauthRefresh, "client_id" to s.oauthClientId,
        )))
    }.getOrNull()

    suspend fun authorize(ctx: Context, server: McpServer): Result<McpServer> = runCatching {
        val meta = withContext(Dispatchers.IO) { discover(server.url) }
        val clientId = server.oauthClientId.ifBlank { withContext(Dispatchers.IO) { register(meta) } }
        val verifier = rnd(64)
        val challenge = Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
        )
        val state = rnd(24)
        expectedState = state
        val authUrl = Uri.parse(meta.auth).buildUpon()
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("redirect_uri", REDIRECT)
            .appendQueryParameter("state", state)
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("resource", server.url)
            .build()
        val d = CompletableDeferred<Uri>()
        waiting = d
        ctx.startActivity(Intent(Intent.ACTION_VIEW, authUrl).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val cb = withTimeout(5 * 60_000L) { d.await() }
        waiting = null
        cb.getQueryParameter("error")?.let { error("Отказано: $it") }
        val code = cb.getQueryParameter("code") ?: error("Сервер не вернул code")
        val tok = withContext(Dispatchers.IO) {
            tokenRequest(meta.token, mapOf(
                "grant_type" to "authorization_code", "code" to code, "redirect_uri" to REDIRECT,
                "client_id" to clientId, "code_verifier" to verifier, "resource" to server.url,
            ))
        }
        applyToken(server.copy(oauthClientId = clientId, oauthTokenUrl = meta.token), tok)
    }
}
