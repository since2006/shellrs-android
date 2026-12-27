package com.shellrs.android.design

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.shellrs.android.R

/** JetBrains Mono (OFL), for what machines say: addresses, paths, commands, readings. */
val Mono = FontFamily(
    Font(R.font.jetbrains_mono_regular),
    Font(R.font.jetbrains_mono_medium, FontWeight.Medium),
    Font(R.font.jetbrains_mono_bold, FontWeight.Bold),
)

private val LocalPalette = staticCompositionLocalOf { LightPalette }

/** The colours of the appearance around: `Theme.colors.accent`. */
object Theme {
    val colors: Palette
        @Composable @ReadOnlyComposable
        get() = LocalPalette.current
}

/**
 * ShellRS's colours, the system's appearance deciding which; [dark] for what is always dark, a
 * terminal and what is around it. Never the wallpaper's. Material's controls, in the pages that
 * still have them, take the same colours.
 */
@Composable
fun ShellRSTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val palette = if (dark) DarkPalette else LightPalette
    // Words that name no colour take the palette's too: a dark part of a light page would keep the page's.
    CompositionLocalProvider(LocalPalette provides palette, LocalContentColor provides palette.text) {
        MaterialTheme(colorScheme = if (dark) DarkMaterial else LightMaterial, content = content)
    }
}

/** [ShellRSTheme] for what stands on the chrome instead of on a page, as a terminal's tools do. */
@Composable
fun ChromeTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    ShellRSTheme(dark) {
        MaterialTheme(colorScheme = if (dark) DarkChrome else LightChrome, content = content)
    }
}

private val LightMaterial = material(LightPalette)
private val DarkMaterial = material(DarkPalette)
private val LightChrome = chrome(LightPalette, LightMaterial)
private val DarkChrome = chrome(DarkPalette, DarkMaterial)

private fun chrome(palette: Palette, scheme: ColorScheme): ColorScheme = with(palette) {
    scheme.copy(
        background = chrome,
        surface = chrome,
        surfaceTint = chrome,
        surfaceContainerLowest = chrome,
        surfaceContainerLow = bg,
        surfaceContainer = bg,
        surfaceContainerHigh = bg,
    )
}

/** [palette] by Material's names. */
private fun material(palette: Palette): ColorScheme = with(palette) {
    (if (isDark) darkColorScheme() else lightColorScheme()).copy(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = selected,
        onPrimaryContainer = text,
        inversePrimary = accent,
        secondary = accent,
        onSecondary = onAccent,
        secondaryContainer = selected,
        onSecondaryContainer = text,
        tertiary = accent,
        onTertiary = onAccent,
        tertiaryContainer = selected,
        onTertiaryContainer = text,
        background = bg,
        onBackground = text,
        surface = bg,
        onSurface = text,
        surfaceVariant = surface,
        onSurfaceVariant = textSoft,
        surfaceTint = bg,
        inverseSurface = text,
        inverseOnSurface = bg,
        error = danger,
        onError = bg,
        errorContainer = dangerFill,
        onErrorContainer = onDanger,
        outline = control,
        outlineVariant = line,
        scrim = scrim.copy(alpha = 1f),
        surfaceBright = chrome,
        surfaceDim = bg,
        surfaceContainerLowest = bg,
        surfaceContainerLow = chrome,
        surfaceContainer = chrome,
        surfaceContainerHigh = chrome,
        surfaceContainerHighest = surface,
    )
}
