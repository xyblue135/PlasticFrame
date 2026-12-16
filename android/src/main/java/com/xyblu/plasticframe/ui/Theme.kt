package com.xyblu.plasticframe.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

@Immutable
data class Palette(
    val dark: Boolean,
    val bg: Color,
    val surface: Color,
    val surfaceAlt: Color,
    val text: Color,
    val sub: Color,
    val line: Color,
    val accent: Color,
    val accentOn: Color,
    val danger: Color,
    val warn: Color,
    val ok: Color,
)

val Accents = listOf(
    Color(0xFFC08B45), // 暖金
    Color(0xFF3F8278), // 松绿
    Color(0xFF6D63A8), // 藤紫
    Color(0xFFB0677A), // 藕粉
    Color(0xFF4E7CA6), // 雾蓝
)

fun paletteFor(dark: Boolean, accentIdx: Int): Palette {
    val accent = Accents[accentIdx.coerceIn(0, Accents.lastIndex)]
    return if (dark) {
        Palette(
            dark = true,
            bg = Color(0xFF14151A),
            surface = Color(0xFF1D1F26),
            surfaceAlt = Color(0xFF262932),
            text = Color(0xFFECEAE6),
            sub = Color(0xFF8E93A0),
            line = Color(0xFF2E322C),
            accent = accent,
            accentOn = Color(0xFF14151A),
            danger = Color(0xFFD2706A),
            warn = Color(0xFFD8A657),
            ok = Color(0xFF7FAE8B),
        )
    } else {
        Palette(
            dark = false,
            bg = Color(0xFFF6F3EE),
            surface = Color(0xFFFFFFFF),
            surfaceAlt = Color(0xFFEDE9E1),
            text = Color(0xFF23262B),
            sub = Color(0xFF7B8089),
            line = Color(0xFFE2DDD3),
            accent = accent,
            accentOn = Color(0xFFFFFFFF),
            danger = Color(0xFFB4554D),
            warn = Color(0xFFB7822F),
            ok = Color(0xFF4F8460),
        )
    }
}

val LocalPalette = staticCompositionLocalOf { paletteFor(false, 0) }

val P: Palette
    @Composable
    @ReadOnlyComposable
    get() = LocalPalette.current

@Composable
fun PlasticFrameTheme(mode: String, accentIdx: Int, content: @Composable () -> Unit) {
    val dark = when (mode) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    val palette = paletteFor(dark, accentIdx)
    val scheme = if (dark) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = palette.accentOn,
            background = palette.bg,
            onBackground = palette.text,
            surface = palette.surface,
            onSurface = palette.text,
            surfaceVariant = palette.surfaceAlt,
            onSurfaceVariant = palette.sub,
            error = palette.danger,
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = palette.accentOn,
            background = palette.bg,
            onBackground = palette.text,
            surface = palette.surface,
            onSurface = palette.text,
            surfaceVariant = palette.surfaceAlt,
            onSurfaceVariant = palette.sub,
            error = palette.danger,
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            runCatching {
                val activity = view.context.findActivity() ?: return@runCatching
                val ctl = WindowCompat.getInsetsController(activity.window, view)
                ctl.isAppearanceLightStatusBars = !dark
                ctl.isAppearanceLightNavigationBars = !dark
            }
        }
    }

    CompositionLocalProvider(LocalPalette provides palette) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

private fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}
