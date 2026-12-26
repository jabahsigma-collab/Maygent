package com.agentchat.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agentchat.ChatVM
import com.agentchat.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = C.text, unfocusedTextColor = C.text,
    focusedBorderColor = C.white, unfocusedBorderColor = C.border,
    focusedLabelColor = C.textDim, unfocusedLabelColor = C.textFaint, cursorColor = C.white,
)

@Composable
internal fun Field(v: String, onChange: (String) -> Unit, label: String, secret: Boolean = false, single: Boolean = true, mod: Modifier = Modifier) {
    OutlinedTextField(
        v, onChange, label = { Text(label) }, singleLine = single, colors = fieldColors(),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        modifier = mod.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
    )
}

@Composable
internal fun Section(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(C.surface).border(1.dp, C.border, RoundedCornerShape(18.dp))
            .padding(16.dp).animateContentSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(icon, 20.dp, C.white); Text(title, color = C.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
        content()
    }
}

@Composable
internal fun Btn(text: String, onClick: () -> Unit, primary: Boolean = false, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, enabled: Boolean = true) {
    Pressable(
        { if (enabled) onClick() },
        Modifier.clip(RoundedCornerShape(12.dp)).background(if (primary) C.white else C.surface3).padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (icon != null) Icon(icon, 16.dp, if (primary) C.black else C.text)
            Text(text, color = if (primary) C.black else C.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
internal fun sw() = SwitchDefaults.colors(
    checkedThumbColor = C.black, checkedTrackColor = C.white,
    uncheckedThumbColor = C.textDim, uncheckedTrackColor = C.surface3, uncheckedBorderColor = C.border,
)

@Composable
fun SettingsScreen(vm: ChatVM, onBack: () -> Unit) {
    val s = vm.settings
    Column(Modifier.fillMaxSize().background(C.bg)) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconBtn(Ic.Back, onBack)
            Text("Настройки", color = C.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        }
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item { ModelsSection(vm) }
            item { GithubSection(vm) }
            item { FolderSection(vm) }
            item { AgentSection(vm) }
            item { TerminalSection(vm) }
            item { OverlaySection(vm) }
            item { SoundSection(vm) }
            item { ThemeSection(vm) }
            item { McpSection(vm) }
            item { SkillsSection(vm) }
            item { SafetySection() }
        }
    }
}

// ------------------------------------------------------------ Оформление

@Composable
private fun ThemeSection(vm: ChatVM) {
    val s = vm.settings
    Section("Оформление", Ic.Sparkle) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Светлая тема", color = C.text, fontWeight = FontWeight.Medium)
                Text("Переключить оформление интерфейса", color = C.textDim, fontSize = 12.sp)
            }
            Switch(s.theme == "light", { on ->
                C.applyTheme(on)
                vm.update(s.copy(theme = if (on) "light" else "dark"))
            }, colors = sw())
        }
    }
}

// ------------------------------------------------------------ Модели

@Composable
private fun ModelsSection(vm: ChatVM) {
    val s = vm.settings
    var adding by remember { mutableStateOf(false) }
    Section("Модели", Ic.Sparkle) {
        if (s.profiles.isEmpty()) Text("Пока нет ни одной модели. Добавьте название, ссылку и API-ключ — список моделей загрузится сам.", color = C.textDim, fontSize = 14.sp)
        s.profiles.forEach { p ->
            val active = p.id == (vm.profile?.id)
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (active) C.surface3 else C.surface2)
                    .clickable { vm.update(s.copy(activeProfile = p.id)) }.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ProviderIcon(p.providerIcon.ifBlank { Providers.guessFromModel(p.model) }, p.title, 36.dp)
                Column(Modifier.weight(1f)) {
                    Text(p.title, color = C.text, fontWeight = FontWeight.Medium)
                    Text(p.model, color = C.textDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                AnimatedVisibility(active) { Icon(Ic.Check, 18.dp, C.white) }
                Pressable({ vm.update(s.copy(profiles = s.profiles - p, activeProfile = if (active) "" else s.activeProfile)) }, Modifier.size(36.dp)) {
                    Icon(Ic.Trash, 18.dp, C.textFaint)
                }
            }
        }
        Btn("Добавить модель", { adding = true }, primary = true, icon = Ic.Plus)
    }
    if (adding) AddModelDialog(onDismiss = { adding = false }) { p ->
        vm.update(s.copy(profiles = s.profiles + p, activeProfile = p.id)); adding = false
    }
}

@Composable
private fun AddModelDialog(onDismiss: () -> Unit, onSave: (ModelProfile) -> Unit) {
    val scope = rememberCoroutineScope()
    var preset by remember { mutableStateOf<Preset?>(null) }
    var title by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var models by remember { mutableStateOf<List<String>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var inputPrice by remember { mutableStateOf("") }
    var outputPrice by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    var q by remember { mutableStateOf("") }

    androidx.compose.ui.window.Dialog(onDismiss, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        LazyColumn(
            Modifier.padding(16.dp).clip(RoundedCornerShape(22.dp)).background(C.surface).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Text("Новая модель", color = C.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold) }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(Providers.presets) { p ->
                        val sel = preset == p
                        Row(
                            Modifier.clip(RoundedCornerShape(20.dp)).background(if (sel) C.white else C.surface3)
                                .clickable { preset = p; title = p.title.takeIf { p.baseUrl.isNotEmpty() } ?: title; url = p.baseUrl.ifEmpty { url } }
                                .padding(start = 6.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            ProviderIcon(p.icon, p.title, 22.dp)
                            Text(p.title, color = if (sel) C.black else C.text, fontSize = 13.sp)
                        }
                    }
                }
            }
            item { Field(title, { title = it }, "Название") }
            item { Field(url, { url = it }, "Ссылка API (например https://api.openai.com/v1)") }
            item { Field(key, { key = it }, "API-ключ", secret = true) }
            item { Field(inputPrice, { inputPrice = it }, "Цена ввода, $ за 1M токенов (необязательно)") }
            item { Field(outputPrice, { outputPrice = it }, "Цена вывода, $ за 1M токенов (необязательно)") }
            item {
                Btn(if (loading) "Загружаю…" else "Загрузить модели", {
                    loading = true; err = null
                    scope.launch {
                        Api.listModels(url, key).onSuccess { models = it; if (it.isEmpty()) err = "Список пуст" }.onFailure { err = it.message }
                        loading = false
                    }
                }, icon = Ic.Download, enabled = !loading && url.isNotBlank())
            }
            err?.let { e -> item { Text(e, color = C.textDim, fontSize = 12.sp) } }
            item { Field(model, { model = it }, "Название модели (можно вписать вручную)") }
            if (models.isNotEmpty()) {
                item { Field(q, { q = it }, "Поиск по ${models.size} моделям") }
                items(models.filter { it.contains(q, true) }.take(80)) { m ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (m == model) C.surface3 else C.surface2)
                            .clickable { model = m }.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ProviderIcon(Providers.guessFromModel(m).ifBlank { preset?.icon.orEmpty() }, m, 24.dp)
                        Text(m, color = C.text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        if (m == model) Icon(Ic.Check, 16.dp, C.white)
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onDismiss) { Text("Отмена", color = C.textDim) }
                    Spacer(Modifier.width(8.dp))
                    Btn("Сохранить", {
                        onSave(ModelProfile(title = title.ifBlank { model }, baseUrl = url, apiKey = key, model = model,
                            providerIcon = preset?.icon.orEmpty().ifBlank { Providers.guessFromModel(model) },
                            inputPrice = inputPrice.trim().toDoubleOrNull() ?: 0.0,
                            outputPrice = outputPrice.trim().toDoubleOrNull() ?: 0.0))
                    }, primary = true, enabled = url.isNotBlank() && model.isNotBlank())
                }
            }
        }
    }
}

// ------------------------------------------------------------ GitHub

@Composable
internal fun GithubSection(vm: ChatVM) {
    val s = vm.settings
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf<GitHub.DeviceCode?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    Section("GitHub", Ic.Github) {
        if (s.githubToken.isNotBlank()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Ic.Check, 18.dp, C.white); Text("Подключено. Токен доступен агенту как GITHUB_TOKEN", color = C.text, fontSize = 14.sp)
            }
            Btn("Отключить", { vm.update(s.copy(githubToken = "")); code = null }, icon = Ic.Close)
        } else {
            Text("Нажмите «Получить ключ», затем подтвердите код на github.com. Нужен Client ID вашего OAuth App (Settings → Developer settings → OAuth Apps → включить Device Flow).", color = C.textDim, fontSize = 13.sp)
            Field(s.githubClientId, { vm.update(s.copy(githubClientId = it.trim())) }, "GitHub Client ID")
            Btn("Получить ключ", {
                status = null
                scope.launch {
                    GitHub.start(s.githubClientId).onSuccess { d ->
                        code = d
                        clip.setText(AnnotatedString(d.userCode))
                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(d.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        GitHub.waitForToken(s.githubClientId, d)
                            .onSuccess { t -> vm.update(vm.settings.copy(githubToken = t)); code = null }
                            .onFailure { status = it.message; code = null }
                    }.onFailure { status = it.message }
                }
            }, primary = true, icon = Ic.Key, enabled = s.githubClientId.isNotBlank())
            AnimatedVisibility(
                visible = code != null,
                enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
            ) {
                code?.let { d ->
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.surface2).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Введите этот код на GitHub (уже скопирован):", color = C.textDim, fontSize = 13.sp)
                        SelectionContainer { Text(d.userCode, color = C.white, fontSize = 28.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold) }

                        Text("Или перейдите по ссылке:", color = C.textDim, fontSize = 13.sp)
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(C.surface3)
                                .clickable { clip.setText(AnnotatedString(d.url)) }.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Ic.Link, 16.dp, C.textDim)
                            Text(d.url, color = C.text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Icon(Ic.Copy, 16.dp, C.textFaint)
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Btn("Открыть страницу", { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(d.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }, primary = true, icon = Ic.Link)
                            Btn("Копировать ссылку", { clip.setText(AnnotatedString(d.url)) }, icon = Ic.Copy)
                        }

                        Text("Жду подтверждения…", color = C.textFaint, fontSize = 12.sp)
                    }
                }
            }
            status?.let { Text(it, color = C.textDim, fontSize = 12.sp) }
        }
    }
}

// ------------------------------------------------------------ Папка

@Composable
private fun FolderSection(vm: ChatVM) {
    val s = vm.settings
    val ctx = LocalContext.current
    var picking by remember { mutableStateOf(false) }
    Section("Корневая папка агента", Ic.Folder) {
        Text("Здесь агент хранит файлы и запускает команды. Файловые инструменты не выходят за её пределы.", color = C.textDim, fontSize = 13.sp)
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.surface2).padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Ic.Folder, 18.dp); Text(s.rootDir, color = C.text, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Btn("Выбрать папку", { picking = true }, primary = true, icon = Ic.Folder)
            if (!hasAllFilesAccess()) Btn("Доступ к файлам", { requestAllFilesAccess(ctx) }, icon = Ic.Shield)
        }
    }
    if (picking) FolderPicker(s.rootDir, { vm.update(s.copy(rootDir = it)); picking = false }) { picking = false }
}

// ------------------------------------------------------------ Лимит шагов агента

@Composable
private fun AgentSection(vm: ChatVM) {
    val s = vm.settings
    Section("Лимит шагов агента", Ic.Brain) {
        Text("Сколько циклов «ИИ → инструменты» агент делает за один ответ. Введи положительное число или inf — без ограничения. 0 нельзя.", color = C.textDim, fontSize = 13.sp)
        Field(s.maxSteps, { v -> vm.update(s.copy(maxSteps = v)) }, "Макс. шагов (число или inf)")
        val v = s.maxSteps.trim()
        val valid = v.equals("inf", ignoreCase = true) || (v.toIntOrNull()?.takeIf { it > 0 } != null)
        if (!valid) {
            Text("Недопустимо: введи положительное число или inf.", color = Color(0xFFF87171), fontSize = 12.sp)
        } else {
            Text(if (v.equals("inf", ignoreCase = true)) "Агент может работать без ограничения шагов." else "Лимит: $v шагов.", color = C.textFaint, fontSize = 12.sp)
        }
    }
}

// ------------------------------------------------------------ Терминал / Python / root

@Composable
private fun TerminalSection(vm: ChatVM) {
    val s = vm.settings
    val scope = rememberCoroutineScope()
    var msg by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var pkg by remember { mutableStateOf("") }
    var termOk by remember { mutableStateOf(vm.terminal.terminalInstalled) }
    Section("Терминал, Python и root", Ic.Terminal) {
        Btn(if (termOk) "Терминал установлен · переустановить" else "Скачать терминал (busybox)", {
            busy = true; msg = null
            scope.launch {
                vm.terminal.installTerminal { msg = it }.onSuccess { msg = it; termOk = true }.onFailure { msg = "Ошибка: ${it.message}" }
                busy = false
            }
        }, icon = Ic.Download, enabled = !busy)
        Btn("Подготовить Python", {
            busy = true; msg = "Запускаю Python…"
            scope.launch { vm.terminal.initPython().onSuccess { msg = "Готово: $it" }.onFailure { msg = "Ошибка: ${it.message}" }; busy = false }
        }, icon = Ic.Python, enabled = !busy)
        Field(pkg, { pkg = it }, "Python-пакет (pure-python, напр. requests)")
        Btn("Установить пакет", {
            busy = true; msg = "Скачиваю $pkg…"
            scope.launch { vm.terminal.installPyPackage(pkg.trim()).onSuccess { msg = it }.onFailure { msg = "Ошибка: ${it.message}" }; busy = false }
        }, enabled = !busy && pkg.isNotBlank())
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Root-доступ", color = C.text, fontWeight = FontWeight.Medium)
                Text("Команды bash идут через su. Опасные команды блокируются всегда.", color = C.textDim, fontSize = 12.sp)
            }
            Switch(s.rootAccess, { want ->
                if (!want) vm.update(s.copy(rootAccess = false))
                else scope.launch {
                    msg = "Запрашиваю root…"
                    val ok = withContext(Dispatchers.IO) {
                        runCatching {
                            val p = Runtime.getRuntime().exec(arrayOf("su", "-c", "id"))
                            p.inputStream.bufferedReader().readText().contains("uid=0") && p.waitFor() == 0
                        }.getOrDefault(false)
                    }
                    if (ok) { vm.update(vm.settings.copy(rootAccess = true)); msg = "Root выдан" } else msg = "Root недоступен или отклонён"
                }
            }, colors = sw())
        }
        AnimatedVisibility(msg != null) { Text(msg.orEmpty(), color = C.textDim, fontSize = 13.sp) }
    }
}

// ------------------------------------------------------------ MCP

@Composable
internal fun McpSection(vm: ChatVM) {
    val s = vm.settings
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    var adding by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    Section("Коннекторы (MCP)", Ic.Plug) {
        Text("Подключаются по-настоящему: ИИ получает инструменты сервера через API.", color = C.textDim, fontSize = 13.sp)
        s.mcp.forEach { m ->
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.surface2).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(m.name, color = C.text, fontWeight = FontWeight.Medium)
                        Text(m.url, color = C.textDim, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Switch(m.enabled, { v -> vm.update(s.copy(mcp = s.mcp.map { if (it.id == m.id) it.copy(enabled = v) else it })) }, colors = sw())
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Btn("Проверить", {
                        info = info + (m.id to "Проверяю…")
                        scope.launch {
                            val r = McpClient(m).tools()
                            info = info + (m.id to r.fold({ "Инструментов: ${it.size}" }, { "Ошибка: ${it.message}" }))
                        }
                    })
                    Btn(if (m.oauthToken.isNotBlank()) "Авторизован [OK]" else "Войти (OAuth)", {
                        info = info + (m.id to "Открываю браузер для входа…")
                        scope.launch {
                            McpOAuth.authorize(ctx, m).onSuccess { upd ->
                                vm.update(vm.settings.copy(mcp = vm.settings.mcp.map { if (it.id == m.id) upd else it }))
                                info = info + (m.id to "Вход выполнен")
                            }.onFailure { info = info + (m.id to "Ошибка входа: ${it.message}") }
                        }
                    }, icon = Ic.Key)
                    Btn("Удалить", { vm.update(s.copy(mcp = s.mcp - m)) }, icon = Ic.Trash)
                }
                info[m.id]?.let { Text(it, color = C.textDim, fontSize = 12.sp) }
            }
        }
        Btn("Добавить коннектор", { adding = true }, primary = true, icon = Ic.Plus)
    }
    if (adding) {
        var name by remember { mutableStateOf("") }; var url by remember { mutableStateOf("") }
        var hn by remember { mutableStateOf("Authorization") }; var hv by remember { mutableStateOf("") }
        androidx.compose.ui.window.Dialog({ adding = false }) {
            Column(Modifier.clip(RoundedCornerShape(22.dp)).background(C.surface).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Новый MCP-коннектор", color = C.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Field(name, { name = it }, "Название")
                Field(url, { url = it }, "URL сервера (HTTP)")
                Field(hn, { hn = it }, "Имя заголовка")
                Field(hv, { hv = it }, "Значение (например Bearer …)", secret = true)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton({ adding = false }) { Text("Отмена", color = C.textDim) }
                    Btn("Добавить", { vm.update(s.copy(mcp = s.mcp + McpServer(name = name.ifBlank { url }, url = url.trim(), headerName = hn, headerValue = hv))); adding = false },
                        primary = true, enabled = url.isNotBlank())
                }
            }
        }
    }
}

// ------------------------------------------------------------ Скиллы

@Composable
private fun SkillsSection(vm: ChatVM) {
    val s = vm.settings
    val ctx = LocalContext.current
    var adding by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let {
            val text = runCatching { ctx.contentResolver.openInputStream(it)!!.bufferedReader().readText() }.getOrNull() ?: return@let
            val name = Regex("(?m)^name:\\s*(.+)$").find(text)?.groupValues?.get(1)?.trim()
                ?: it.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: "skill"
            vm.update(vm.settings.copy(skills = vm.settings.skills + Skill(name = name, content = text)))
        }
    }
    Section("Скиллы для ИИ", Ic.Book) {
        Text("Включённые скиллы отправляются самой модели через API (не агенту). Можно удалять.", color = C.textDim, fontSize = 13.sp)
        s.skills.forEach { k ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.surface2).padding(start = 12.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(k.name, color = C.text, fontWeight = FontWeight.Medium)
                    if (k.description.isNotBlank()) Text(k.description, color = C.textDim, fontSize = 12.sp, maxLines = 1)
                }
                Switch(k.enabled, { v -> vm.update(s.copy(skills = s.skills.map { if (it.id == k.id) it.copy(enabled = v) else it })) }, colors = sw())
                Pressable({ vm.update(s.copy(skills = s.skills - k)) }, Modifier.size(44.dp)) { Icon(Ic.Trash, 18.dp, C.textFaint) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Btn("Написать", { adding = true }, primary = true, icon = Ic.Edit)
            Btn("Из файла (.md)", { picker.launch("*/*") }, icon = Ic.File)
        }
    }
    if (adding) {
        var name by remember { mutableStateOf("") }; var content by remember { mutableStateOf("") }
        androidx.compose.ui.window.Dialog({ adding = false }) {
            Column(Modifier.clip(RoundedCornerShape(22.dp)).background(C.surface).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Новый скилл", color = C.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Field(name, { name = it }, "Название")
                Field(content, { content = it }, "Содержимое скилла", single = false, mod = Modifier.heightIn(min = 160.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton({ adding = false }) { Text("Отмена", color = C.textDim) }
                    Btn("Добавить", { vm.update(s.copy(skills = s.skills + Skill(name = name.ifBlank { "skill" }, content = content))); adding = false },
                        primary = true, enabled = content.isNotBlank())
                }
            }
        }
    }
}

// ------------------------------------------------------------ Защита

@Composable
private fun SafetySection() {
    var open by remember { mutableStateOf(false) }
    Section("Защита от опасных команд", Ic.Shield) {
        Text("Эти команды блокируются всегда — и с root, и без. ИИ не может их обойти или отключить.", color = C.textDim, fontSize = 13.sp)
        Btn(if (open) "Скрыть список" else "Показать список (${Safety.rules.size})", { open = !open })
        AnimatedVisibility(open) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Safety.rules.forEach {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Ic.Close, 14.dp, C.textDim); Text(it.title, color = C.text, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}
