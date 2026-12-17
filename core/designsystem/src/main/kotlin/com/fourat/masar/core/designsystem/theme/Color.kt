package com.fourat.masar.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Masar's palette. A near-black "night track" in dark mode and warm paper in light mode, with one
 * loud accent (Volt, a lime that reads at a glance in sunlight) reserved for the record button, the
 * live route and the goal ring. Each metric owns a colour so a glance tells you what a number is;
 * those four were run through a colour-vision-deficiency validator for both surfaces, and every
 * chart also carries a text label, so colour is never the only cue.
 */
@Immutable
data class MasarColors(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceRaised: Color,
    val surfaceSunken: Color,
    val outline: Color,
    val onBackground: Color,
    /** Secondary text: at least 4.5:1 on every surface. */
    val onSurfaceMuted: Color,
    /** Icons, dashed guides and other non-text marks: at least 3:1 on every surface. Never body text. */
    val onSurfaceFaint: Color,
    /** Volt: fills for the primary action, route line and goal ring. */
    val accent: Color,
    val onAccent: Color,
    /** Accent used as text or a thin line on [background] (passes 4.5:1). */
    val accentInk: Color,
    val distance: Color,
    val pace: Color,
    val elevation: Color,
    val heart: Color,
    val danger: Color,
    val warning: Color,
    val success: Color,
    val routeCasing: Color,
)

object Palette {
    val Volt = Color(0xFFD4FF3A)
    val VoltDeep = Color(0xFF3F6200)
    val Ink = Color(0xFF0E1113)
    val Paper = Color(0xFFF6F5F0)
}

val DarkMasarColors = MasarColors(
    isDark = true,
    background = Palette.Ink,
    surface = Color(0xFF171B1E),
    surfaceRaised = Color(0xFF1F2427),
    surfaceSunken = Color(0xFF0A0C0E),
    outline = Color(0xFF2C3338),
    onBackground = Color(0xFFEDEFF0),
    onSurfaceMuted = Color(0xFF9AA3A9),
    onSurfaceFaint = Color(0xFF7E878D),
    accent = Palette.Volt,
    onAccent = Color(0xFF11150A),
    accentInk = Palette.Volt,
    distance = Color(0xFF86AD0A),
    pace = Color(0xFF3FA6E6),
    elevation = Color(0xFFCF8430),
    heart = Color(0xFFF25C7E),
    danger = Color(0xFFFF5A5F),
    warning = Color(0xFFFFB547),
    success = Color(0xFF5BD68A),
    routeCasing = Color(0xFF11150A),
)

val LightMasarColors = MasarColors(
    isDark = false,
    background = Palette.Paper,
    surface = Color(0xFFFFFFFF),
    surfaceRaised = Color(0xFFFFFFFF),
    surfaceSunken = Color(0xFFECEAE2),
    outline = Color(0xFFDEDBD0),
    onBackground = Color(0xFF15181A),
    onSurfaceMuted = Color(0xFF5E666B),
    onSurfaceFaint = Color(0xFF767E82),
    accent = Palette.Volt,
    onAccent = Color(0xFF11150A),
    accentInk = Palette.VoltDeep,
    distance = Color(0xFF4E7A00),
    pace = Color(0xFF0A7FC0),
    elevation = Color(0xFFA86800),
    heart = Color(0xFFD02A78),
    danger = Color(0xFFD7263D),
    warning = Color(0xFFB86E00),
    success = Color(0xFF1E8E4E),
    routeCasing = Color(0xFF11150A),
)
