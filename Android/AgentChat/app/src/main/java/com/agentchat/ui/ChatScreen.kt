package com.agentchat.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.Intent
import android.widget.Toast
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.agentchat.core.Chat
import com.agentchat.core.Usage
import kotlinx.coroutines.delay
import com.agentchat.ChatVM
import com.agentchat.core.ChatMessage
import com.agentchat.core.ToolCallInfo
import kotlinx.coroutines.launch

@Composable
fun Pressable(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.92f else 1f, spring(dampingRatio = 0.6f), label = "press")
    Box(modifier.scale(s).clickable(src, null, onClick = onClick), contentAlignment = Alignment.Center) { content() }
}

@Composable
fun IconBtn(icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit, tint: androidx.compose.ui.graphics.Color = C.text) {
    Pressable(onClick, Modifier.size(42.dp).clip(CircleShape).background(C.surface2)) { Icon(icon, 20.dp, tint) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(vm: ChatVM, openSettings: () -> Unit) {
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    var renaming by remember { mutableStateOf<Chat?>(null) }
    var panel by remember { mutableStateOf<String?>(null) } // "mcp" | "github"
    var query by remember { mutableStateOf("") }

    // Прокрутка ТОЛЬКО в момент отправки: своё сообщение уезжает наверх, дальше ответ растёт вниз без скролла.
    LaunchedEffect(vm.sendTick) {
        if (vm.sendTick > 0 && vm.messages.isNotEmpty()) {
            val idx = vm.messages.indexOfLast { it.role == "user" }
            if (idx >= 0) list.animateScrollToItem(idx)
        }
    }

    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            ModalDrawerSheet(drawerContainerColor = C.surface, drawerContentColor = C.text, modifier = Modifier.width(300.dp)) {
                Column(Modifier.fillMaxHeight().padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Чаты", color = C.text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        IconBtn(Ic.Plus, { vm.newChat(); scope.launch { drawer.close() } })
                    }
                    Spacer(Modifier.height(12.dp))
                    Field(query, { query = it }, "Поиск по чатам…")
                    Spacer(Modifier.height(4.dp))
                    val filtered = if (query.isBlank()) vm.chats else vm.chats.filter {
                        it.title.contains(query, true) || it.messages.any { m -> m.text.contains(query, true) }
                    }
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        itemsIndexed(filtered, key = { _, c -> c.id }) { _, c ->
                            val sel = c.id == vm.currentId
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                    .background(if (sel) C.surface3 else C.surface)
                                    .clickable { vm.open(c.id); scope.launch { drawer.close() } }
                                    .padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (c.pinned) Icon(Ic.Pin, 14.dp, C.white, Modifier.padding(end = 6.dp))
                                Text(c.title, color = C.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f), fontSize = 15.sp)
                                Pressable({ vm.togglePin(c.id) }, Modifier.size(36.dp)) { Icon(Ic.Pin, 16.dp, if (c.pinned) C.white else C.textFaint) }
                                Pressable({ renaming = c }, Modifier.size(36.dp)) { Icon(Ic.Edit, 16.dp, C.textFaint) }
                                Pressable({ vm.delete(c.id) }, Modifier.size(36.dp)) { Icon(Ic.Trash, 16.dp, C.textFaint) }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        DrawerRow(Ic.Plug, "Коннекторы") { scope.launch { drawer.close() }; panel = "mcp" }
                        DrawerRow(Ic.Github, if (vm.settings.githubToken.isNotBlank()) "GitHub · подключён" else "GitHub") { scope.launch { drawer.close() }; panel = "github" }
                        DrawerRow(Ic.Settings, "Настройки") { scope.launch { drawer.close() }; openSettings() }
                    }
                }
            }
        },
    ) {
        Column(Modifier.fillMaxSize().background(C.bg)) {
            TopBar(vm, onMenu = { scope.launch { drawer.open() } }, openSettings)

            Box(Modifier.weight(1f)) {
                if (vm.messages.isEmpty()) EmptyState(vm, openSettings)
                else {
                    LazyColumn(
                        state = list,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 240.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        itemsIndexed(vm.messages, key = { _, m -> m.id }) { i, m ->
                            val isLast = i == vm.messages.lastIndex
                            androidx.compose.animation.AnimatedVisibility(
                                visible = true,
                                enter = fadeIn(tween(250)) + slideInVertically(tween(250)) { it / 6 },
                            ) { MessageView(m, thinking = vm.running && isLast, prices = vm.profile?.let { it.inputPrice to it.outputPrice }) }
                        }
                        if (vm.canResume) item(key = "resume") {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                                Btn("Продолжить", { vm.resume() }, primary = true, icon = Ic.Refresh)
                            }
                        }
                    }
                    // кнопка «вниз» — вместо автопрокрутки
                    val atEnd by remember { derivedStateOf { !list.canScrollForward } }
                    androidx.compose.animation.AnimatedVisibility(
                        visible = !atEnd, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
                        enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut(),
                    ) {
                        Pressable({ scope.launch { list.animateScrollToItem(vm.messages.lastIndex) } },
                            Modifier.size(40.dp).clip(CircleShape).background(C.surface3).border(1.dp, C.border, CircleShape)
                        ) { Icon(Ic.Down, 18.dp) }
                    }
                }
            }
            InputBar(vm)
        }
    }

    renaming?.let { c ->
        var t by remember(c.id) { mutableStateOf(c.title) }
        Dialog({ renaming = null }) {
            Column(Modifier.clip(RoundedCornerShape(22.dp)).background(C.surface).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Название чата", color = C.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Field(t, { t = it }, "Название")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    Btn("Отмена", { renaming = null })
                    Btn("Сохранить", { vm.rename(c.id, t); renaming = null }, primary = true, enabled = t.isNotBlank())
                }
            }
        }
    }

    panel?.let { which ->
        Dialog({ panel = null }, DialogProperties(usePlatformDefaultWidth = false)) {
            Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState())) {
                if (which == "mcp") McpSection(vm) else GithubSection(vm)
                Spacer(Modifier.height(10.dp))
                Btn("Закрыть", { panel = null })
            }
        }
    }
}

@Composable
private fun DrawerRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.surface2).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) { Icon(icon, 20.dp); Text(title, color = C.text) }
}

/** Под ответом ИИ: скопировать и переслать. */
@Composable
private fun MessageActions(text: String) {
    val clip = LocalClipboardManager.current
    val ctx = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { delay(1500); copied = false } }
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        Pressable({ clip.setText(AnnotatedString(text)); copied = true }, Modifier.size(36.dp)) {
            Crossfade(copied, label = "cp") { c -> Icon(if (c) Ic.Check else Ic.Copy, 17.dp, if (c) C.white else C.textDim) }
        }
        Pressable({
            val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text) }
            ctx.startActivity(Intent.createChooser(send, "Переслать").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }, Modifier.size(36.dp)) { Icon(Ic.Share, 17.dp, C.textDim) }
    }
}

@Composable
private fun TopBar(vm: ChatVM, onMenu: () -> Unit, openSettings: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        IconBtn(Ic.Menu, onMenu)
        Box(Modifier.weight(1f)) {
            val p = vm.profile
            Row(
                Modifier.clip(RoundedCornerShape(21.dp)).background(C.surface2).clickable { menu = true }
                    .padding(start = 8.dp, end = 12.dp).height(42.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (p != null) ProviderIcon(p.providerIcon.ifBlank { com.agentchat.ui.Providers.guessFromModel(p.model) }, p.title, 26.dp)
                Text(p?.model ?: "Добавьте модель", color = C.text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 180.dp))
                val rot by animateFloatAsState(if (menu) 180f else 0f, label = "rot")
                Icon(Ic.Chevron, 16.dp, C.textDim, Modifier.rotate(rot))
            }
            DropdownMenu(menu, { menu = false }, modifier = Modifier.background(C.surface2)) {
                vm.settings.profiles.forEach { pr ->
                    DropdownMenuItem(
                        text = { Text("${pr.title} · ${pr.model}", color = C.text) },
                        leadingIcon = { ProviderIcon(pr.providerIcon.ifBlank { Providers.guessFromModel(pr.model) }, pr.title, 24.dp) },
                        onClick = { vm.update(vm.settings.copy(activeProfile = pr.id)); menu = false },
                    )
                }
                DropdownMenuItem(text = { Text("Настройки моделей", color = C.textDim) }, leadingIcon = { Icon(Ic.Settings, 18.dp, C.textDim) },
                    onClick = { menu = false; openSettings() })
            }
        }
        IconBtn(Ic.Download, {
            val id = vm.currentId
            if (id == null) Toast.makeText(ctx, "Нет открытого чата", Toast.LENGTH_SHORT).show()
            else vm.exportChat(id)
                .onSuccess { path -> Toast.makeText(ctx, "Экспортировано: $path", Toast.LENGTH_LONG).show() }
                .onFailure { e -> Toast.makeText(ctx, "Ошибка: ${e.message}", Toast.LENGTH_LONG).show() }
        })
        IconBtn(Ic.Settings, openSettings)
    }
}

@Composable
private fun EmptyState(vm: ChatVM, openSettings: () -> Unit) {
    val t = rememberInfiniteTransition(label = "empty")
    val a by t.animateFloat(0.55f, 1f, infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "a")
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(Ic.Sparkle, 56.dp, C.white, Modifier.alpha(a).scale(0.9f + a * 0.1f))
        Spacer(Modifier.height(16.dp))
        Text(if (vm.profile == null) "Добавьте модель" else "Чем займёмся?", color = C.text, fontSize = 24.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(6.dp))
        Text(
            if (vm.profile == null) "Настройки → Модели → название, ссылка и API-ключ" else "Агент умеет bash, Python и работать с файлами",
            color = C.textDim, fontSize = 14.sp,
        )
        if (vm.profile == null) {
            Spacer(Modifier.height(20.dp))
            Pressable(openSettings, Modifier.clip(RoundedCornerShape(24.dp)).background(C.white).padding(horizontal = 22.dp, vertical = 12.dp)) {
                Text("Открыть настройки", color = C.black, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
internal fun MessageView(m: ChatMessage, thinking: Boolean, prices: Pair<Double, Double>? = null) {
    if (m.role == "user") {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (m.attachments.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                m.attachments.forEach { AttachmentChip(it, null) }
            }
            if (m.text.isNotBlank()) Selectable {
                Text(
                    m.text, color = C.text, fontSize = 15.sp, lineHeight = 22.sp,
                    modifier = Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp))
                        .background(C.surface3).padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }
        return
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (m.reasoning.isNotBlank()) ReasoningBlock(m.reasoning, thinking && m.text.isEmpty() && m.toolCalls.isEmpty())
        // SelectionContainer на растущем тексте — частая причина вылетов, поэтому включаем его только после завершения ответа
        if (m.text.isNotBlank()) { if (thinking) Markdown(m.text) else Selectable { Markdown(m.text) } }
        m.toolCalls.forEach { ToolCard(it, running = thinking && it.result == null) }
        m.error?.let {
            Selectable {
                Text("[!] $it", color = C.textDim, fontSize = 13.sp, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                    .border(1.dp, C.border, RoundedCornerShape(10.dp)).padding(10.dp))
            }
        }
        if (thinking && m.text.isEmpty() && m.toolCalls.isEmpty() && m.reasoning.isEmpty() && m.error == null) ThinkingDots()
        if (!thinking && m.usage != null) UsageLine(m.usage!!, prices)
        if (!thinking && m.text.isNotBlank()) MessageActions(m.text)
    }
}

/** Строка с токенами и (если заданы цены) стоимостью ответа. */
@Composable
private fun UsageLine(u: Usage, prices: Pair<Double, Double>?) {
    val cost = prices?.let { (inp, out) -> (u.promptTokens * inp + u.completionTokens * out) / 1_000_000.0 }
    Text(
        buildString {
            append("токены: ↑${u.promptTokens} · ↓${u.completionTokens}")
            if (cost != null) append(" · $${"%.4f".format(cost)}")
        },
        color = C.textFaint, fontSize = 11.sp,
    )
}

@Composable
fun ThinkingDots() {
    val t = rememberInfiniteTransition(label = "dots")
    Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(3) { i ->
            val a by t.animateFloat(0.2f, 1f, infiniteRepeatable(tween(600, delayMillis = i * 150), RepeatMode.Reverse), label = "d$i")
            Box(Modifier.size(8.dp).alpha(a).scale(0.7f + a * 0.3f).clip(CircleShape).background(C.white))
        }
    }
}

@Composable
private fun ReasoningBlock(text: String, active: Boolean) {
    var open by remember { mutableStateOf(false) }
    val t = rememberInfiniteTransition(label = "br")
    val pulse by t.animateFloat(0.4f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "p")
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.surface).border(1.dp, C.border, RoundedCornerShape(12.dp))) {
        Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Ic.Brain, 18.dp, C.textDim, Modifier.alpha(if (active) pulse else 1f))
            Text(if (active) "Думает…" else "Рассуждения", color = C.textDim, fontSize = 13.sp, modifier = Modifier.weight(1f))
            val rot by animateFloatAsState(if (open) 180f else 0f, label = "r")
            Icon(Ic.Chevron, 16.dp, C.textFaint, Modifier.rotate(rot))
        }
        AnimatedVisibility(open) {
            Text(text, color = C.textDim, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp))
        }
    }
}

@Composable
private fun ToolCard(c: ToolCallInfo, running: Boolean) {
    var open by remember { mutableStateOf(false) }
    val icon = when (c.name) { "bash" -> Ic.Terminal; "python" -> Ic.Python; "read_file", "write_file" -> Ic.File; "list_dir" -> Ic.Folder; else -> Ic.Plug }
    val preview = runCatching {
        val j = com.agentchat.core.AppJson.parseToJsonElement(c.args) as kotlinx.serialization.json.JsonObject
        (j["command"] ?: j["code"] ?: j["path"])?.let { (it as kotlinx.serialization.json.JsonPrimitive).content }
    }.getOrNull() ?: c.args
    val spin = rememberInfiniteTransition(label = "spin")
    val rot by spin.animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "rot")
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.surface).border(1.dp, if (c.denied) C.textDim else C.border, RoundedCornerShape(12.dp)).animateContentSize()) {
        Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(icon, 18.dp, C.text)
            Text(preview.lines().firstOrNull().orEmpty(), color = C.text, fontFamily = FontFamily.Monospace, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            when {
                running -> Icon(Ic.Refresh, 16.dp, C.textDim, Modifier.rotate(rot))
                c.denied -> Icon(Ic.Shield, 16.dp, C.white)
                c.result != null -> Icon(Ic.Check, 16.dp, C.textDim)
            }
        }
        if (open) {
            Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CodeBlock(c.name, preview)
                c.result?.let { CodeBlock("вывод", it.take(8000)) }
            }
        }
    }
}


/** В плавающем окне выделение текста отключено (всплывающая панель выделения там не работает). */
val LocalSelectable = androidx.compose.runtime.compositionLocalOf { true }

@Composable
fun Selectable(content: @Composable () -> Unit) {
    if (LocalSelectable.current) SelectionContainer(content = content) else content()
}
