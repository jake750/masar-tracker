package com.fourat.masar.wear

import java.util.Locale
import kotlin.math.roundToLong

internal object WearFormat {
    private const val MILE = 1609.344

    fun distance(m: Double, imperial: Boolean): String = String.format(Locale.ROOT, "%.2f", if (imperial) m / MILE else m / 1000)

    fun duration(ms: Long): String {
        val s = ms / 1000
        val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
        return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, sec) else String.format(Locale.ROOT, "%d:%02d", m, sec)
    }

    /** Pace per km/mi for foot sports, speed for rides. Rounded like the phone, so both show the same. */
    fun pace(speed: Double, imperial: Boolean, showsPace: Boolean): String {
        if (!showsPace) return String.format(Locale.ROOT, "%.1f", speed * if (imperial) 2.236936 else 3.6)
        val perUnit = (if (imperial) MILE else 1000.0) / speed
        if (speed < 0.3 || perUnit >= 3_600) return "–:––"
        val secs = perUnit.roundToLong()
        return String.format(Locale.ROOT, "%d:%02d", secs / 60, secs % 60)
    }
}
