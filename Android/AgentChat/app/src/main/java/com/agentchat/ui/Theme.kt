package com.agentchat.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/**
 * Палитра приложения. Цвета — изменяемое состояние, поэтому переключение темы
 * мгновенно перекрашивает весь интерфейс без пересоздания экранов.
 */
object C {
    private data class P(
        val bg: Color, val surface: Color, val surface2: Color, val surface3: Color,
        val border: Color, val text: Color, val textDim: Color, val textFaint: Color,
        val white: Color, val black: Color,
    )

    private val dark = P(
        Color(0xFF0A0A0A), Color(0xFF141414), Color(0xFF1C1C1C), Color(0xFF262626), Color(0xFF2E2E2E),
        Color(0xFFF2F2F2), Color(0xFF9A9A9A), Color(0xFF666666), Color(0xFFFFFFFF), Color(0xFF000000),
    )
    private val light = P(
        Color(0xFFF5F5F5), Color(0xFFFFFFFF), Color(0xFFF0F0F0), Color(0xFFE4E4E4), Color(0xFFD6D6D6),
        Color(0xFF171717), Color(0xFF5C5C5C), Color(0xFF9A9A9A), Color(0xFF171717), Color(0xFFFFFFFF),
    )

    var isLight by mutableStateOf(false)
        private set
    var bg by mutableStateOf(dark.bg)
        private set
    var surface by mutableStateOf(dark.surface)
        private set
    var surface2 by mutableStateOf(dark.surface2)
        private set
    var surface3 by mutableStateOf(dark.surface3)
        private set
    var border by mutableStateOf(dark.border)
        private set
    var text by mutableStateOf(dark.text)
        private set
    var textDim by mutableStateOf(dark.textDim)
        private set
    var textFaint by mutableStateOf(dark.textFaint)
        private set
    var white by mutableStateOf(dark.white)
        private set
    var black by mutableStateOf(dark.black)
        private set

    fun applyTheme(l: Boolean) {
        isLight = l
        val p = if (l) light else dark
        bg = p.bg; surface = p.surface; surface2 = p.surface2; surface3 = p.surface3
        border = p.border; text = p.text; textDim = p.textDim; textFaint = p.textFaint
        white = p.white; black = p.black
    }
}

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val scheme = if (C.isLight) lightColorScheme(
        primary = C.white, onPrimary = C.black,
        background = C.bg, onBackground = C.text,
        surface = C.surface, onSurface = C.text,
        surfaceVariant = C.surface2, onSurfaceVariant = C.textDim,
        outline = C.border,
    ) else darkColorScheme(
        primary = C.white, onPrimary = C.black,
        background = C.bg, onBackground = C.text,
        surface = C.surface, onSurface = C.text,
        surfaceVariant = C.surface2, onSurfaceVariant = C.textDim,
        outline = C.border,
    )
    MaterialTheme(colorScheme = scheme, content = content)
}
