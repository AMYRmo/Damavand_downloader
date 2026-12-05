package com.amyrmo.ddl.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/**
 * One full set of D_DL colour tokens. Dark is the default look; light keeps
 * the same single accent (Damavand Red), the same shapes and the same glass
 * main card, with the neutrals inverted.
 */
data class DdlPalette(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceRaised: Color,
    val surfaceInset: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textDisabled: Color,
    val outline: Color,
    val outlineStrong: Color,
    /** Frosted fill of the main download card and its alpha. */
    val glassFill: Color,
    val glassFillAlpha: Float,
    /** Hairline edge/border of the glass card and its alphas. */
    val glassHighlight: Color,
    val glassBorderAlpha: Float,
    val glassEdgeAlpha: Float
)

val DarkPalette = DdlPalette(
    isDark = true,
    background = Color(0xFF0B0B0D),
    surface = Color(0xFF17181C),
    surfaceRaised = Color(0xFF1F2025),
    surfaceInset = Color(0xFF101114),
    textPrimary = Color(0xFFF5F5F0),
    textSecondary = Color(0xFF9C9CA3),
    textDisabled = Color(0xFF5C5C63),
    outline = Color(0xFF2A2B31),
    outlineStrong = Color(0xFF3A3B42),
    glassFill = Color(0xFFFFFFFF),
    glassFillAlpha = 0.07f,
    glassHighlight = Color(0xFFFFFFFF),
    glassBorderAlpha = 0.10f,
    glassEdgeAlpha = 0.16f
)

val LightPalette = DdlPalette(
    isDark = false,
    background = Color(0xFFF4F4F6),
    surface = Color(0xFFFFFFFF),
    surfaceRaised = Color(0xFFECECEF),
    surfaceInset = Color(0xFFF7F7F9),
    textPrimary = Color(0xFF131316),
    textSecondary = Color(0xFF5E5E66),
    textDisabled = Color(0xFFA2A2AA),
    outline = Color(0xFFDDDDE2),
    outlineStrong = Color(0xFFC6C6CD),
    glassFill = Color(0xFFFFFFFF),
    glassFillAlpha = 0.72f,
    glassHighlight = Color(0xFF000000),
    glassBorderAlpha = 0.08f,
    glassEdgeAlpha = 0.0f
)

// D_DL color tokens. One accent, locked: Damavand Red. One cool-grey family.
// No other hue appears anywhere in the app — neutrals carry the UI, red is
// spent only on the primary action, active state and progress.
//
// The neutrals are read from [palette], a snapshot state: switching the
// theme recomposes every screen that read a token, without touching the
// call sites (Modifier.ddlCard() etc. keep working outside @Composable).
object DdlColors {
    var palette: DdlPalette by mutableStateOf(DarkPalette)

    /** Damavand Red — the ONLY accent colour in the app (both themes). */
    val AccentRed = Color(0xFFE5322D)
    val AccentRedDark = Color(0xFFB91F1A)
    val OnAccent = Color(0xFFFFFFFF)

    val Background: Color get() = palette.background
    val Surface: Color get() = palette.surface
    val SurfaceRaised: Color get() = palette.surfaceRaised
    val SurfaceInset: Color get() = palette.surfaceInset

    val TextPrimary: Color get() = palette.textPrimary
    val TextSecondary: Color get() = palette.textSecondary
    val TextDisabled: Color get() = palette.textDisabled

    val Outline: Color get() = palette.outline
    val OutlineStrong: Color get() = palette.outlineStrong

    /** Hairline highlight that sells the glass on the main card. */
    val GlassHighlight: Color get() = palette.glassHighlight
    /** Frosted fill of the main download card. */
    val GlassFill: Color get() = palette.glassFill

    val Error = Color(0xFFE5322D)
}
