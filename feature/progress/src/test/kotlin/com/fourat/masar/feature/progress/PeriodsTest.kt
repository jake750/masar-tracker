package com.fourat.masar.feature.progress

import com.fourat.masar.core.data.repo.UserSettings
import com.fourat.masar.core.model.Sport
import com.fourat.masar.core.model.UnitSystem
import com.fourat.masar.core.model.Workout
import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PeriodsTest {
    private val zone = ZoneId.of("Africa/Tunis")
    private val before = Locale.getDefault()

    @Before fun mondayFirst() = Locale.setDefault(Locale.FRANCE)

    @After fun restore() = Locale.setDefault(before)

    private fun at(date: String, hour: Int = 8) = LocalDate.parse(date).atTime(hour, 0).atZone(zone)
    private fun run(date: String, km: Double) = at(date).toInstant().toEpochMilli().let {
        Workout(it, Sport.RUN, "Run", it, it + 1_800_000, 1_800_000, km * 1_000, 0.0, 0.0, 4.0)
    }

    // Wednesday 16 December 2026; the week before had 10 km by its Wednesday and 30 km after it.
    private val runs = listOf(run("2026-12-15", 12.0), run("2026-12-08", 10.0), run("2026-12-12", 30.0))

    @Test fun halfAWeek_isComparedWithHalfAWeek() {
        val s = progressState(runs, emptyList(), Period.WEEK, at("2026-12-16"))
        assertThat(s.current.sumOf { it.distanceMeters }).isEqualTo(12_000.0)
        assertThat(s.previousDistance).isEqualTo(10_000.0)
        assertThat(s.highlight).isEqualTo(2)
        assertThat(s.buckets[1].meters).isEqualTo(12_000.0)
    }

    @Test fun lastDayOfALongMonth_neverReachesIntoTheMonthItself() {
        // March 31 against February: all of February, and nothing from March.
        val s = progressState(listOf(run("2026-02-28", 5.0), run("2026-03-01", 7.0)), emptyList(), Period.MONTH, at("2026-03-31"))
        assertThat(s.previousDistance).isEqualTo(5_000.0)
        assertThat(s.buckets.sumOf { it.meters }).isEqualTo(7_000.0)
        assertThat(s.highlight).isEqualTo(s.buckets.lastIndex)
    }

    @Test fun home_movesOnToTheNewWeekAtMidnight() {
        val settings = UserSettings()
        val sunday = homeState(runs, settings, at("2026-12-20", 23))
        val monday = homeState(runs, settings, at("2026-12-21", 0))
        assertThat(sunday.weekDistance).isEqualTo(12_000.0)
        assertThat(sunday.todayIndex).isEqualTo(6)
        assertThat(monday.weekDistance).isEqualTo(0.0)
        assertThat(monday.todayIndex).isEqualTo(0)
        assertThat(monday.streakWeeks).isEqualTo(2)
    }

    @Test fun goalSetInKilometres_isStillAChoiceInMiles() {
        assertThat(goalOptions(20_000.0, UnitSystem.IMPERIAL)).contains(20_000.0)
        assertThat(goalOptions(20_000.0, UnitSystem.METRIC)).hasSize(9)
    }
}
