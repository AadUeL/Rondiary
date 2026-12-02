package com.example.rondiary.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

@Composable
fun RondiaryTheme(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    remember { ThemeState.init(ctx); true }
    val p = if (ThemeState.dark) DarkPalette else LightPalette

    val scheme = if (p.isDark) darkColorScheme(
        primary = p.accent, onPrimary = p.onAccent, background = p.bg, onBackground = p.text,
        surface = p.card, onSurface = p.text, surfaceVariant = p.card, onSurfaceVariant = p.hint, outline = p.line
    ) else lightColorScheme(
        primary = p.accent, onPrimary = p.onAccent, background = p.bg, onBackground = p.text,
        surface = p.card, onSurface = p.text, surfaceVariant = p.card, onSurfaceVariant = p.hint, outline = p.line
    )

    // цвет значков статус-бара: светлые на тёмной теме, тёмные на светлой
    val view = LocalView.current
    SideEffect {
        val w = (view.context as Activity).window
        val ctl = WindowCompat.getInsetsController(w, view)
        ctl.isAppearanceLightStatusBars = !p.isDark
        ctl.isAppearanceLightNavigationBars = !p.isDark
    }

    CompositionLocalProvider(LocalRd provides p) {
        MaterialTheme(colorScheme = scheme, typography = Typography, content = content)
    }
}