package com.agentchat.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import java.io.File

fun hasAllFilesAccess(): Boolean =
    if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager() else true

fun requestAllFilesAccess(ctx: android.content.Context) {
    if (Build.VERSION.SDK_INT >= 30) {
        val i = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${ctx.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(i) }.onFailure {
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    } else {
        // Android 7–10: обычное разрешение хранилища запрашивается системой при первом доступе
    }
}

/** Визуальный выбор корневой папки: листаем папки касанием, без ввода путей текстом. */
@Composable
fun FolderPicker(start: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val home = Environment.getExternalStorageDirectory()
    var cur by remember { mutableStateOf(File(start).takeIf { it.isDirectory } ?: home) }
    var newName by remember { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    val dirs = remember(cur, tick) {
        cur.listFiles()?.filter { it.isDirectory && !it.name.startsWith(".") }?.sortedBy { it.name.lowercase() } ?: emptyList()
    }
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.clip(RoundedCornerShape(20.dp)).background(C.surface).padding(16.dp)) {
            Text("Выберите папку", color = C.text, fontSize = 18.sp)
            Spacer(Modifier.height(4.dp))
            Text(cur.absolutePath, color = C.textDim, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.heightIn(max = 340.dp)) {
                if (cur.parentFile != null && cur.absolutePath != "/") item {
                    Row(Modifier.fillMaxWidth().clickable { cur = cur.parentFile!! }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Ic.Back, 20.dp, C.textDim); Spacer(Modifier.width(12.dp)); Text("Наверх", color = C.textDim)
                    }
                }
                items(dirs, key = { it.absolutePath }) { d ->
                    Row(Modifier.fillMaxWidth().clickable { cur = d }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Ic.Folder, 20.dp, C.white); Spacer(Modifier.width(12.dp))
                        Text(d.name, color = C.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (dirs.isEmpty()) item { Text("Нет вложенных папок", color = C.textFaint, modifier = Modifier.padding(12.dp)) }
            }
            if (creating) {
                OutlinedTextField(newName, { newName = it }, singleLine = true, label = { Text("Имя новой папки") }, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    TextButton({ creating = false }) { Text("Отмена", color = C.textDim) }
                    TextButton({
                        if (newName.isNotBlank()) { File(cur, newName.trim()).mkdirs(); cur = File(cur, newName.trim()); newName = ""; creating = false; tick++ }
                    }) { Text("Создать", color = C.white) }
                }
            } else {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton({ creating = true }) { Icon(Ic.Plus, 16.dp, C.textDim); Spacer(Modifier.width(6.dp)); Text("Новая папка", color = C.textDim) }
                    Spacer(Modifier.weight(1f))
                    TextButton(onDismiss) { Text("Отмена", color = C.textDim) }
                    Button({ onPick(cur.absolutePath) }, colors = ButtonDefaults.buttonColors(containerColor = C.white, contentColor = C.black)) { Text("Выбрать") }
                }
            }
        }
    }
}
