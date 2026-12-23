package com.fourat.masar.feature.activities

import com.fourat.masar.core.model.HeartRateSample
import com.fourat.masar.core.model.Split
import com.fourat.masar.core.model.TrackPoint
import com.fourat.masar.core.model.UnitSystem
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DetailMathTest {
    private fun split(index: Int, meters: Double) = Split(index, meters, 300_000, 0.0)

    @Test fun kilometreSplits_stayKilometresAfterSwitchingToMiles() {
        val run = listOf(split(1, 1_000.0), split(2, 1_000.0), split(3, 400.0))
        assertThat(splitLength(run, UnitSystem.IMPERIAL)).isEqualTo(1_000.0)
        assertThat(splitLength(run, UnitSystem.METRIC)).isEqualTo(1_000.0)
    }

    @Test fun mileSplits_stayMilesAfterSwitchingToKilometres() {
        assertThat(splitLength(listOf(split(1, 1_609.4), split(2, 700.0)), UnitSystem.METRIC)).isEqualTo(1_609.344)
    }

    @Test fun oneShortSplit_usesTheCurrentUnit() {
        assertThat(splitLength(listOf(split(1, 600.0)), UnitSystem.IMPERIAL)).isEqualTo(1_609.344)
        assertThat(splitLength(listOf(split(1, 600.0)), UnitSystem.METRIC)).isEqualTo(1_000.0)
    }

    @Test fun borrowedHeartRate_goesToTheNearestPointOnly() {
        val track = listOf(0L, 20_000L, 100_000L).map { TrackPoint(it, 36.8, 10.18) }
        val merged = withHeartRate(track, listOf(HeartRateSample(1_000, 110), HeartRateSample(22_000, 140)))
        assertThat(merged.map { it.heartRate }).containsExactly(110, 140, null).inOrder()
    }

    @Test fun waitingAtALight_doesNotFlattenThePaceChart() {
        val run = List(200) { if (it in 100..103) 0.6 else 3.0 + (it % 5) * 0.1 }
        val held = holdSlowOutliers(run)
        assertThat(held.min()).isGreaterThan(2.5)
        assertThat(held.filterIndexed { i, _ -> i !in 100..103 }).isEqualTo(run.filterIndexed { i, _ -> i !in 100..103 })
    }
}
