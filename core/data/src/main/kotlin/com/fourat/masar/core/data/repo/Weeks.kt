package com.fourat.masar.core.data.repo

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale

/** Calendar maths for weekly goals and challenges; the week starts on the locale's first day. */
object Weeks {
    fun firstDay(locale: Locale = Locale.getDefault()): DayOfWeek = WeekFields.of(locale).firstDayOfWeek

    fun startOfWeek(date: LocalDate, locale: Locale = Locale.getDefault()): LocalDate =
        date.with(TemporalAdjusters.previousOrSame(firstDay(locale)))

    fun weekRangeMs(nowMs: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault(), weeksAgo: Long = 0): LongRange {
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val start = startOfWeek(today, locale).minusWeeks(weeksAgo)
        val from = start.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = start.plusWeeks(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return from until to
    }

    fun dayIndexInWeek(timeMs: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): Int {
        val d = Instant.ofEpochMilli(timeMs).atZone(zone).toLocalDate()
        val first = firstDay(locale)
        return ((d.dayOfWeek.value - first.value) + 7) % 7
    }
}
