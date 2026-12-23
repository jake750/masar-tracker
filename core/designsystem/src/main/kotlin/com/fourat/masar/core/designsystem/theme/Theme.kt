package com.fourat.masar.core.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.fourat.masar.core.model.ThemeMode
import com.fourat.masar.core.model.UnitSystem

val LocalMasarColors = staticCompositionLocalOf { DarkMasarColors }
val LocalMasarType = staticCompositionLocalOf { DefaultMasarType }
val LocalUnitSystem = staticCompositionLocalOf { UnitSystem.METRIC }

object MasarTheme {
    val colors: MasarColors @Composable @ReadOnlyComposable get() = LocalMasarColors.current
    val type: MasarType @Composable @ReadOnlyComposable get() = LocalMasarType.current
    val units: UnitSystem @Composable @ReadOnlyComposable get() = LocalUnitSystem.current
}

val MasarShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

@Composable
fun MasarTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    units: UnitSystem = UnitSystem.METRIC,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val c = if (dark) DarkMasarColors else LightMasarColors
    val scheme = if (dark) {
        darkColorScheme(
            primary = c.accent, onPrimary = c.onAccent, primaryContainer = c.surfaceRaised, onPrimaryContainer = c.accentInk,
            secondary = c.pace, onSecondary = c.background, tertiary = c.elevation,
            background = c.background, onBackground = c.onBackground,
            surface = c.background, onSurface = c.onBackground, surfaceVariant = c.surfaceRaised, onSurfaceVariant = c.onSurfaceMuted,
            surfaceContainerLowest = c.surfaceSunken, surfaceContainerLow = c.surface, surfaceContainer = c.surface,
            surfaceContainerHigh = c.surfaceRaised, surfaceContainerHighest = c.surfaceRaised,
            outline = c.outline, outlineVariant = c.outline, error = c.danger, inverseSurface = c.onBackground, inverseOnSurface = c.background,
        )
    } else {
        lightColorScheme(
            primary = c.onBackground, onPrimary = c.background, primaryContainer = c.accent, onPrimaryContainer = c.onAccent,
            secondary = c.pace, onSecondary = c.surface, tertiary = c.elevation,
            background = c.background, onBackground = c.onBackground,
            surface = c.background, onSurface = c.onBackground, surfaceVariant = c.surfaceSunken, onSurfaceVariant = c.onSurfaceMuted,
            surfaceContainerLowest = c.surface, surfaceContainerLow = c.surface, surfaceContainer = c.surface,
            surfaceContainerHigh = c.surfaceSunken, surfaceContainerHighest = c.surfaceSunken,
            outline = c.outline, outlineVariant = c.outline, error = c.danger, inverseSurface = c.onBackground, inverseOnSurface = c.background,
        )
    }
    val arabic = LocalLayoutDirection.current == LayoutDirection.Rtl
    CompositionLocalProvider(
        LocalMasarColors provides c,
        LocalMasarType provides if (arabic) ArabicMasarType else DefaultMasarType,
        LocalUnitSystem provides units,
        LocalReducedMotion provides rememberReducedMotion(),
    ) {
        MaterialTheme(colorScheme = scheme, typography = if (arabic) ArabicTypography else MasarTypography, shapes = MasarShapes, content = content)
    }
}
