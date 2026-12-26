package com.agentchat.core

import androidx.compose.runtime.snapshots.SnapshotStateList
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import java.io.File

/**
 * Агент: цикл «ИИ → инструменты → ИИ». Никаких настроек/инструкций для ИИ нет —
 * только инструменты (bash, python, файлы, MCP) и включённые скиллы.
 */
class Agent(private val terminal: Terminal) {

    private fun fn(name: String, desc: String, props: JsonObjectBuilder.() -> Unit, req: List<String>) =
        buildJsonObject {
            put("type", "function")
            put("function", buildJsonObject {
                put("name", name); put("description", desc)
                put("parameters", buildJsonObject {
                    put("type", "object")
                    put("properties", buildJsonObject(props))
                    put("required", JsonArray(req.map { JsonPrimitive(it) }))
                })
            })
        }

    private fun str(d: String) = buildJsonObject { put("type", "string"); put("description", d) }

    private fun builtinTools(s: AppSettings) = listOf(
        fn("bash", "Выполнить shell-команду (рабочая папка: ${s.rootDir}).", { put("command", str("Команда")) }, listOf("command")),
        fn("python", "Выполнить Python-код. Используй print() для вывода.", { put("code", str("Код")) }, listOf("code")),
        fn("read_file", "Прочитать текстовый файл.", { put("path", str("Путь")) }, listOf("path")),
        fn("write_file", "Создать/перезаписать файл.", { put("path", str("Путь")); put("content", str("Содержимое")) }, listOf("path", "content")),
        fn("list_dir", "Список файлов в папке.", { put("path", str("Путь, по умолчанию корень")) }, emptyList()),
    )

    private fun mcpName(t: McpTool) =
        ("mcp_" + t.server.name.filter { it.isLetterOrDigit() }.take(12) + "_" + t.name)
            .replace(Regex("[^a-zA-Z0-9_-]"), "_").take(64)

    private suspend fun mcpTools(s: AppSettings): List<McpTool> =
        s.mcp.filter { it.enabled }.flatMap { McpHub.client(it).tools().getOrDefault(emptyList()) }

    private fun historyJson(msgs: List<ChatMessage>, s: AppSettings, p: ModelProfile): JsonArray = buildJsonArray {
        val skills = s.skills.filter { it.enabled }
        if (skills.isNotEmpty()) add(buildJsonObject {
            put("role", "system")
            put("content", skills.joinToString("\n\n") { "## Skill: ${it.name}\n${it.content}" })
        })
        for (m in msgs) {
            if (m.role == "user") {
                add(buildJsonObject { put("role", "user"); put("content", userContent(m)) })
            } else {
                if (m.text.isBlank() && m.toolCalls.isEmpty()) continue
                add(buildJsonObject {
                    put("role", "assistant")
                    put("content", m.text)
                    // DeepSeek (thinking + tools): reasoning_content прошлых шагов обязан возвращаться, иначе 400
                    if (p.isDeepSeek && m.reasoning.isNotBlank()) put("reasoning_content", m.reasoning)
                    if (m.toolCalls.isNotEmpty()) put("tool_calls", buildJsonArray {
                        m.toolCalls.forEach { tc -> add(buildJsonObject {
                            put("id", tc.id); put("type", "function")
                            put("function", buildJsonObject { put("name", tc.name); put("arguments", tc.args.ifBlank { "{}" }) })
                        }) }
                    })
                })
                m.toolCalls.forEach { tc -> add(buildJsonObject {
                    put("role", "tool"); put("tool_call_id", tc.id); put("content", tc.result ?: "")
                }) }
            }
        }
    }

    /** Текст + вложения: картинки уходят как image_url (base64), файлы с кодом — вставляются текстом. */
    private fun userContent(m: ChatMessage): JsonElement {
        if (m.attachments.isEmpty()) return JsonPrimitive(m.text)
        val textPart = buildString {
            append(m.text)
            m.attachments.filter { it.kind == "text" }.forEach { a ->
                if (isNotEmpty()) append("\n\n")
                append("Файл ${a.name}:\n```\n${a.text}\n```")
            }
        }
        val images = m.attachments.filter { it.kind == "image" }
        if (images.isEmpty()) return JsonPrimitive(textPart)
        return buildJsonArray {
            if (textPart.isNotBlank()) add(buildJsonObject { put("type", "text"); put("text", textPart) })
            images.forEach { a ->
                val f = java.io.File(a.path)
                if (f.exists()) add(buildJsonObject {
                    put("type", "image_url")
                    put("image_url", buildJsonObject {
                        put("url", "data:image/jpeg;base64," + android.util.Base64.encodeToString(f.readBytes(), android.util.Base64.NO_WRAP))
                    })
                })
            }
        }
    }

    suspend fun run(messages: SnapshotStateList<ChatMessage>, s: AppSettings, profile: ModelProfile) {
        val mcp = runCatching { mcpTools(s) }.getOrDefault(emptyList())
        val mcpByName = mcp.associateBy { mcpName(it) }
        val tools = JsonArray(builtinTools(s) + mcp.map { t ->
            buildJsonObject {
                put("type", "function")
                put("function", buildJsonObject {
                    put("name", mcpName(t)); put("description", t.description.ifBlank { t.name }.take(900))
                    put("parameters", t.schema)
                })
            }
        })

        // Лимит шагов из настроек: положительное число или inf (без ограничения). 0 нельзя.
        val maxSteps = when {
            s.maxSteps.trim().equals("inf", ignoreCase = true) -> Int.MAX_VALUE
            else -> s.maxSteps.trim().toIntOrNull()?.takeIf { it > 0 } ?: 25
        }
        var step = 0
        while (step < maxSteps) {
            step++
            currentCoroutineContext().ensureActive()
            messages.add(ChatMessage(role = "assistant"))
            val idx = messages.lastIndex
            val ids = HashMap<Int, String>(); val names = HashMap<Int, String>(); val args = HashMap<Int, StringBuilder>()
            val text = StringBuilder(); val reasoning = StringBuilder()
            val msgId = messages[idx].id
            var usage: Usage? = null
            // Колбэк стрима работает в IO-потоке. Писать из него в состояние Compose нельзя (вылет
            // «Reading a state that was created after the snapshot was taken»), поэтому кладём в
            // потокобезопасный StateFlow, а в messages пишем только в главном потоке.
            val live = MutableStateFlow<ChatMessage?>(null)
            try {
                coroutineScope {
                    val ui = launch { live.collect { m -> if (m != null) messages[idx] = m } }
                    try {
                        Api.stream(profile, historyJson(messages.subList(0, idx), s, profile), tools, s.effort, onDelta = { d ->
                            when (d) {
                                is Api.Delta.Text -> text.append(d.s)
                                is Api.Delta.Reasoning -> reasoning.append(d.s)
                                is Api.Delta.Tool -> {
                                    d.id?.let { ids[d.index] = it }
                                    d.name?.let { names[d.index] = (names[d.index] ?: "") + it }
                                    d.args?.let { args.getOrPut(d.index) { StringBuilder() }.append(it) }
                                }
                            }
                            val calls = names.keys.sorted().map { i ->
                                ToolCallInfo(ids[i] ?: "call_$i", names[i]!!, args[i]?.toString().orEmpty())
                            }
                            live.value = ChatMessage(msgId, "assistant", text.toString(), reasoning.toString(), calls)
                        },
                        onUsage = { usage = it },
                    )
                    } finally { ui.cancel() }
                }
                live.value?.let { messages[idx] = it }
                usage?.let { messages[idx] = messages[idx].copy(usage = it) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                live.value?.let { messages[idx] = it }
                messages[idx] = messages[idx].copy(error = e.message ?: e.toString())
                return
            }

            val calls = messages[idx].toolCalls
            if (calls.isEmpty()) return

            val done = calls.toMutableList()
            for ((i, c) in calls.withIndex()) {
                currentCoroutineContext().ensureActive()
                val res = execute(c, s, mcpByName).take(20000)
                done[i] = c.copy(result = res, denied = res.startsWith("ЗАБЛОКИРОВАНО"))
                messages[idx] = messages[idx].copy(toolCalls = done.toList())
            }
        }
        messages.add(ChatMessage(role = "assistant", error = "Достигнут лимит шагов агента (${s.maxSteps})."))
    }

    private suspend fun execute(c: ToolCallInfo, s: AppSettings, mcp: Map<String, McpTool>): String {
        val a = runCatching { AppJson.parseToJsonElement(c.args.ifBlank { "{}" }).jsonObject }.getOrElse {
            return "Ошибка: некорректный JSON аргументов"
        }
        fun arg(k: String) = a[k]?.jsonPrimitive?.contentOrNull.orEmpty()
        return try {
            when (c.name) {
                "bash" -> terminal.bash(arg("command"), s)
                "python" -> terminal.python(arg("code"), s)
                "read_file" -> {
                    val f = Safety.resolveInside(s.rootDir, arg("path")) ?: return "ЗАБЛОКИРОВАНО: путь вне корневой папки"
                    if (!f.isFile) "Файл не найден" else f.readText().take(60000)
                }
                "write_file" -> {
                    val f = Safety.resolveInside(s.rootDir, arg("path")) ?: return "ЗАБЛОКИРОВАНО: путь вне корневой папки"
                    f.parentFile?.mkdirs(); f.writeText(arg("content")); "Записано ${f.length()} байт: ${f.path}"
                }
                "list_dir" -> {
                    val f = Safety.resolveInside(s.rootDir, arg("path").ifBlank { "." }) ?: return "ЗАБЛОКИРОВАНО: путь вне корневой папки"
                    File(s.rootDir).mkdirs()
                    f.listFiles()?.sortedBy { it.name }?.joinToString("\n") { (if (it.isDirectory) "[d] " else "    ") + it.name } ?: "Пусто или нет папки"
                }
                else -> {
                    val t = mcp[c.name] ?: return "Неизвестный инструмент ${c.name}"
                    McpHub.client(t.server).call(t.name, a)
                }
            }
        } catch (e: Exception) {
            "Ошибка: ${e.message}"
        }
    }
}
