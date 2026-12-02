package com.example.rondiary.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.example.rondiary.R

// Набор цветов одной темы
class RdPalette(
    val isDark: Boolean,
    val bg: Color, val card: Color, val accent: Color,
    val text: Color, val hint: Color, val line: Color,
    val link: Color, val chip: Color, val chipText: Color, val time: Color,
    val onAccent: Color, val pattern: Color,
    val logo: Int, val mascot: Int
)

val DarkPalette = RdPalette(
    isDark = true,
    bg = Color(0xFF111413), card = Color(0xFF1F222D), accent = Color(0xFF439671),
    text = Color(0xFFFFFFFF), hint = Color(0xFF736899), line = Color(0xFF2B2A4C),
    link = Color(0xFF978EB9), chip = Color(0xFF3E3470), chipText = Color(0xFFDFDBEC),
    time = Color(0xFFBCBBBF), onAccent = Color(0xFFFFFFFF), pattern = Color(0xFF439671),
    logo = R.drawable.logo_dark, mascot = R.drawable.mascot_dark
)

val LightPalette = RdPalette(
    isDark = false,
    bg = Color(0xFFCBD2E4), card = Color(0xFFE9EDF7), accent = Color(0xFFD05100),
    text = Color(0xFF051C55), hint = Color(0xFF7F8BB0), line = Color(0xFFD05100),
    link = Color(0xFF051C55), chip = Color(0x30D05100), chipText = Color(0xFFD05100),
    time = Color(0xFF7F8BB0), onAccent = Color(0xFFFFFFFF), pattern = Color(0xFFD05100),
    logo = R.drawable.logo_light, mascot = R.drawable.mascot_light
)

// Текущая палитра; в любом экране: val c = LocalRd.current
val LocalRd = compositionLocalOf { DarkPalette }

// Переключатель темы (запоминается на телефоне)
object ThemeState {
    var dark by mutableStateOf(true)
    private var inited = false
    fun init(c: android.content.Context) {
        if (inited) return
        inited = true
        dark = c.getSharedPreferences("rondiary_theme", android.content.Context.MODE_PRIVATE)
            .getBoolean("dark", true)
    }
    fun set(c: android.content.Context, value: Boolean) {
        dark = value
        c.getSharedPreferences("rondiary_theme", android.content.Context.MODE_PRIVATE)
            .edit().putBoolean("dark", value).apply()
    }
}