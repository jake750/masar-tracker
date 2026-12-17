package com.fourat.masar.core.designsystem.format

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.icu.util.ULocale
import java.util.Locale

/** What a screen reader should say for values that read badly as digits ("12:34" → "12 minutes, 34 seconds"). */
object Spoken {
    fun duration(ms: Long, locale: Locale = Locale.getDefault()): String {
        val total = (ms / 1000).coerceAtLeast(0)
        val h = total / 3600
        val m = total % 3600 / 60
        val s = total % 60
        val parts = buildList {
            if (h > 0) add(Measure(h, MeasureUnit.HOUR))
            if (h > 0 || m > 0) add(Measure(m, MeasureUnit.MINUTE))
            add(Measure(s, MeasureUnit.SECOND))
        }
        return MeasureFormat.getInstance(ULocale.forLocale(locale), MeasureFormat.FormatWidth.WIDE).formatMeasures(*parts.toTypedArray())
    }
}
