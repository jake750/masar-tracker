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

    @Test fun `setting off after an auto-pause loses no moving time at the paused sampling rate`() {
        // While auto-paused the app samples every 4 s, so the first fast fix comes late.
        val e = TrackingEngine.start(Sport.RUN, 0, true, 1000.0)
        var t = 0L
        var x = 0.0
        var moving = 0L
        var next = 0L
        fun step(speed: Double) {
            t += 1000
            x += speed
            if (speed > 0) moving += 1000
            if (t >= next) {
                e.onLocation(fix(t, x, 0.0, speed = speed.toFloat()))
                next = t + if (e.state.status == SessionStatus.AUTO_PAUSED) 4_000 else 1_000
            }
        }
        repeat(8) { stop ->
            repeat(120) { step(3.0) }
            repeat(20 + stop) { step(0.0) }
        }
        repeat(60) { step(3.0) }
        // Before the fix: about 6 s lost at each of the eight stops.
        assertThat(e.movingTime(t)).isWithin(8_000).of(moving)
    }

    @Test fun `a cyclist grinding uphill after a stop resumes although slower than the resume speed`() {
        val e = TrackingEngine.start(Sport.RIDE, 0, true, 1000.0)
        for (i in 0..60) e.onLocation(fix(i * 1000L, 6.0 * i, 0.0, speed = 6f))
        for (i in 61..90) e.onLocation(fix(i * 1000L, 360.0, 0.0, speed = 0f))
        assertThat(e.state.status).isEqualTo(SessionStatus.AUTO_PAUSED)
        // 6 km/h: above the pause speed, below the 7.9 km/h that ends a pause by speed alone.
        for (i in 91..190) e.onLocation(fix(i * 1000L, 360.0 + 1.7 * (i - 90), 0.0, speed = 1.7f))
        assertThat(e.state.status).isEqualTo(SessionStatus.RECORDING)
        assertThat(e.movingTime(190_000)).isWithin(8_000).of(160_000)
    }

    @Test fun `displayed speed follows a change of pace as fast at 3 s sampling as at 1 s`() {
        fun secondsTo90Percent(interval: Long): Long {
            val e = TrackingEngine.start(Sport.RUN, 0, false, 1000.0)
            var t = 0L
            var x = 0.0
            while (t < 60_000) { e.onLocation(fix(t, x, 0.0, speed = 2.5f)); t += interval; x += 2.5 * interval / 1000 }
            val change = t
            while (e.state.currentSpeed < 2.5 + 0.9 * 1.5 && t < change + 120_000) {
                x += 4.0 * interval / 1000
                e.onLocation(fix(t, x, 0.0, speed = 4f))
                t += interval
            }
            return (t - change) / 1000
        }
        assertThat(secondsTo90Percent(1_000)).isAtMost(7)
        assertThat(secondsTo90Percent(3_000)).isAtMost(9) // 18 s before the fix
    }

    @Test fun `speed and accuracy are unknown once fixes stop coming`() {
        val e = TrackingEngine.start(Sport.RUN, 0, true, 1000.0)
        for (i in 0..120) e.onLocation(fix(i * 1000L, i * 3.0, 0.0, 4f, 3f))
        // Fixes may be batched for up to 15 s with the screen off: that is not a lost signal.
        assertThat(e.snapshot(135_000).currentSpeed).isWithin(0.1).of(3.0)
        assertThat(e.snapshot(135_000).gpsAccuracy).isEqualTo(4f)
        assertThat(e.snapshot(240_000).currentSpeed).isEqualTo(0.0)
        assertThat(e.snapshot(240_000).gpsAccuracy).isNull()
    }

    @Test fun `one absurd Doppler reading does not become the top speed`() {
        val e = TrackingEngine.start(Sport.WALK, 0, true, 1000.0)
        for (i in 0..120) e.onLocation(fix(i * 1000L, i * 1.4, 0.0, 4f, if (i == 60) 60f else 1.4f))
        assertThat(e.state.maxSpeed).isLessThan(2.0) // 21.9 m/s before the fix
    }

    @Test fun `correcting a poor first fix is not distance`() {
        val e = TrackingEngine.start(Sport.RUN, 0, false, 1000.0)
        // The first fix is 38 m off and says so; the next ones are good.
        e.onLocation(fix(0, 0.0, 38.0, 38f, 3f))
        for (i in 1..100) e.onLocation(fix(i * 1000L, 3.0 * i, 0.0, 4f, 3f))
        assertThat(e.state.distance).isWithin(12.0).of(300.0)
    }

    @Test fun `a fix with broken coordinates is refused and does not poison the session`() {
        val e = TrackingEngine.start(Sport.RUN, 0, false, 1000.0)
        for (i in 0..10) e.onLocation(fix(i * 1000L, 3.0 * i, 0.0, speed = 3f))
        val good = fix(11_000, 33.0, 0.0, speed = 3f)
        for (bad in listOf(good.copy(latitude = Double.NaN), good.copy(longitude = Double.POSITIVE_INFINITY), good.copy(latitude = 123.0), good.copy(accuracy = Float.NaN))) {
            assertThat(e.onLocation(bad).rejected).isNotNull()
        }
        for (i in 11..100) e.onLocation(fix(i * 1000L, 3.0 * i, 0.0, speed = 3f))
        assertThat(e.state.distance).isWithin(10.0).of(300.0)
    }

    @Test fun `a broken altitude is ignored`() {
        val e = TrackingEngine.start(Sport.RUN, 0, false, 1000.0)
        e.onLocation(fix(0, 0.0, 0.0, speed = 3f).copy(altitude = 10.0))
        e.onLocation(fix(1_000, 3.0, 0.0, speed = 3f).copy(altitude = Double.NaN))
        e.onLocation(fix(2_000, 6.0, 0.0, speed = 3f).copy(altitude = 10.0))
        assertThat(e.state.elevation.smoothed).isWithin(0.01).of(10.0)
    }

    @Test fun `a cached fix from before the start or the resume is refused`() {
        val e = TrackingEngine.start(Sport.RUN, 100_000, false, 1000.0)
        assertThat(e.onLocation(fix(97_000, -50.0, 0.0)).rejected).isEqualTo(KalmanLocationFilter.RejectReason.OUT_OF_ORDER)
        assertThat(e.state.status).isEqualTo(SessionStatus.ACQUIRING)
        assertThat(e.onLocation(fix(100_000, 0.0, 0.0)).rejected).isNull()
        e.pause(110_000)
        e.resume(200_000)
        assertThat(e.onLocation(fix(198_000, 0.0, 0.0)).rejected).isEqualTo(KalmanLocationFilter.RejectReason.OUT_OF_ORDER)
        assertThat(e.onLocation(fix(200_000, 0.0, 0.0)).rejected).isNull()
    }

    @Test fun `a lift taken during a manual pause is not climbing`() {
        val e = TrackingEngine.start(Sport.WALK, 0, false, 1000.0)
        for (i in 0..70) e.onLocation(fix(i * 1000L, i * 1.4, 0.0, 4f, 1.4f).copy(altitude = 10.0, verticalAccuracy = 4f))
        e.pause(71_000)
        e.resume(191_000)
        for (i in 0..70) e.onLocation(fix(192_000 + i * 1000L, 98 + i * 1.4, 0.0, 4f, 1.4f).copy(altitude = 70.0, verticalAccuracy = 4f))
        assertThat(e.state.elevation.gain).isLessThan(3.0) // 57.5 m before the fix
    }

    @Test fun `standing still without Doppler speed adds little distance`() {
        for (autoPause in listOf(true, false)) {
            val drift = (1..10).map { seed ->
                val r = Random(seed.toLong())
                val e = TrackingEngine.start(Sport.RUN, 0, autoPause, 1000.0)
                for (i in 0..600) e.onLocation(fix(i * 1000L, r.nextGaussian() * 4, r.nextGaussian() * 4, 6f))
                e.state.distance
            }
            // Before the fix: 316 m on average with auto-pause off, 92 m with it on.
            assertThat(drift.average()).isLessThan(30.0)
        }
    }

    @Test fun `turning auto-pause off during a stop starts the clock again`() {
        val e = TrackingEngine.start(Sport.RUN, 0, true, 1000.0)
        for (i in 0..60) e.onLocation(fix(i * 1000L, 3.0 * i, 0.0, speed = 3f))
        for (i in 61..80) e.onLocation(fix(i * 1000L, 180.0, 0.0, speed = 0f))
        assertThat(e.state.status).isEqualTo(SessionStatus.AUTO_PAUSED)
        val paused = e.movingTime(80_000)

        assertThat(e.setAutoPause(false, 80_000)).isTrue()
        assertThat(e.state.status).isEqualTo(SessionStatus.RECORDING)
        assertThat(e.movingTime(90_000)).isEqualTo(paused + 10_000)
        for (i in 91..120) e.onLocation(fix(i * 1000L, 180.0, 0.0, speed = 0f))
        assertThat(e.state.status).isEqualTo(SessionStatus.RECORDING)
    }

    @Test fun `turning auto-pause on applies to the next stop`() {
        val e = TrackingEngine.start(Sport.RUN, 0, false, 1000.0)
        for (i in 0..60) e.onLocation(fix(i * 1000L, 3.0 * i, 0.0, speed = 3f))
        assertThat(e.setAutoPause(true, 60_000)).isFalse() // the status did not change
        for (i in 61..80) e.onLocation(fix(i * 1000L, 180.0, 0.0, speed = 0f))
        assertThat(e.state.status).isEqualTo(SessionStatus.AUTO_PAUSED)
    }

    @Test fun `noisy fixes do not make a walk much longer than it was`() {
        for (interval in listOf(1_000L, 3_000L)) {
            val errors = (1..20).map { seed ->
                val sim = RouteSimulator(sport = Sport.WALK, seed = seed, laps = 1.0)
                val e = TrackingEngine.start(Sport.WALK, 0, true, 1000.0)
                val r = Random(seed.toLong())
                // Doppler is good but not perfect: 0.15 m/s of noise.
                sim.samples(0, interval).forEach { s ->
                    e.onLocation(s.copy(speed = s.speed?.let { (it + r.nextGaussian() * 0.15).coerceAtLeast(0.0).toFloat() }))
                }
                (e.state.distance - sim.totalDistance) / sim.totalDistance * 100
            }
            assertThat(errors.average()).isWithin(4.0).of(0.0) // up to +10.6 % before the fix
        }
    }

    @Test fun `limiting noise on foot does not shorten a ride`() {
        val errors = (1..20).map { seed ->
            val sim = RouteSimulator(sport = Sport.RIDE, seed = seed, laps = 1.0)
            val e = TrackingEngine.start(Sport.RIDE, 0, true, 1000.0)
            sim.samples(0).forEach { e.onLocation(it) }
            (e.state.distance - sim.totalDistance) / sim.totalDistance * 100
        }
        assertThat(errors.average()).isWithin(1.2).of(0.0)
    }

    @Test fun `a receiver that reports too low a speed cannot shorten a walk by much`() {
        val e = TrackingEngine.start(Sport.WALK, 0, false, 1000.0)
        for (i in 0..1_000) e.onLocation(fix(i * 1000L, 1.4 * i, 0.0, speed = if (i % 3 == 0) 0f else 1.4f))
        assertThat(e.state.distance).isWithin(1400 * 0.03).of(1400.0)
        val slow = TrackingEngine.start(Sport.WALK, 0, false, 1000.0)
        for (i in 0..1_000) slow.onLocation(fix(i * 1000L, 1.4 * i, 0.0, speed = 0.9f))
        assertThat(slow.state.distance).isAtLeast(1400 * 0.87)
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
