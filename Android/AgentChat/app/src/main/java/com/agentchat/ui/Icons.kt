package com.agentchat.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Все иконки — SVG-пути (24x24, штриховые, в стиле Lucide). */
object Ic {
    private fun icon(name: String, vararg d: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            d.forEach { data ->
                addPath(
                    PathParser().parsePathString(normalizeArcs(data)).toNodes(),
                    stroke = SolidColor(Color.White),
                    strokeLineWidth = 1.8f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()

    val Send = icon("send", "M12 19V5", "M5 12l7-7 7 7")
    val Stop = ImageVector.Builder("stop", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.White)) { moveTo(7f, 7f); lineTo(17f, 7f); lineTo(17f, 17f); lineTo(7f, 17f); close() }
    }.build()
    val Menu = icon("menu", "M4 7h16", "M4 12h10", "M4 17h16")
    val Plus = icon("plus", "M12 5v14", "M5 12h14")
    val Settings = icon("settings",
        "M12 15a3 3 0 100-6 3 3 0 000 6z",
        "M19.4 15a1.7 1.7 0 00.3 1.8l.1.1a2 2 0 11-2.8 2.8l-.1-.1a1.7 1.7 0 00-1.8-.3 1.7 1.7 0 00-1 1.5V21a2 2 0 11-4 0v-.1a1.7 1.7 0 00-1.1-1.5 1.7 1.7 0 00-1.8.3l-.1.1a2 2 0 11-2.8-2.8l.1-.1a1.7 1.7 0 00.3-1.8 1.7 1.7 0 00-1.5-1H3a2 2 0 110-4h.1a1.7 1.7 0 001.5-1.1 1.7 1.7 0 00-.3-1.8l-.1-.1a2 2 0 112.8-2.8l.1.1a1.7 1.7 0 001.8.3H9a1.7 1.7 0 001-1.5V3a2 2 0 114 0v.1a1.7 1.7 0 001 1.5 1.7 1.7 0 001.8-.3l.1-.1a2 2 0 112.8 2.8l-.1.1a1.7 1.7 0 00-.3 1.8V9a1.7 1.7 0 001.5 1H21a2 2 0 110 4h-.1a1.7 1.7 0 00-1.5 1z")
    val Back = icon("back", "M15 18l-6-6 6-6")
    val Copy = icon("copy", "M9 9h11v11H9z", "M5 15V5h10")
    val Check = icon("check", "M5 12.5l4.5 4.5L19 7")
    val Trash = icon("trash", "M4 7h16", "M10 11v6", "M14 11v6", "M6 7l1 13h10l1-13", "M9 7V4h6v3")
    val Terminal = icon("terminal", "M4 5h16v14H4z", "M8 10l3 2-3 2", "M13 15h3")
    val Python = icon("python", "M9 3h4a3 3 0 013 3v4H8a3 3 0 00-3 3v1a3 3 0 003 3h1", "M15 21h-4a3 3 0 01-3-3v-4h8a3 3 0 003-3v-1a3 3 0 00-3-3h-1")
    val Folder = icon("folder", "M3 6a2 2 0 012-2h4l2 2h8a2 2 0 012 2v10a2 2 0 01-2 2H5a2 2 0 01-2-2z")
    val File = icon("file", "M6 3h8l5 5v13H6z", "M14 3v5h5")
    val Github = icon("github", "M9 19c-4 1.5-4-2-6-2.5", "M15 21v-3.5c0-1 .1-1.4-.5-2 2.800-.3 5.500-1.400 5.500-6a4.600 4.600 0 00-1.300-3.200 4.200 4.200 0 00-.1-3.200s-1.100-.3-3.500 1.300a12 12 0 00-6.200 0C6.500 2.800 5.400 3.100 5.400 3.100a4.200 4.200 0 00-.1 3.200A4.600 4.600 0 004 9.500c0 4.600 2.700 5.700 5.500 6-.6.600-.6 1.200-.5 2V21")
    val Key = icon("key", "M15 7a4 4 0 11-3.900 4.900L4 19v2h3v-2h2v-2h2l1.100-1.100A4 4 0 0115 7z")
    val Plug = icon("plug", "M9 2v6", "M15 2v6", "M6 8h12v4a6 6 0 01-12 0z", "M12 18v4")
    val Sparkle = icon("sparkle", "M12 3l1.8 5.2L19 10l-5.200 1.800L12 17l-1.800-5.200L5 10l5.200-1.800z", "M19 16l.8 2.200L22 19l-2.200.8L19 22l-.8-2.200L16 19l2.200-.8z")
    val Brain = icon("brain", "M9 4a3 3 0 00-3 3 3 3 0 00-2 5 3 3 0 002 5 3 3 0 006 0V4a3 3 0 00-3 0z", "M15 4a3 3 0 013 3 3 3 0 012 5 3 3 0 01-2 5 3 3 0 01-6 0")
    val Chevron = icon("chevron", "M6 9l6 6 6-6")
    val Refresh = icon("refresh", "M20 11a8 8 0 10-2.300 5.700", "M20 4v7h-7")
    val Shield = icon("shield", "M12 3l8 3v6c0 5-3.500 8-8 9-4.500-1-8-4-8-9V6z", "M9 12l2 2 4-4")
    val Download = icon("download", "M12 4v11", "M7 11l5 5 5-5", "M5 20h14")
    val Chat = icon("chat", "M4 5h16v11H9l-5 4z")
    val Close = icon("close", "M6 6l12 12", "M18 6L6 18")
    val Edit = icon("edit", "M4 20h4L19 9l-4-4L4 16z", "M13 7l4 4")
    val Up = icon("up", "M12 19V6", "M6 11l6-6 6 6")
    val Down = icon("down", "M12 5v13", "M6 13l6 6 6-6")
    val Bolt = icon("bolt", "M13 3L5 13h6l-1 8 8-10h-6z")
    val Link = icon("link", "M10 14a4 4 0 005.700 0l3-3a4 4 0 00-5.700-5.700l-1 1", "M14 10a4 4 0 00-5.700 0l-3 3a4 4 0 005.700 5.700l1-1")
    val Book = icon("book", "M5 4h11a3 3 0 013 3v13H8a3 3 0 01-3-3z", "M5 17a3 3 0 013-3h11")
    val Image = icon("image", "M4 5h16v14H4z", "M4 16l5-5 4 4 3-3 4 4", "M9 9.5a.5.5 0 100-1 .5.5 0 000 1z")
    val Share = icon("share", "M12 3v12", "M8 7l4-4 4 4", "M5 12v7h14v-7")
    val Mic = icon("mic", "M12 3a3 3 0 00-3 3v6a3 3 0 006 0V6a3 3 0 00-3-3z", "M5 11a7 7 0 0014 0", "M12 18v3")
    val Camera = icon("camera", "M4 8h3l2-3h6l2 3h3v11H4z", "M12 16a3 3 0 100-6 3 3 0 000 6z")
    val Grip = icon("grip", "M20 14l-6 6", "M20 8L8 20")
    val Wrench = icon("wrench", "M14.700 6.300a4 4 0 005 5L20 14l-6 6-9-9 3-3 3-3z")
    val Pin = icon("pin", "M12 17v5", "M9 10.76a2 2 0 01-1.11 1.79l-1.78.9A2 2 0 005 15.24V16a1 1 0 001 1h12a1 1 0 001-1v-.76a2 2 0 00-1.11-1.79l-1.78-.9A2 2 0 0115 10.76V6h1a2 2 0 000-4H8a2 2 0 000 4h1z")
    val Search = icon("search", "M11 19a8 8 0 100-16 8 8 0 000 16z", "M21 21l-4.35-4.35")
}

/** Разворачивает «слипшиеся» флаги дуг (a3 3 0 100-6 → a3 3 0 1 0 0 -6), чтобы любой парсер читал путь одинаково. */
fun normalizeArcs(d: String): String {
    val out = StringBuilder(); var i = 0
    fun skipSep() { while (i < d.length && (d[i] == ' ' || d[i] == ',' || d[i] == '\n')) i++ }
    fun num(): String {
        skipSep(); val st = i
        if (i < d.length && (d[i] == '-' || d[i] == '+')) i++
        var dot = false
        while (i < d.length && (d[i].isDigit() || (d[i] == '.' && !dot))) { if (d[i] == '.') dot = true; i++ }
        return d.substring(st, i)
    }
    fun flag(): String { skipSep(); return d[i++].toString() }
    while (i < d.length) {
        val ch = d[i]
        if (ch == 'a' || ch == 'A') {
            out.append(ch).append(' '); i++
            while (true) {
                skipSep()
                if (i >= d.length || !(d[i].isDigit() || d[i] == '-' || d[i] == '.' || d[i] == '+')) break
                out.append(num()).append(' ').append(num()).append(' ').append(num()).append(' ')
                    .append(flag()).append(' ').append(flag()).append(' ')
                    .append(num()).append(' ').append(num()).append(' ')
            }
        } else { out.append(ch); i++ }
    }
    return out.toString()
}

@Composable
fun Icon(v: ImageVector, size: Dp = 22.dp, tint: Color = C.text, modifier: Modifier = Modifier) {
    Image(v, null, modifier.size(size), colorFilter = ColorFilter.tint(tint))
}
