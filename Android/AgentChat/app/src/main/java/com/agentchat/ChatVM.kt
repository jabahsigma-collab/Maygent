package com.agentchat

import android.app.Application
import android.os.Environment
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import com.agentchat.core.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import java.util.concurrent.Executors

/**
 * Общий движок чата на весь процесс (не ViewModel): им пользуются и экран приложения, и плавающий помощник,
 * поэтому ответ не прерывается, если Activity закрыта.
 */
class ChatVM(private val app: Application) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val store = Store(app)
    val terminal = Terminal(app)
    private val agent = Agent(terminal)
    private val writer = Executors.newSingleThreadExecutor().asCoroutineDispatcher()

    var settings by mutableStateOf(store.loadSettings()); private set
    var draft by mutableStateOf(store.loadDraft()); private set
    val chats: SnapshotStateList<Chat> = mutableStateListOf()
    var currentId by mutableStateOf<String?>(null); private set
    val messages: SnapshotStateList<ChatMessage> = mutableStateListOf()
    var running by mutableStateOf(false); private set
    var sendTick by mutableIntStateOf(0); private set
    val pending: SnapshotStateList<Attachment> = mutableStateListOf()
    var attachError by mutableStateOf<String?>(null)
    private var job: Job? = null

    init {
        // токен MCP обновился (OAuth refresh) — сохраняем
        McpHub.onUpdate = { srv -> scope.launch { update(settings.copy(mcp = settings.mcp.map { if (it.id == srv.id) srv else it })) } }
        val loaded = store.loadChats()
        // Восстановление после вылета: чат был «в процессе ответа»
        loaded.filter { it.running }.forEach { recover(it); runCatching { store.saveChat(it) } }
        chats.addAll(loaded)
        chats.firstOrNull()?.let { currentId = it.id; messages.addAll(it.messages) }
    }

    private fun recover(c: Chat) {
        val last = c.messages.lastOrNull()
        if (last != null && last.role == "assistant") {
            val fixed = last.toolCalls.map { if (it.result == null) it.copy(result = "Прервано: приложение закрылось") else it }
            c.messages[c.messages.lastIndex] = last.copy(toolCalls = fixed, error = last.error ?: "Приложение закрылось во время ответа")
        } else {
            c.messages.add(ChatMessage(role = "assistant", error = "Приложение закрылось до начала ответа"))
        }
        c.running = false
    }

    val profile: ModelProfile? get() = settings.profiles.find { it.id == settings.activeProfile } ?: settings.profiles.firstOrNull()

    /** Можно ли продолжить: последний ответ прерван ошибкой/вылетом или вопрос остался без ответа. */
    val canResume: Boolean
        get() = !running && messages.isNotEmpty() && messages.last().let { it.role == "user" || it.error != null }

    fun update(s: AppSettings) { settings = s; store.saveSettings(s) }

    /** Черновик промта: сохраняется на каждое изменение, чтобы не пропадал. */
    fun saveDraft(text: String) {
        draft = text
        store.saveDraft(text)
    }

    fun clearDraft() { saveDraft("") }

    // ---------------- сохранение ----------------

    private fun currentChatSnapshot(): Chat? {
        val id = currentId ?: return null
        val c = chats.find { it.id == id } ?: return null
        c.messages.clear(); c.messages.addAll(messages)
        c.running = running
        c.updated = System.currentTimeMillis()
        return c.copy(messages = c.messages.toMutableList())
    }

    /** Фоновое сохранение (во время стриминга, раз в секунду). */
    private fun persistAsync() {
        val snap = currentChatSnapshot() ?: return
        scope.launch(writer) { runCatching { store.saveChat(snap) } }
    }

    /** Немедленное сохранение: при отправке и в конце ответа. */
    private fun persistNow() {
        val snap = currentChatSnapshot() ?: return
        runCatching { store.saveChat(snap) }
        ChatWidget.refresh(app)
    }

    fun flush() = persistNow()

    // ---------------- чаты ----------------

    fun newChat() {
        if (running) return
        messages.clear(); currentId = null
        ChatWidget.refresh(app)
    }

    fun open(id: String) {
        if (running) return
        val c = chats.find { it.id == id } ?: return
        currentId = id; messages.clear(); messages.addAll(c.messages)
        ChatWidget.refresh(app)
    }

    fun rename(id: String, title: String) {
        val c = chats.find { it.id == id } ?: return
        c.title = title.trim().ifBlank { c.title }
        val i = chats.indexOf(c)
        chats[i] = c.copy(messages = c.messages) // триггер обновления списка
        runCatching { store.saveChat(chats[i]) }
    }

    fun delete(id: String) {
        if (running && id == currentId) return
        chats.removeAll { it.id == id }
        store.deleteChat(id)
        if (currentId == id) { currentId = null; messages.clear() }
        ChatWidget.refresh(app)
    }

    /** Закрепить/открепить чат (закреплённые всегда сверху списка). */
    fun togglePin(id: String) {
        val c = chats.find { it.id == id } ?: return
        c.pinned = !c.pinned
        runCatching { store.saveChat(c) }
        sortChats()
    }

    private fun sortChats() {
        val sorted = chats.sortedWith(compareByDescending<Chat> { it.pinned }.thenByDescending { it.updated })
        chats.clear(); chats.addAll(sorted)
    }

    /** Экспорт чата в JSON-файл (папка Download/AgentChat). Возвращает путь к файлу. */
    fun exportChat(id: String): Result<String> = runCatching {
        val c = chats.find { it.id == id } ?: error("Чат не найден")
        val dir = java.io.File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "AgentChat")
        dir.mkdirs()
        val safe = c.title.replace(Regex("[^\\w\\d\\- _]"), "_").take(40).ifBlank { "chat" }
        val f = java.io.File(dir, "$safe-${c.id.take(8)}.json")
        f.writeText(AppJson.encodeToString(c))
        f.absolutePath
    }

    // ---------------- вложения ----------------

    fun attach(uri: android.net.Uri) {
        attachError = null
        scope.launch {
            // чтение файла — в IO, запись в состояние — в главном потоке
            val r = withContext(Dispatchers.IO) { Attachments.import(app, uri) }
            r.onSuccess { pending.add(it) }.onFailure { attachError = it.message ?: "Не удалось прикрепить файл" }
        }
    }

    /** Скриншот из плавающего помощника → вложение. */
    suspend fun attachBitmap(b: android.graphics.Bitmap) {
        val a = withContext(Dispatchers.IO) {
            val id = java.util.UUID.randomUUID().toString()
            val dir = java.io.File(app.filesDir, "attachments").apply { mkdirs() }
            val f = java.io.File(dir, "$id.jpg")
            f.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it) }
            Attachment(id = id, name = "screenshot.jpg", kind = "image", path = f.absolutePath)
        }
        pending.add(a)
    }

    fun removePending(a: Attachment) { pending.remove(a) }

    // ---------------- отправка ----------------

    fun send(text: String) {
        val p = profile ?: return
        if ((text.isBlank() && pending.isEmpty()) || running) return
        val atts = pending.toList(); pending.clear(); attachError = null
        if (currentId == null) {
            val c = Chat(title = text.trim().ifBlank { atts.firstOrNull()?.name ?: "Новый чат" }.take(40))
            chats.add(0, c); currentId = c.id; sortChats()
        }
        messages.add(ChatMessage(role = "user", text = text.trim(), attachments = atts))
        sendTick++
        startAgent(p)
    }

    /** Продолжить прерванный ответ (после вылета или ошибки сети). */
    fun resume() {
        val p = profile ?: return
        if (!canResume) return
        val last = messages.last()
        if (last.role == "assistant") {
            if (last.text.isBlank() && last.toolCalls.isEmpty()) messages.removeAt(messages.lastIndex)
            else messages[messages.lastIndex] = last.copy(error = null)
        }
        startAgent(p)
    }

    private fun startAgent(p: ModelProfile) {
        running = true
        persistNow() // сообщение пользователя сохранено ДО запроса — вылет его не потеряет
        KeepAliveService.start(app)
        job = scope.launch {
            val ticker = launch { while (true) { delay(1000); persistAsync() } }
            var ok = true
            try {
                agent.run(messages, settings, p)
                if (messages.lastOrNull()?.error != null) ok = false
            } catch (e: CancellationException) {
                ok = false // остановлено пользователем
            } catch (e: Throwable) {
                ok = false
                messages.add(ChatMessage(role = "assistant", error = e.message ?: e.toString()))
            } finally {
                ticker.cancel()
                running = false
                persistNow()
                KeepAliveService.stop(app)
                if (ok) SoundPlayer.play(app, settings)
            }
        }
    }

    fun stop() { job?.cancel() }
}
