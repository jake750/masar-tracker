package com.fourat.masar.core.designsystem.format

import com.fourat.masar.core.model.Sport
import com.fourat.masar.core.model.UnitSystem
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Number formatting for every screen, the widget and the watch. Digits stay Western (0-9) in Arabic
 * too: that is what Maghreb and most Gulf sports apps use, and it keeps tabular numerals aligned.
 */
object Formatters {
    const val METERS_PER_MILE = 1609.344
    const val FEET_PER_METER = 3.28084

    fun splitLength(units: UnitSystem) = if (units == UnitSystem.METRIC) 1000.0 else METERS_PER_MILE

    fun distance(meters: Double, units: UnitSystem): String {
        val v = if (units == UnitSystem.METRIC) meters / 1000.0 else meters / METERS_PER_MILE
        return when {
            v < 100 -> String.format(Locale.ROOT, "%.2f", v)
            else -> String.format(Locale.ROOT, "%.1f", v)
        }
    }

    /** Pace as m:ss per km or mile; a dash when standing still (pace would be meaningless). */
    fun pace(speed: Double, units: UnitSystem): String {
        if (speed < 0.3) return "–:––"
        val perUnit = splitLength(units) / speed
        if (perUnit >= 60 * 60) return "–:––"
        val total = perUnit.roundToLong()
        return String.format(Locale.ROOT, "%d:%02d", total / 60, total % 60)
    }

    fun speed(speed: Double, units: UnitSystem): String {
        val v = if (units == UnitSystem.METRIC) speed * 3.6 else speed * 3600 / METERS_PER_MILE
        return String.format(Locale.ROOT, "%.1f", v)
    }

    fun primarySpeed(sport: Sport, speed: Double, units: UnitSystem) =
        if (sport.showsPace) pace(speed, units) else speed(speed, units)

    fun duration(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, sec) else String.format(Locale.ROOT, "%d:%02d", m, sec)
    }

    /** Compact duration for summaries: "1h 05m" / "42m". */
    fun durationShort(ms: Long, hourLabel: String = "h", minuteLabel: String = "m"): String {
        val totalMin = (ms / 60_000).toInt()
        val h = totalMin / 60
        val m = totalMin % 60
        return if (h > 0) String.format(Locale.ROOT, "%d%s %02d%s", h, hourLabel, m, minuteLabel) else "$m$minuteLabel"
    }

    fun elevation(meters: Double, units: UnitSystem): String =
        (if (units == UnitSystem.METRIC) meters else meters * FEET_PER_METER).roundToInt().toString()

    /**
     * "+12" whose plus stays in front inside Arabic text. A bare "+" takes the direction of the
     * paragraph and jumps behind the number; the invisible left-to-right mark holds it in place.
     */
    fun signed(number: String): String = "\u200E+$number"

    /** A change in per cent with its sign, safe inside Arabic text like [signed]. */
    fun change(fraction: Double): String = String.format(Locale.ROOT, "\u200E%+d%%", (fraction * 100).roundToInt())

    /** A whole number that may be below zero (an altitude under sea level); its minus is held in place like [signed]. */
    fun whole(value: Double): String = value.roundToInt().let { if (it < 0) "\u200E$it" else "$it" }

    fun distanceValue(meters: Double, units: UnitSystem) =
        if (units == UnitSystem.METRIC) meters / 1000.0 else meters / METERS_PER_MILE
}
