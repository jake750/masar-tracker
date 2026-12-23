package com.fourat.masar.core.tracking

import com.google.common.truth.Truth.assertThat
import kotlin.random.Random
import org.junit.Test

class ElevationAndSplitsTest {
    @Test fun `noise on flat ground does not add climbing`() {
        val rnd = Random(3)
        var s = ElevationState()
        repeat(600) { s = ElevationTracker.update(s, 20.0 + (rnd.nextDouble() - 0.5) * 4) }
        assertThat(s.gain).isLessThan(4.0)
    }

    @Test fun `a steady 30 m climb is measured`() {
        var s = ElevationState()
        repeat(301) { s = ElevationTracker.update(s, 10.0 + it * 0.1) }
        repeat(30) { s = ElevationTracker.update(s, 40.0) }
        assertThat(s.gain).isWithin(3.5).of(30.0)
        assertThat(s.loss).isEqualTo(0.0)
    }

    @Test fun `noisy altitude that reports its poor accuracy adds little climbing in an hour`() {
        val gains = (1..10).map { seed ->
            val rnd = java.util.Random(seed.toLong())
            var s = ElevationState()
            repeat(3_600) { s = ElevationTracker.update(s, 50 + rnd.nextGaussian() * 3, 6f) }
            s.gain
        }
        assertThat(gains.average()).isLessThan(15.0) // 145 m before the fix
    }

    @Test fun `hills are still measured when the reported accuracy is only fair`() {
        // Five hills of 40 m, ten minutes each.
        var s = ElevationState()
        repeat(3_000) { s = ElevationTracker.update(s, 50 + 20 * (1 - Math.cos(it / 600.0 * 2 * Math.PI)), 6f) }
        assertThat(s.gain).isWithin(12.0).of(200.0)
    }

    @Test fun `ignores altitude with poor vertical accuracy`() {
        val s = ElevationTracker.update(ElevationState(), 500.0, verticalAccuracy = 60f)
        assertThat(s.smoothed).isNull()
    }

    @Test fun `even pace gives equal kilometre splits with interpolated boundaries`() {
        var s = SplitState(1000.0)
        // 4 m/s, a fix every 3 s: boundaries never fall on a fix.
        var d = 0.0
        var t = 0L
        while (d < 2_500) {
            d += 12.0; t += 3_000
            s = SplitTracker.update(s, d, t, null, 150)
        }
        assertThat(s.splits).hasSize(2)
        s.splits.forEach { assertThat(it.durationMs).isWithin(5).of(250_000) }
        assertThat(s.splits[0].averageHeartRate).isEqualTo(150)
        val all = SplitTracker.finish(s, null)
        assertThat(all).hasSize(3)
        assertThat(all.last().distance).isWithin(13.0).of(508.0)
    }

    @Test fun `splits are cut in miles for imperial users`() {
        var s = SplitState(1609.344)
        var d = 0.0; var t = 0L
        while (d < 3_300) { d += 4.0; t += 1_000; s = SplitTracker.update(s, d, t, null, null) }
        assertThat(s.splits).hasSize(2)
        assertThat(s.splits[0].durationMs).isWithin(1_000).of(402_336)
    }
}
