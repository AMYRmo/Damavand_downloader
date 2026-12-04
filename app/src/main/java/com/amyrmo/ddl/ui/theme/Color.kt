package com.amyrmo.ddl.ui.theme

import androidx.compose.ui.graphics.Color

// D_DL color tokens. One accent, locked: Damavand Red. One cool-grey family.
// No other hue appears anywhere in the app — neutrals carry the UI, red is
// spent only on the primary action, active state and progress.
object DdlColors {
    /** Damavand Red — the ONLY accent colour in the app. */
    val AccentRed = Color(0xFFE5322D)
    val AccentRedDark = Color(0xFFB91F1A)
    val OnAccent = Color(0xFFFFFFFF)

    val Background = Color(0xFF0B0B0D)
    val Surface = Color(0xFF17181C)
    val SurfaceRaised = Color(0xFF1F2025)
    val SurfaceInset = Color(0xFF101114)

    val TextPrimary = Color(0xFFF5F5F0)
    val TextSecondary = Color(0xFF9C9CA3)
    val TextDisabled = Color(0xFF5C5C63)

    val Outline = Color(0xFF2A2B31)
    val OutlineStrong = Color(0xFF3A3B42)

    /** Hairline top highlight that sells the glass on the main card. */
    val GlassHighlight = Color(0xFFFFFFFF)
    /** Frosted fill of the main download card (white at low alpha). */
    val GlassFill = Color(0xFFFFFFFF)

    val Error = Color(0xFFE5322D)
}
