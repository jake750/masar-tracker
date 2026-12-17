package com.fourat.masar.core.designsystem

import com.fourat.masar.core.designsystem.format.Formatters
import com.fourat.masar.core.model.Sport
import com.fourat.masar.core.model.UnitSystem
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FormattersTest {
    @Test fun distance_metricAndImperial() {
        assertThat(Formatters.distance(10_420.0, UnitSystem.METRIC)).isEqualTo("10.42")
        assertThat(Formatters.distance(1609.344, UnitSystem.IMPERIAL)).isEqualTo("1.00")
        assertThat(Formatters.distance(123_456.0, UnitSystem.METRIC)).isEqualTo("123.5")
    }

    @Test fun pace_perKmAndPerMile() {
        assertThat(Formatters.pace(1000.0 / 312, UnitSystem.METRIC)).isEqualTo("5:12")
        assertThat(Formatters.pace(1609.344 / 480, UnitSystem.IMPERIAL)).isEqualTo("8:00")
    }

    @Test fun pace_isADashWhenStandingStill() {
        assertThat(Formatters.pace(0.0, UnitSystem.METRIC)).isEqualTo("–:––")
        assertThat(Formatters.pace(0.2, UnitSystem.METRIC)).isEqualTo("–:––")
    }

    @Test fun ridesShowSpeedNotPace() {
        assertThat(Formatters.primarySpeed(Sport.RIDE, 10.0, UnitSystem.METRIC)).isEqualTo("36.0")
        assertThat(Formatters.primarySpeed(Sport.RUN, 1000.0 / 300, UnitSystem.METRIC)).isEqualTo("5:00")
    }

    @Test fun durations() {
        assertThat(Formatters.duration(65_000)).isEqualTo("1:05")
        assertThat(Formatters.duration(3_725_000)).isEqualTo("1:02:05")
        assertThat(Formatters.durationShort(3_900_000)).isEqualTo("1h 05m")
        assertThat(Formatters.durationShort(42 * 60_000L)).isEqualTo("42m")
    }
}
