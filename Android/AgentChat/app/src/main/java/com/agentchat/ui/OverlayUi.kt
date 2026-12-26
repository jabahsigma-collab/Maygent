package com.agentchat.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agentchat.ChatVM
import com.agentchat.core.OverlayHost
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Содержимое плавающего окна.
 * Шапка: перетаскивание (нативная область сервиса) + развернуть/свернуть, открыть приложение, закрыть.
 * Низ: [прямоугольник — голос] [поле ввода] [круг — отправить; удержание → «со скриншотом»].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun OverlayUi(vm: ChatVM, host: OverlayHost) {
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    val fieldSource = remember { MutableInteractionSource() }
    val list = rememberLazyListState()
    var text by remember { mutableStateOf("") }
    var showShot by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<String?>(null) }
    val expanded = host.expanded

    // тап по полю → окно становится фокусируемым, чтобы показалась клавиатура
    LaunchedEffect(fieldSource) {
        fieldSource.interactions.collect {
            if (it is PressInteraction.Press) {
                host.setFocusable(true)
                delay(120)
                focus.requestFocus()
                keyboard?.show()
            }
        }
    }
    LaunchedEffect(showShot) { if (showShot) { delay(4000); showShot = false } }
    LaunchedEffect(info) { if (info != null) { delay(4000); info = null } }
    LaunchedEffect(vm.sendTick) {
        if (vm.sendTick > 0 && vm.messages.isNotEmpty()) {
            val idx = vm.messages.indexOfLast { it.role == "user" }
            if (idx >= 0) list.scrollToItem(idx)
        }
    }

    fun finishSend() {
        text = ""
        host.voice.stop()
        host.setFocusable(false)
        keyboard?.hide()
        host.setExpandedState(true)
    }

    fun send(withShot: Boolean) {
        if (vm.running) { vm.stop(); return }
        if (vm.profile == null) { info = "Добавьте модель в настройках приложения"; return }
        if (text.isBlank() && !withShot) return
        showShot = false
        scope.launch {
            if (withShot) {
                val bmp = host.screenshot()
                if (bmp == null) { info = "Скриншоты выключены: Настройки → Плавающий помощник"; return@launch }
                vm.attachBitmap(bmp)
            }
            vm.send(text.ifBlank { "Что на экране?" })
            finishSend()
        }
    }

    CompositionLocalProvider(LocalSelectable provides false) {
        Column(
            (if (expanded) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
                .clip(RoundedCornerShape(22.dp)).background(C.surface).border(1.dp, C.border, RoundedCornerShape(22.dp))
                .animateContentSize(),
        ) {
            // ---- шапка
            Row(Modifier.fillMaxWidth().height(36.dp).padding(start = 12.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Box(Modifier.width(34.dp).height(4.dp).clip(CircleShape).background(C.textFaint))
                }
                Pressable({ host.setExpandedState(!expanded) }, Modifier.size(34.dp)) { Icon(if (expanded) Ic.Down else Ic.Up, 18.dp, C.textDim) }
                Pressable({ host.openApp() }, Modifier.size(34.dp)) { Icon(Ic.Chat, 18.dp, C.textDim) }
                Pressable({ host.close() }, Modifier.size(34.dp)) { Icon(Ic.Close, 18.dp, C.textDim) }
            }

            // ---- ответ ИИ (в раскрытом режиме)
            if (expanded) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (vm.messages.isEmpty()) {
                        Text("Напишите сообщение — ответ появится здесь", color = C.textFaint, fontSize = 13.sp, modifier = Modifier.align(Alignment.Center).padding(24.dp))
                    } else LazyColumn(
                        state = list, modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 56.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        itemsIndexed(vm.messages, key = { _, m -> m.id }) { i, m ->
                            MessageView(m, thinking = vm.running && i == vm.messages.lastIndex, prices = vm.profile?.let { it.inputPrice to it.outputPrice })
                        }
                        if (vm.canResume) item(key = "resume") {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                                Btn("Продолжить", { vm.resume() }, primary = true, icon = Ic.Refresh)
                            }
                        }
                    }
                    // значок уголка для изменения размера (сама зона нажатия — нативная, в сервисе)
                    Icon(Ic.Grip, 16.dp, C.textFaint, Modifier.align(Alignment.BottomEnd).padding(10.dp))
                }
            }

            info?.let { Text(it, color = C.textDim, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) }

            // ---- «Со скриншотом» (появляется при удержании кнопки отправки)
            AnimatedVisibility(showShot, enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut()) {
                Row(Modifier.fillMaxWidth().padding(end = 10.dp, bottom = 4.dp), horizontalArrangement = Arrangement.End) {
                    Pressable(
                        { send(true) },
                        Modifier.clip(RoundedCornerShape(18.dp)).background(C.white).padding(horizontal = 14.dp, vertical = 9.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Ic.Camera, 16.dp, C.black)
                            Text("Отправить со скриншотом", color = C.black, fontSize = 13.sp)
                        }
                    }
                }
            }

            // ---- строка ввода
            Row(
                Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 8.dp, top = 2.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // слева — прямоугольная кнопка «голосом»
                val listening = host.voice.listening
                val pulse by rememberInfiniteTransition(label = "mic").animateFloat(
                    0.55f, 1f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "m",
                )
                Pressable({
                    if (listening) host.voice.stop() else {
                        val base = text.trim()
                        host.voice.start(
                            onText = { t -> text = if (base.isEmpty()) t else "$base $t" },
                            onError = { e -> info = e },
                        )
                    }
                }, Modifier.size(width = 44.dp, height = 40.dp).clip(RoundedCornerShape(10.dp)).background(if (listening) C.white else C.surface3)
                ) { Icon(Ic.Mic, 20.dp, if (listening) C.black else C.text, Modifier.alpha(if (listening) pulse else 1f)) }

                // поле ввода
                Box(Modifier.weight(1f).heightIn(min = 40.dp).clip(RoundedCornerShape(20.dp)).background(C.surface2).padding(horizontal = 14.dp, vertical = 10.dp)) {
                    if (text.isEmpty()) Text(if (listening) "Слушаю…" else "Сообщение…", color = C.textFaint, fontSize = 15.sp)
                    BasicTextField(
                        value = text, onValueChange = { text = it },
                        textStyle = TextStyle(color = C.text, fontSize = 15.sp),
                        cursorBrush = SolidColor(C.white), maxLines = 4,
                        interactionSource = fieldSource,
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                }

                // справа — круглая кнопка «отправить» (удержание → «со скриншотом»)
                val canSend = text.isNotBlank() || vm.running
                val bg by animateColorAsState(if (canSend) C.white else C.surface3, label = "sbg")
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(bg).combinedClickable(
                        onClick = { send(false) },
                        onLongClick = { showShot = true },
                    ),
                    contentAlignment = Alignment.Center,
                ) {
                    AnimatedContent(vm.running, transitionSpec = { (scaleIn() + fadeIn()) togetherWith (scaleOut() + fadeOut()) }, label = "si") { r ->
                        Icon(if (r) Ic.Stop else Ic.Up, 20.dp, if (canSend) C.black else C.textFaint)
                    }
                }
            }
        }
    }
}
