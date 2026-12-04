package com.amyrmo.ddl.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

// D_DL is dark-only, like Damavand. The scheme is built from the token set
// in Color.kt: near-black background, cool-grey surfaces, Damavand Red as
// the single accent.
private val DdlColorScheme = darkColorScheme(
    primary = DdlColors.AccentRed,
    onPrimary = DdlColors.OnAccent,
    primaryContainer = DdlColors.AccentRedDark,
    onPrimaryContainer = DdlColors.OnAccent,
    secondary = DdlColors.TextSecondary,
    onSecondary = DdlColors.Background,
    background = DdlColors.Background,
    onBackground = DdlColors.TextPrimary,
    surface = DdlColors.Surface,
    onSurface = DdlColors.TextPrimary,
    surfaceVariant = DdlColors.SurfaceRaised,
    onSurfaceVariant = DdlColors.TextSecondary,
    surfaceContainerLow = DdlColors.SurfaceInset,
    surfaceContainer = DdlColors.Surface,
    surfaceContainerHigh = DdlColors.SurfaceRaised,
    outline = DdlColors.Outline,
    outlineVariant = DdlColors.OutlineStrong,
    error = DdlColors.Error,
    onError = DdlColors.OnAccent
)

// Shape lock for the whole app. One radius scale, never violated:
// cards 24dp, text fields 16dp, buttons 16dp, chips are pills.
// The values live at the call sites so a wrong radius is visible in review.

@Composable
fun DdlTheme(content: @Composable () -> Unit) {
    // Dark-only by design: the scheme above is always applied.
    MaterialTheme(
        colorScheme = DdlColorScheme,
        typography = DdlTypography,
        content = content
    )
}
