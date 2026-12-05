package com.amyrmo.ddl.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

// The scheme is built from the token set in Color.kt: dark (default) or
// light neutrals, Damavand Red as the single accent in both.
private fun schemeFor(p: DdlPalette): ColorScheme {
    val base = if (p.isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = DdlColors.AccentRed,
        onPrimary = DdlColors.OnAccent,
        primaryContainer = DdlColors.AccentRedDark,
        onPrimaryContainer = DdlColors.OnAccent,
        secondary = p.textSecondary,
        onSecondary = p.background,
        tertiary = p.textSecondary,
        background = p.background,
        onBackground = p.textPrimary,
        surface = p.surface,
        onSurface = p.textPrimary,
        surfaceVariant = p.surfaceRaised,
        onSurfaceVariant = p.textSecondary,
        surfaceContainerLowest = p.surfaceInset,
        surfaceContainerLow = p.surfaceInset,
        surfaceContainer = p.surface,
        surfaceContainerHigh = p.surfaceRaised,
        surfaceContainerHighest = p.surfaceRaised,
        inverseSurface = p.textPrimary,
        inverseOnSurface = p.background,
        outline = p.outline,
        outlineVariant = p.outlineStrong,
        error = DdlColors.Error,
        onError = DdlColors.OnAccent
    )
}

// Shape lock for the whole app. One radius scale, never violated:
// cards 24dp, text fields 16dp, buttons 16dp, chips are pills.
// The values live at the call sites so a wrong radius is visible in review.

/** Resolves the theme setting ("dark" / "light" / "system") to a palette. */
fun paletteFor(setting: String, systemDark: Boolean): DdlPalette = when (setting) {
    "light" -> LightPalette
    "system" -> if (systemDark) DarkPalette else LightPalette
    else -> DarkPalette
}

@Composable
fun DdlTheme(content: @Composable () -> Unit) {
    // DdlColors.palette is set by MainActivity from Settings → Theme (dark by default).
    MaterialTheme(
        colorScheme = schemeFor(DdlColors.palette),
        typography = DdlTypography,
        content = content
    )
}
