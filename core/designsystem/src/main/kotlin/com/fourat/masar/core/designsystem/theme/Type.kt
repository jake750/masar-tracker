package com.fourat.masar.core.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.fourat.masar.core.designsystem.R

/** UI text: IBM Plex Sans Arabic carries Latin and Arabic in one consistent voice. */
val PlexFamily = FontFamily(
    Font(R.font.ibmplexsansarabic_regular, FontWeight.Normal),
    Font(R.font.ibmplexsansarabic_medium, FontWeight.Medium),
    Font(R.font.ibmplexsansarabic_semibold, FontWeight.SemiBold),
)

/** Numbers: Barlow Condensed, tall and narrow so a big pace fits beside a big distance. */
val NumeralFamily = FontFamily(
    Font(R.font.barlowcondensed_medium, FontWeight.Medium),
    Font(R.font.barlowcondensed_semibold, FontWeight.SemiBold),
)

private const val TABULAR = "tnum, lnum"

@Immutable
data class MasarType(
    val hero: TextStyle,
    val metricXL: TextStyle,
    val metricL: TextStyle,
    val metricM: TextStyle,
    val metricS: TextStyle,
    val overline: TextStyle,
)

val DefaultMasarType = MasarType(
    hero = TextStyle(fontFamily = NumeralFamily, fontWeight = FontWeight.SemiBold, fontSize = 112.sp, lineHeight = 104.sp, letterSpacing = (-0.02).em, fontFeatureSettings = TABULAR),
    metricXL = TextStyle(fontFamily = NumeralFamily, fontWeight = FontWeight.SemiBold, fontSize = 64.sp, lineHeight = 62.sp, letterSpacing = (-0.01).em, fontFeatureSettings = TABULAR),
    metricL = TextStyle(fontFamily = NumeralFamily, fontWeight = FontWeight.SemiBold, fontSize = 40.sp, lineHeight = 40.sp, fontFeatureSettings = TABULAR),
    metricM = TextStyle(fontFamily = NumeralFamily, fontWeight = FontWeight.SemiBold, fontSize = 28.sp, lineHeight = 30.sp, fontFeatureSettings = TABULAR),
    metricS = TextStyle(fontFamily = NumeralFamily, fontWeight = FontWeight.Medium, fontSize = 20.sp, lineHeight = 22.sp, fontFeatureSettings = TABULAR),
    overline = TextStyle(fontFamily = PlexFamily, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.02.em),
)

/** Arabic letters join, so tracking either breaks the joins or makes them overlap: it stays at zero. */
val ArabicMasarType = DefaultMasarType.copy(overline = DefaultMasarType.overline.copy(letterSpacing = 0.em))

private fun plex(weight: FontWeight, size: Int, line: Int, tracking: Double = 0.0) =
    TextStyle(fontFamily = PlexFamily, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, letterSpacing = tracking.em)

private fun typography(tight: Double) = Typography(
    displayLarge = plex(FontWeight.SemiBold, 48, 56, -0.02 * tight),
    displayMedium = plex(FontWeight.SemiBold, 40, 48, -0.02 * tight),
    displaySmall = plex(FontWeight.SemiBold, 34, 42, -0.015 * tight),
    headlineLarge = plex(FontWeight.SemiBold, 30, 38, -0.01 * tight),
    headlineMedium = plex(FontWeight.SemiBold, 26, 34, -0.01 * tight),
    headlineSmall = plex(FontWeight.SemiBold, 22, 30),
    titleLarge = plex(FontWeight.SemiBold, 20, 28),
    titleMedium = plex(FontWeight.SemiBold, 16, 24),
    titleSmall = plex(FontWeight.Medium, 14, 20),
    bodyLarge = plex(FontWeight.Normal, 16, 24),
    bodyMedium = plex(FontWeight.Normal, 14, 21),
    bodySmall = plex(FontWeight.Normal, 12, 18),
    labelLarge = plex(FontWeight.SemiBold, 15, 20),
    labelMedium = plex(FontWeight.Medium, 13, 18),
    labelSmall = plex(FontWeight.Medium, 11, 16),
)

val MasarTypography = typography(tight = 1.0)
val ArabicTypography = typography(tight = 0.0)
