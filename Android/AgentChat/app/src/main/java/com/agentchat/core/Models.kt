package com.agentchat.core

import android.content.Context
import android.os.Environment
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

val AppJson = Json { ignoreUnknownKeys = true; encodeDefaults = true; isLenient = true }

@Serializable
data class ToolCallInfo(
    val id: String,
    val name: String,
    val args: String,
    var result: String? = null,
    var denied: Boolean = false,
)

@Serializable
data class Usage(
    val promptTokens: Int = 0,
    val completionTokens: Int = 0,
)

@Serializable
data class Attachment(
    val id: String = java.util.UUID.randomUUID().toString(),
    val name: String,
    val kind: String, // image | text
    val path: String = "", // для картинок: файл во внутреннем хранилище
    val text: String = "", // для кода/текста: содержимое
)

/** Уровни размышления (DeepSeek). Сервер сам сводит их к low / high / max. */
object Effort {
    val levels = listOf("minimal", "low", "medium", "high", "xhigh", "max", "ultra")
    fun mapped(l: String) = when (l) {
        "minimal", "low" -> "low"
        "medium", "high", "xhigh" -> "high"
        else -> "max"
    }
}

@Serializable
data class ChatMessage(
    val id: String = java.util.UUID.randomUUID().toString(),
    val role: String, // user | assistant
    var text: String = "",
    var reasoning: String = "",
    var toolCalls: List<ToolCallInfo> = emptyList(),
    var error: String? = null,
    var usage: Usage? = null,
    val attachments: List<Attachment> = emptyList(),
)

@Serializable
data class Chat(
    val id: String = java.util.UUID.randomUUID().toString(),
    var title: String = "Новый чат",
    val messages: MutableList<ChatMessage> = mutableListOf(),
    var updated: Long = System.currentTimeMillis(),
    var running: Boolean = false, // true, пока идёт ответ: если приложение вылетело — при запуске чат восстановится
    var pinned: Boolean = false, // закреплённый чат — всегда сверху списка
)

@Serializable
data class McpServer(
    val id: String = java.util.UUID.randomUUID().toString(),
    val name: String,
    val url: String,
    val headerName: String = "Authorization",
    val headerValue: String = "",
    val enabled: Boolean = true,
    // OAuth (авторизация MCP-сервера через браузер)
    val oauthToken: String = "",
    val oauthRefresh: String = "",
    val oauthExpires: Long = 0,
    val oauthClientId: String = "",
    val oauthTokenUrl: String = "",
)

@Serializable
data class Skill(
    val id: String = java.util.UUID.randomUUID().toString(),
    val name: String,
    val description: String = "",
    val content: String,
    val enabled: Boolean = true,
)

@Serializable
data class ModelProfile(
    val id: String = java.util.UUID.randomUUID().toString(),
    val title: String,
    val baseUrl: String,
    val apiKey: String,
    val model: String,
    val providerIcon: String = "",
    val inputPrice: Double = 0.0,  // $ за 1M входных токенов
    val outputPrice: Double = 0.0, // $ за 1M выходных токенов
) {
    val isDeepSeek: Boolean get() = baseUrl.contains("deepseek", true) || model.contains("deepseek", true)
}

@Serializable
data class AppSettings(
    val profiles: List<ModelProfile> = emptyList(),
    val activeProfile: String = "",
    val mcp: List<McpServer> = emptyList(),
    val skills: List<Skill> = emptyList(),
    val rootDir: String = Environment.getExternalStorageDirectory().absolutePath + "/AgentChat",
    val rootAccess: Boolean = false,
    val githubClientId: String = "",
    val githubToken: String = "",
    val systemPrompt: String = "", // зарезервировано, в UI не показывается
    val effort: String = "high", // off | minimal | low | medium | high | xhigh | max | ultra
    val overlayEnabled: Boolean = false, // плавающий помощник поверх экрана
    val soundEnabled: Boolean = true, // звук, когда ИИ закончил отвечать
    val soundUri: String = "", // "" = системный по умолчанию; иначе uri или путь к своему файлу
    val soundName: String = "",
    val theme: String = "dark", // dark | light
    val maxSteps: String = "25", // макс. циклов «ИИ → инструменты»: число или "inf" (0 нельзя)
)

class Store(private val ctx: Context) {
    private val settingsFile = File(ctx.filesDir, "settings.json")
    private val legacy = File(ctx.filesDir, "chats.json")
    private val dir = File(ctx.filesDir, "chats").apply { mkdirs() }

    /** Запись через временный файл: при вылете посреди записи старый файл остаётся целым. */
    private fun atomicWrite(f: File, text: String) {
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(f)) { f.writeText(text); tmp.delete() }
    }

    fun loadSettings(): AppSettings = runCatching {
        AppJson.decodeFromString<AppSettings>(settingsFile.readText())
    }.getOrDefault(AppSettings())

    fun saveSettings(s: AppSettings) = atomicWrite(settingsFile, AppJson.encodeToString(s))

    /** Каждый чат — отдельный файл, чтобы сохранение при стриминге было быстрым. */
    fun loadChats(): MutableList<Chat> {
        if (legacy.exists()) {
            runCatching { AppJson.decodeFromString<List<Chat>>(legacy.readText()) }.getOrNull()?.forEach { saveChat(it) }
            legacy.renameTo(File(ctx.filesDir, "chats.json.bak"))
        }
        return (dir.listFiles { f -> f.extension == "json" } ?: emptyArray())
            .mapNotNull { f -> runCatching { AppJson.decodeFromString<Chat>(f.readText()) }.getOrNull() }
            .sortedWith(compareByDescending<Chat> { it.pinned }.thenByDescending { it.updated }).toMutableList()
    }

    fun saveChat(c: Chat) = atomicWrite(File(dir, "${c.id}.json"), AppJson.encodeToString(c))

    fun deleteChat(id: String) { File(dir, "$id.json").delete() }

    // ---- черновик промта (сохраняется в реальном времени) ----
    private val draftFile = File(ctx.filesDir, "draft.txt")

    fun loadDraft(): String = runCatching { draftFile.readText() }.getOrDefault("")

    fun saveDraft(text: String) = runCatching { draftFile.writeText(text) }
}
