package com.fourat.masar.core.tracking

import com.fourat.masar.core.model.LocationSample
import com.fourat.masar.core.model.SessionStatus
import com.fourat.masar.core.model.Sport
import com.fourat.masar.core.model.TrackPoint
import com.google.common.truth.Truth.assertThat
import java.util.Random
import org.junit.Test

/**
 * Situations from the field that broke earlier versions: each test is a regression for a bug
 * found by driving the compiled engine with synthetic fixes (east/north metres around Tunis).
 */
class FieldScenariosTest {
    private val lat0 = 36.83
    private val lon0 = 10.23
    private val mPerDegLat = 111_195.0
    private val mPerDegLon = 111_195.0 * Math.cos(Math.toRadians(lat0))

    private fun fix(t: Long, east: Double, north: Double, acc: Float = 5f, speed: Float? = null) =
        LocationSample(t, lat0 + north / mPerDegLat, lon0 + east / mPerDegLon, acc, null, null, speed)

    @Test fun `a multi-fix multipath excursion is not counted out and back`() {
        // Running east at 3 m/s; eight fixes in a row land 250 m north (a glass facade), then it snaps back.
        val e = TrackingEngine.start(Sport.RUN, 0, false, 1000.0)
        for (i in 0..200) {
            val north = if (i in 60 until 68) 250.0 else 0.0
            e.onLocation(fix(i * 1000L, 3.0 * i, north, speed = 3f))
        }
        // Before the fix: 1067 m (both 250 m jumps counted). Truth: 600 m.
        assertThat(e.state.distance).isWithin(30.0).of(600.0)
    }

    @Test fun `a long outage after process death adds neither distance nor moving time`() {
        val e = TrackingEngine.start(Sport.RUN, 0, true, 1000.0)
        for (i in 0..600) e.onLocation(fix(i * 1000L, 3.0 * i, 0.0, speed = 3f))
        val killedAt = 600_000L
        val before = e.state.distance
        val movingBefore = e.movingTime(killedAt)

        // Reopened three hours later, 1.5 km further on (they walked home).
        val restored = TrackingEngine.restore(e.state, killedAt)
        val back = killedAt + 3 * 3_600_000L
        for (i in 0 until 5) restored.onLocation(fix(back + i * 1000L, 1800.0 + 1500.0, 0.0, speed = 0.1f))
        val done = restored.finish(back + 10_000)

        // Before the fix: 3300 m and 3 h 10 min of moving time.
        assertThat(done.state.distance).isWithin(5.0).of(before)
        assertThat(done.movingTimeMs).isAtMost(movingBefore + 15_000)
    }

    @Test fun `a short outage after process death is bridged as continuous movement`() {
        val e = TrackingEngine.start(Sport.RUN, 0, false, 1000.0)
        for (i in 0..300) e.onLocation(fix(i * 1000L, 3.0 * i, 0.0, speed = 3f))
        val restored = TrackingEngine.restore(e.state, 300_000L)
        for (i in 320..400) restored.onLocation(fix(i * 1000L, 3.0 * i, 0.0, speed = 3f))
        assertThat(restored.state.distance).isWithin(15.0).of(1200.0)
        assertThat(restored.movingTime(400_000)).isWithin(5_000).of(400_000)
    }

    @Test fun `a gps gap mid run does not fake a best effort`() {
        // 4 m/s for 900 s with a 90 s tunnel: the true fastest kilometre is 250 s.
        val e = TrackingEngine.start(Sport.RUN, 0, false, 1000.0)
        val points = mutableListOf<TrackPoint>()
        for (i in 0..900) {
            if (i in 301 until 390) continue
            e.onLocation(fix(i * 1000L, 4.0 * i, 0.0, speed = 4f)).committed?.let(points::add)
        }
        val best = BestEfforts.fastest(points, BestEfforts.movingTimeline(points), 1000.0)!!
        // Before the fix: 159 s.
        assertThat(best).isWithin(8_000).of(250_000)
    }

    @Test fun `a stop at auto-pause still does not count in best efforts`() {
        val e = TrackingEngine.start(Sport.RUN, 0, true, 1000.0)
        val points = mutableListOf<TrackPoint>()
        var t = 0L
        var x = 0.0
        repeat(2) {
            repeat(200) { t += 1000; x += 4; e.onLocation(fix(t, x, 0.0, speed = 4f)).committed?.let(points::add) }
            repeat(120) { t += 1000; e.onLocation(fix(t, x, 0.0, speed = 0f)).committed?.let(points::add) }
        }
        val best = BestEfforts.fastest(points, BestEfforts.movingTimeline(points), 1000.0)!!
        assertThat(best).isWithin(10_000).of(250_000)
    }

    @Test fun `standing still with auto-pause off adds almost no distance`() {
        val r = Random(1)
        val e = TrackingEngine.start(Sport.RUN, 0, false, 1000.0)
        for (i in 0..600) {
            e.onLocation(fix(i * 1000L, r.nextGaussian() * 4, r.nextGaussian() * 4, 6f, Math.abs(r.nextGaussian() * 0.2).toFloat()))
        }
        // Before the fix: 49 m over ten minutes. (Fixes without Doppler speed still drift; see DECISIONS.md.)
        assertThat(e.state.distance).isLessThan(10.0)
    }

    @Test fun `auto-pause stops do not bias distance or moving time`() {
        val e = TrackingEngine.start(Sport.RUN, 0, true, 1000.0)
        var t = 0L
        var x = 0.0
        var moving = 0L
        repeat(4) {
            repeat(120) { t += 1000; x += 3; moving += 1000; e.onLocation(fix(t, x, 0.0, speed = 3f)) }
            repeat(20) { t += 1000; e.onLocation(fix(t, x, 0.0, speed = 0f)) }
        }
        assertThat(e.state.distance).isWithin(x * 0.03).of(x)
        assertThat(e.movingTime(t).toDouble()).isWithin(moving * 0.05).of(moving.toDouble())
    }

    @Test fun `heart rate and cadence expire and only count while moving`() {
        val e = TrackingEngine.start(Sport.RUN, 0, false, 1000.0)
        e.onLocation(fix(1_000, 0.0, 0.0, speed = 3f))
        e.onHeartRate(150, 2_000)
        e.onCadence(170, 2_000)
        assertThat(e.snapshot(5_000).heartRate).isEqualTo(150)
        assertThat(e.snapshot(5_000).cadence).isEqualTo(170)
        // The strap fell off: twelve seconds later the reading is unknown, not frozen.
        assertThat(e.snapshot(14_000).heartRate).isNull()
        assertThat(e.snapshot(14_000).cadence).isNull()
        val committed = e.onLocation(fix(20_000, 60.0, 0.0, speed = 3f)).committed
        assertThat(committed?.heartRate).isNull()

        e.pause(21_000)
        e.onHeartRate(90, 22_000)
        assertThat(e.state.hrCount).isEqualTo(1)
        assertThat(e.state.hrSum).isEqualTo(150)
    }

    @Test fun `a restored session refuses fixes from before its checkpoint`() {
        val e = TrackingEngine.start(Sport.RUN, 0, false, 1000.0)
        for (i in 0..100) e.onLocation(fix(i * 1000L, 3.0 * i, 0.0, speed = 3f))
        val restored = TrackingEngine.restore(e.state, 105_000)
        val update = restored.onLocation(fix(103_000, 309.0, 0.0, speed = 3f))
        assertThat(update.rejected).isEqualTo(KalmanLocationFilter.RejectReason.OUT_OF_ORDER)
        assertThat(restored.state.status).isEqualTo(SessionStatus.RECORDING)
    }
}
