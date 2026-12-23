package com.fourat.masar.core.data.repo

import android.content.res.Resources
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow

/** Calendar maths for weekly goals and challenges; the week starts on the locale's first day. */
object Weeks {
    /**
     * Choosing the app's language leaves a locale without a region ("ar"), and the first day of the
     * week belongs to the region (Saturday in Egypt, Monday in Tunisia): take that from the phone.
     * Android 13 and later list the app's language first even here, so the first one with a region counts.
     */
    fun regionalLocale(): Locale {
        val app = Locale.getDefault()
        if (app.country.isNotEmpty()) return app
        val phone = Resources.getSystem().configuration.locales
        val region = (0 until phone.size()).firstNotNullOfOrNull { i -> phone[i].country.ifEmpty { null } }.orEmpty()
        return if (region.isEmpty()) app else Locale.Builder().setLocale(app).setRegion(region).build()
    }

    fun firstDay(locale: Locale = regionalLocale()): DayOfWeek = WeekFields.of(locale).firstDayOfWeek

    fun startOfWeek(date: LocalDate, locale: Locale = regionalLocale()): LocalDate =
        date.with(TemporalAdjusters.previousOrSame(firstDay(locale)))

    fun weekRangeMs(nowMs: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = regionalLocale(), weeksAgo: Long = 0): LongRange {
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val start = startOfWeek(today, locale).minusWeeks(weeksAgo)
        val from = start.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = start.plusWeeks(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return from until to
    }

    /**
     * Consecutive weeks with at least one workout. A week still in progress without one does not
     * break the streak yet: on a Monday the streak still shows last week's run of weeks.
     */
    fun streak(startTimesMs: List<Long>, nowMs: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = regionalLocale()): Int {
        val weeks = startTimesMs.mapTo(HashSet()) { startOfWeek(Instant.ofEpochMilli(it).atZone(zone).toLocalDate(), locale) }
        var week = startOfWeek(Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate(), locale)
        if (week !in weeks) week = week.minusWeeks(1)
        var n = 0
        while (week in weeks) {
            n++
            week = week.minusWeeks(1)
        }
        return n
    }

    /**
     * The current hour, and each new one as it starts: a screen left open over midnight moves on
     * to the new day, week and greeting. Checked every few minutes, because a phone that slept
     * wakes up late.
     */
    fun hours(clock: () -> ZonedDateTime = { ZonedDateTime.now() }): Flow<ZonedDateTime> = flow {
        while (true) {
            val now = clock()
            val hour = now.truncatedTo(ChronoUnit.HOURS)
            emit(hour)
            delay(Duration.between(now, hour.plusHours(1)).toMillis().coerceIn(1_000, 5 * 60_000))
        }
    }.distinctUntilChanged()

    fun dayIndexInWeek(timeMs: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = regionalLocale()): Int {
        val d = Instant.ofEpochMilli(timeMs).atZone(zone).toLocalDate()
        val first = firstDay(locale)
        return ((d.dayOfWeek.value - first.value) + 7) % 7
    }
}
