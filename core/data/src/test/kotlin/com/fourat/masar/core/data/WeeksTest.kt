package com.fourat.masar.core.data

import com.fourat.masar.core.data.repo.Weeks
import com.google.common.truth.Truth.assertThat
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.Locale
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** Weekly goals, streaks and challenges across time zones, DST and locales. */
class WeeksTest {
    private val paris = ZoneId.of("Europe/Paris")
    private val tunis = ZoneId.of("Africa/Tunis")
    private val hour = 3_600_000L

    private fun at(zone: ZoneId, m: Int, d: Int, h: Int = 12, min: Int = 0) =
        ZonedDateTime.of(2026, m, d, h, min, 0, 0, zone).toInstant().toEpochMilli()

    @Test fun `the week with the spring DST change is 167 hours and keeps its Sunday evening`() {
        val week = Weeks.weekRangeMs(at(paris, 3, 29, 22), paris, Locale.FRANCE)
        assertThat(week.last + 1 - week.first).isEqualTo(167 * hour)
        assertThat(week.contains(at(paris, 3, 29, 23, 30))).isTrue()
        assertThat(week.contains(at(paris, 3, 30, 0, 30))).isFalse()
    }

    @Test fun `the week with the autumn DST change is 169 hours`() {
        val week = Weeks.weekRangeMs(at(paris, 10, 25, 9), paris, Locale.FRANCE)
        assertThat(week.last + 1 - week.first).isEqualTo(169 * hour)
        assertThat(week.first).isEqualTo(at(paris, 10, 19, 0))
    }

    @Test fun `a Monday 00_30 run counts in the phone's week, not the UTC one`() {
        val mondayEarly = at(tunis, 12, 14, 0, 30) // Sunday 23:30 UTC
        val local = Weeks.weekRangeMs(mondayEarly, tunis, Locale.FRANCE)
        val utc = Weeks.weekRangeMs(mondayEarly, ZoneOffset.UTC, Locale.FRANCE)
        assertThat(local.first).isEqualTo(at(tunis, 12, 14, 0))
        assertThat(utc.first).isLessThan(local.first)
    }

    @Test fun `the first day of the week follows the locale`() {
        val wednesday = at(tunis, 12, 16)
        assertThat(Weeks.dayIndexInWeek(wednesday, tunis, Locale.US)).isEqualTo(3) // Sunday first
        assertThat(Weeks.dayIndexInWeek(wednesday, tunis, Locale.FRANCE)).isEqualTo(2) // Monday first
    }

    @Test fun `a streak survives the start of a week until that week is over`() {
        val mondayMorning = at(tunis, 12, 14, 9)
        val thursdays = listOf(at(tunis, 12, 10), at(tunis, 12, 3), at(tunis, 11, 26))
        // Review fix 21: nothing yet this week must not reset a three-week streak to zero.
        assertThat(Weeks.streak(thursdays, mondayMorning, tunis, Locale.FRANCE)).isEqualTo(3)
        assertThat(Weeks.streak(thursdays + at(tunis, 12, 14, 8), mondayMorning, tunis, Locale.FRANCE)).isEqualTo(4)
        // A missed week still ends it.
        assertThat(Weeks.streak(listOf(at(tunis, 12, 3)), mondayMorning, tunis, Locale.FRANCE)).isEqualTo(0)
        assertThat(Weeks.streak(emptyList(), mondayMorning, tunis, Locale.FRANCE)).isEqualTo(0)
    }

    @Test fun hours_tellAScreenLeftOpenThatANewDayBegan() = runTest {
        val start = LocalDate.of(2026, 12, 20).atTime(22, 40).atZone(tunis)
        val seen = Weeks.hours { start.plus(Duration.ofMillis(testScheduler.currentTime)) }.take(3).toList()
        assertThat(seen.map { it.hour }).containsExactly(22, 23, 0).inOrder()
        assertThat(seen.last().toLocalDate()).isEqualTo(LocalDate.of(2026, 12, 21))
    }
}
