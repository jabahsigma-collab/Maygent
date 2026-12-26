package com.agentchat.ui

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private sealed interface Block {
    data class Text(val s: String) : Block
    data class Code(val lang: String, val code: String) : Block
}

private fun split(src: String): List<Block> {
    val out = ArrayList<Block>()
    val lines = src.split("\n")
    var i = 0
    val buf = StringBuilder()
    fun flush() { if (buf.isNotBlank()) out.add(Block.Text(buf.toString().trimEnd())); buf.clear() }
    while (i < lines.size) {
        val l = lines[i]
        if (l.trimStart().startsWith("```")) {
            flush()
            val lang = l.trim().removePrefix("```").trim()
            val code = StringBuilder(); i++
            var closed = false
            while (i < lines.size) {
                if (lines[i].trimStart().startsWith("```")) { closed = true; break }
                code.append(lines[i]).append('\n'); i++
            }
            out.add(Block.Code(lang, code.toString().trimEnd('\n')))
            i++
            if (!closed) break
        } else { buf.append(l).append('\n'); i++ }
    }
    flush()
    return out
}

private fun inline(s: String): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < s.length) {
        when {
            s.startsWith("**", i) && s.indexOf("**", i + 2) > 0 -> {
                val e = s.indexOf("**", i + 2)
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(s.substring(i + 2, e)) }; i = e + 2
            }
            s[i] == '`' && s.indexOf('`', i + 1) > 0 -> {
                val e = s.indexOf('`', i + 1)
                withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = C.surface3, fontSize = 14.sp)) { append(" " + s.substring(i + 1, e) + " ") }
                i = e + 1
            }
            s[i] == '*' && i + 1 < s.length && s[i + 1] != ' ' && s.indexOf('*', i + 1) > 0 -> {
                val e = s.indexOf('*', i + 1)
                withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(s.substring(i + 1, e)) }; i = e + 1
            }
            else -> { append(s[i]); i++ }
        }
    }
}

@Composable
fun Markdown(text: String) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        split(text).forEach { b ->
            when (b) {
                is Block.Code -> CodeBlock(b.lang, b.code)
                is Block.Text -> TextBlock(b.s)
            }
        }
    }
}

@Composable
private fun TextBlock(s: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        s.split("\n").forEach { raw ->
            val l = raw.trimEnd()
            when {
                l.isBlank() -> Spacer(Modifier.height(4.dp))
                l.startsWith("### ") -> Text(inline(l.drop(4)), color = C.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                l.startsWith("## ") -> Text(inline(l.drop(3)), color = C.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                l.startsWith("# ") -> Text(inline(l.drop(2)), color = C.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                l.startsWith("> ") -> Row(Modifier.height(IntrinsicSize.Min)) {
                    Box(Modifier.width(3.dp).fillMaxHeight().background(C.textFaint))
                    Text(inline(l.drop(2)), color = C.textDim, fontSize = 15.sp, modifier = Modifier.padding(start = 10.dp))
                }
                Regex("""^\s*[-*•]\s+.*""").matches(l) -> Row {
                    Text("•", color = C.textDim, modifier = Modifier.padding(end = 8.dp, start = 4.dp))
                    Text(inline(l.replaceFirst(Regex("""^\s*[-*•]\s+"""), "")), color = C.text, fontSize = 15.sp, lineHeight = 22.sp)
                }
                Regex("""^\s*\d+[.)]\s+.*""").matches(l) -> {
                    val n = Regex("""^\s*(\d+)""").find(l)!!.groupValues[1]
                    Row {
                        Text("$n.", color = C.textDim, modifier = Modifier.padding(end = 8.dp, start = 2.dp))
                        Text(inline(l.replaceFirst(Regex("""^\s*\d+[.)]\s+"""), "")), color = C.text, fontSize = 15.sp, lineHeight = 22.sp)
                    }
                }
                l.trim() == "---" -> Box(Modifier.fillMaxWidth().height(1.dp).background(C.border))
                else -> Text(inline(l), color = C.text, fontSize = 15.sp, lineHeight = 23.sp)
            }
        }
    }
}

@Composable
fun CodeBlock(lang: String, code: String) {
    val clip = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { delay(1500); copied = false } }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.black).border(1.dp, C.border, RoundedCornerShape(12.dp))
    ) {
        Row(
            Modifier.fillMaxWidth().background(C.surface2).padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(lang.ifBlank { "code" }, color = C.textDim, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Row(
                Modifier.clip(RoundedCornerShape(8.dp)).clickable { clip.setText(AnnotatedString(code)); copied = true }
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Crossfade(copied, label = "copy") { c ->
                    Icon(if (c) Ic.Check else Ic.Copy, 16.dp, if (c) C.white else C.textDim)
                }
                Text(if (copied) "Скопировано" else "Копировать", color = C.textDim, fontSize = 12.sp)
            }
        }
        Text(
            code, color = C.text, fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 19.sp,
            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(12.dp),
        )
    }
}
