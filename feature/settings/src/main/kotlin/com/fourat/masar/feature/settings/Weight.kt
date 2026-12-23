package com.fourat.masar.feature.settings

import com.fourat.masar.core.model.UnitSystem
import java.util.Locale

private const val POUNDS_PER_KG = 2.20462262
private val PLAUSIBLE_KG = 30.0..250.0

/** Weight in the user's unit, with a decimal only when there is one. */
internal fun weightText(kg: Double, units: UnitSystem): String =
    String.format(Locale.ROOT, "%.1f", if (units == UnitSystem.METRIC) kg else kg * POUNDS_PER_KG).removeSuffix(".0")

/**
 * Kilograms for what was typed, or null when it cannot be someone's weight. Arabic keyboards
 * type ٧٠٫٥ and French ones 70,5: both are numbers.
 */
internal fun parseWeight(text: String, units: UnitSystem): Double? {
    val plain = text.trim().map { ch -> if (ch.isDigit()) Character.digit(ch, 10).digitToChar() else if (ch == ',' || ch == '٫') '.' else ch }.joinToString("")
    val value = plain.toDoubleOrNull() ?: return null
    return (if (units == UnitSystem.METRIC) value else value / POUNDS_PER_KG).takeIf { it in PLAUSIBLE_KG }
}
