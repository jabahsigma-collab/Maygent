package com.agentchat.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.agentchat.ChatVM
import com.agentchat.core.Attachment
import com.agentchat.core.Effort
import java.io.File

/** Вложение: миниатюра для фото или «чип» с именем для кода/текста. remove != null → есть крестик. */
@Composable
fun AttachmentChip(a: Attachment, remove: (() -> Unit)?) {
    Box {
        if (a.kind == "image") {
            AsyncImage(
                model = File(a.path), contentDescription = a.name, contentScale = ContentScale.Crop,
                modifier = Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)).background(C.surface3),
            )
        } else {
            Row(
                Modifier.height(64.dp).widthIn(max = 160.dp).clip(RoundedCornerShape(12.dp)).background(C.surface3).padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Ic.File, 18.dp, C.text)
                Text(a.name, color = C.text, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (remove != null) Pressable(
            remove, Modifier.align(Alignment.TopEnd).padding(3.dp).size(20.dp).clip(CircleShape).background(C.black.copy(alpha = 0.75f)),
        ) { Icon(Ic.Close, 12.dp, C.white) }
    }
}

@Composable
fun InputBar(vm: ChatVM) {
    var text by remember { mutableStateOf(vm.draft) }
    var attachMenu by remember { mutableStateOf(false) }
    var effortMenu by remember { mutableStateOf(false) }
    val photos = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { l -> l.forEach { vm.attach(it) } }
    val files = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { l -> l.forEach { vm.attach(it) } }

    Column(
        Modifier.fillMaxWidth().padding(12.dp).clip(RoundedCornerShape(26.dp)).background(C.surface2)
            .border(1.dp, C.border, RoundedCornerShape(26.dp)).padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 6.dp)
            .animateContentSize(),
    ) {
        AnimatedVisibility(vm.pending.isNotEmpty()) {
            LazyRow(Modifier.padding(bottom = 8.dp, start = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(vm.pending, key = { it.id }) { a -> AttachmentChip(a) { vm.removePending(a) } }
            }
        }
        vm.attachError?.let { Text(it, color = C.textDim, fontSize = 12.sp, modifier = Modifier.padding(start = 6.dp, bottom = 6.dp)) }

        Box(Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 4.dp, bottom = 6.dp)) {
            if (text.isEmpty()) Text("Сообщение…", color = C.textFaint, fontSize = 16.sp)
            BasicTextField(
                value = text, onValueChange = { text = it; vm.saveDraft(it) },
                textStyle = TextStyle(color = C.text, fontSize = 16.sp),
                cursorBrush = SolidColor(C.white), maxLines = 6, modifier = Modifier.fillMaxWidth(),
            )
        }

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // ---- «+» : фото / файл с кодом
            Box {
                Pressable({ attachMenu = true }, Modifier.size(38.dp).clip(CircleShape).background(C.surface3)) { Icon(Ic.Plus, 20.dp) }
                DropdownMenu(attachMenu, { attachMenu = false }, modifier = Modifier.background(C.surface2)) {
                    DropdownMenuItem(
                        text = { Text("Фото", color = C.text) }, leadingIcon = { Icon(Ic.Image, 18.dp, C.textDim) },
                        onClick = { attachMenu = false; photos.launch("image/*") },
                    )
                    DropdownMenuItem(
                        text = { Text("Файл / код", color = C.text) }, leadingIcon = { Icon(Ic.File, 18.dp, C.textDim) },
                        onClick = { attachMenu = false; files.launch("*/*") },
                    )
                }
            }

            // ---- Уровень размышления (DeepSeek)
            if (vm.profile?.isDeepSeek == true) {
                val cur = vm.settings.effort
                Box {
                    Row(
                        Modifier.clip(RoundedCornerShape(19.dp)).background(C.surface3).clickable { effortMenu = true }
                            .height(38.dp).padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(Ic.Brain, 16.dp, if (cur == "off") C.textFaint else C.white)
                        Text(if (cur == "off") "Без раздумий" else cur, color = C.text, fontSize = 13.sp)
                        val rot by animateFloatAsState(if (effortMenu) 180f else 0f, label = "effrot")
                        Icon(Ic.Chevron, 14.dp, C.textDim, Modifier.rotate(rot))
                    }
                    DropdownMenu(effortMenu, { effortMenu = false }, modifier = Modifier.background(C.surface2)) {
                        Text("Усилие размышления", color = C.textFaint, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                        listOf("off") .plus(Effort.levels).forEach { lvl ->
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(if (lvl == "off") "Выкл (thinking disabled)" else lvl, color = C.text, fontWeight = if (lvl == cur) FontWeight.Bold else FontWeight.Normal)
                                        if (lvl != "off") Text("на сервере → ${Effort.mapped(lvl)}", color = C.textFaint, fontSize = 11.sp)
                                    }
                                },
                                trailingIcon = { if (lvl == cur) Icon(Ic.Check, 16.dp, C.white) },
                                onClick = { vm.update(vm.settings.copy(effort = lvl)); effortMenu = false },
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.weight(1f))

            val canSend = text.isNotBlank() || vm.pending.isNotEmpty() || vm.running
            val bg by animateColorAsState(if (canSend) C.white else C.surface3, label = "sendbg")
            Pressable(
                { if (vm.running) vm.stop() else if (text.isNotBlank() || vm.pending.isNotEmpty()) { vm.send(text); text = ""; vm.clearDraft() } },
                Modifier.size(42.dp).clip(CircleShape).background(bg),
            ) {
                AnimatedContent(vm.running, transitionSpec = { (scaleIn() + fadeIn()) togetherWith (scaleOut() + fadeOut()) }, label = "sendicon") { r ->
                    Icon(if (r) Ic.Stop else Ic.Up, 20.dp, if (canSend) C.black else C.textFaint)
                }
            }
        }
    }
}
