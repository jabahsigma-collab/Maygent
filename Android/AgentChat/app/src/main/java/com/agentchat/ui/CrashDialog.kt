package com.agentchat.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

/** Показывается после вылета: чат восстановлен, а текст ошибки можно скопировать и отправить разработчику. */
@Composable
fun CrashDialog(report: String, onClose: () -> Unit) {
    val clip = LocalClipboardManager.current
    Dialog(onClose) {
        Column(Modifier.clip(RoundedCornerShape(20.dp)).background(C.surface).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Приложение закрылось из-за ошибки", color = C.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text("Чат и сообщения сохранены — можно нажать «Продолжить» в чате.", color = C.textDim, fontSize = 13.sp)
            Box(Modifier.heightIn(max = 260.dp).clip(RoundedCornerShape(10.dp)).background(C.black).verticalScroll(rememberScrollState()).padding(10.dp)) {
                SelectionContainer { Text(report.take(6000), color = C.textDim, fontSize = 10.sp, fontFamily = FontFamily.Monospace) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                Btn("Копировать", { clip.setText(AnnotatedString(report)) }, icon = Ic.Copy)
                Btn("Закрыть", onClose, primary = true)
            }
        }
    }
}
