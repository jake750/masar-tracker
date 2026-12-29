package com.fourat.masar.core.tracking

import com.fourat.masar.core.model.LocationSample
import com.fourat.masar.core.model.SessionStatus
import com.fourat.masar.core.model.Sport
import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import org.junit.Test

class TrackingEngineTest {
    private val t0 = 1_700_000_000_000L

    private fun run(sim: RouteSimulator, autoPause: Boolean = true): Pair<TrackingEngine, Long> {
        val engine = TrackingEngine.start(Sport.RUN, t0, autoPause, 1000.0)
        var last = t0
        sim.samples(t0).forEach { engine.onLocation(it); last = it.timeMs }
        return engine to last
    }

    @Test fun `clean route distance matches the route within 1 percent`() {
        val sim = RouteSimulator(noise = false, laps = 1.0)
        val (engine, end) = run(sim, autoPause = false)
        assertThat(engine.state.distance).isWithin(sim.totalDistance * 0.01).of(sim.totalDistance)
        assertThat(engine.finish(end).splits.size).isEqualTo(5)
    }

    @Test fun `noisy GPS with jumps still lands within 3 percent`() {
        val sim = RouteSimulator(noise = true, laps = 1.2, seed = 11)
        val (engine, _) = run(sim)
        assertThat(engine.state.distance).isWithin(sim.totalDistance * 0.03).of(sim.totalDistance)
    }

    @Test fun `raw distance with the same noise would be far worse`() {
        val sim = RouteSimulator(noise = true, laps = 1.0, seed = 11)
        var raw = 0.0
        var prev: LocationSample? = null
        sim.samples(t0).forEach { s ->
            prev?.let { raw += Geo.distance(it.latitude, it.longitude, s.latitude, s.longitude) }
            prev = s
        }
        val (engine, _) = run(RouteSimulator(noise = true, laps = 1.0, seed = 11))
        val rawError = kotlin.math.abs(raw - sim.totalDistance)
        val filteredError = kotlin.math.abs(engine.state.distance - sim.totalDistance)
        assertThat(filteredError).isLessThan(rawError / 3)
    }

    @Test fun `auto-pause removes the stop at the crossing from moving time`() {
        val sim = RouteSimulator(noise = true, laps = 1.0, seed = 5)
        val engine = TrackingEngine.start(Sport.RUN, t0, true, 1000.0)
        val statuses = mutableListOf<SessionStatus>()
        var end = t0
        sim.samples(t0).forEach { s -> engine.onLocation(s).statusChanged?.let(statuses::add); end = s.timeMs }
        assertThat(statuses).contains(SessionStatus.AUTO_PAUSED)
        assertThat(statuses.last()).isEqualTo(SessionStatus.RECORDING)
        val finished = engine.finish(end)
        val elapsed = end - t0
        // The 25 s stop is excluded (with a few seconds of filter lag either way).
        assertThat(elapsed - finished.movingTimeMs).isAtLeast(15_000)
        assertThat(elapsed - finished.movingTimeMs).isAtMost(35_000)
    }

    @Test fun `ground covered during a manual pause is not counted`() {
        val proj = LocalProjection(36.83, 10.23)
        val e = TrackingEngine.start(Sport.WALK, t0, false, 1000.0)
        fun fix(t: Long, east: Double) = LocationSample(t, proj.toLat(0.0), proj.toLon(east), 4f)
        for (i in 0..60) e.onLocation(fix(t0 + i * 1000L, i * 1.4))
        val before = e.state.distance
        e.pause(t0 + 61_000)
        e.onLocation(fix(t0 + 70_000, 500.0)) // ignored while paused
        e.resume(t0 + 120_000)
        for (i in 0..30) e.onLocation(fix(t0 + 120_000 + i * 1000L, 800.0 + i * 1.4))
        val after = e.state.distance - before
        assertThat(before).isWithin(3.0).of(84.0)
        assertThat(after).isWithin(4.0).of(42.0)
        assertThat(e.finish(t0 + 151_000).movingTimeMs).isWithin(1_500).of(91_000)
    }

    @Test fun `a session restored after process death finishes like an uninterrupted one`() {
        val sim = RouteSimulator(noise = true, laps = 1.0, seed = 21)
        val samples = sim.samples(t0).toList()
        val (reference, end) = run(RouteSimulator(noise = true, laps = 1.0, seed = 21))

        val first = TrackingEngine.start(Sport.RUN, t0, true, 1000.0)
        val cut = samples.size / 2
        samples.take(cut).forEach { first.onLocation(it) }
        // The checkpoint survives as JSON in the database; 20 s of fixes are lost while the process is dead.
        val json = Json.encodeToString(EngineState.serializer(), first.state)
        val restored = TrackingEngine.restore(Json.decodeFromString(EngineState.serializer(), json), samples[cut - 1].timeMs)
        samples.drop(cut + 20).forEach { restored.onLocation(it) }

        assertThat(restored.state.distance).isWithin(reference.state.distance * 0.02).of(reference.state.distance)
        assertThat(restored.finish(end).movingTimeMs).isWithin(30_000).of(reference.finish(end).movingTimeMs)
    }

    @Test fun `an auto-pause that outlived a long process death adds no moving time for it`() {
        val proj = LocalProjection(36.83, 10.23)
        fun fix(t: Long, east: Double, speed: Float) = LocationSample(t, proj.toLat(0.0), proj.toLon(east), 4f, speed = speed)
        val first = TrackingEngine.start(Sport.RUN, t0, true, 1000.0)
        for (i in 0..60) first.onLocation(fix(t0 + i * 1000L, i * 3.0, 3f))
        for (i in 61..90) first.onLocation(fix(t0 + i * 1000L, 180.0, 0f))
        assertThat(first.state.status).isEqualTo(SessionStatus.AUTO_PAUSED)
        val before = first.movingTime(t0 + 90_000)
        val restored = TrackingEngine.restore(first.state, t0 + 90_000)

        val back = t0 + 30 * 60_000L
        for (i in 0..10) restored.onLocation(fix(back + i * 1000L, 2_700.0 + i * 3.0, 3f))

        assertThat(restored.state.status).isEqualTo(SessionStatus.RECORDING)
        assertThat(restored.movingTime(back + 10_000) - before).isAtMost(10_000)
    }

    @Test fun `fixes older than the restored checkpoint are refused`() {
        val samples = RouteSimulator(noise = false, laps = 0.5).samples(t0).toList()
        val first = TrackingEngine.start(Sport.RUN, t0, false, 1000.0)
        samples.take(300).forEach { first.onLocation(it) }
        val restored = TrackingEngine.restore(first.state, samples[299].timeMs)
        val before = restored.state
        // A source whose clock restarted behind the checkpoint replays earlier fixes: none may count.
        samples.take(100).forEach {
            assertThat(restored.onLocation(it).rejected).isEqualTo(KalmanLocationFilter.RejectReason.OUT_OF_ORDER)
        }
        assertThat(restored.state.distance).isEqualTo(before.distance)
        assertThat(restored.movingTime(samples[300].timeMs)).isAtLeast(first.movingTime(samples[299].timeMs))
    }

    @Test fun `the clock runs from Start, before any fix`() {
        val e = TrackingEngine.start(Sport.RUN, t0, true, 1000.0)
        assertThat(e.state.status).isEqualTo(SessionStatus.ACQUIRING)
        val waiting = e.snapshot(t0 + 10_000)
        assertThat(waiting.movingTimeMs).isEqualTo(10_000)
        assertThat(waiting.distanceMeters).isEqualTo(0.0)
        assertThat(waiting.averageSpeed).isEqualTo(0.0)
        e.onLocation(LocationSample(t0 + 10_000, 36.83, 10.23, 5f))
        assertThat(e.state.status).isEqualTo(SessionStatus.RECORDING)
        assertThat(e.movingTime(t0 + 15_000)).isEqualTo(15_000)
    }

    /** Walks east at 1.4 m/s; [from] and [to] are seconds after the start. */
    private fun walk(e: TrackingEngine, from: Int, to: Int) {
        val proj = LocalProjection(31.9, 35.2)
        for (i in from..to) e.onLocation(LocationSample(t0 + i * 1000L, proj.toLat(0.0), proj.toLon(i * 1.4), 5f, speed = 1.4f))
    }

    @Test fun `a first fix after five minutes adds no distance and does not spoil the pace`() {
        val e = TrackingEngine.start(Sport.WALK, t0, true, 1000.0)
        walk(e, 300, 1_200)
        val end = t0 + 1_200_000
        assertThat(e.state.distance).isWithin(20.0).of(900 * 1.4) // nothing for the five minutes nobody measured
        val live = e.snapshot(end)
        assertThat(live.movingTimeMs).isEqualTo(1_200_000)
        assertThat(live.waitedMs).isEqualTo(300_000)
        assertThat(live.averageSpeed).isWithin(0.03).of(1.4)
        val done = e.finish(end)
        assertThat(done.movingTimeMs).isEqualTo(1_200_000)
        // The first kilometre took 714 s of walking, not 1014.
        assertThat(done.splits.first().durationMs).isWithin(15_000).of(714_000)
    }

    @Test fun `early fixes too rough to use keep the session waiting but are reported`() {
        val e = TrackingEngine.start(Sport.WALK, t0, true, 1000.0)
        val u = e.onLocation(LocationSample(t0 + 5_000, 31.9, 35.2, 65f))
        assertThat(u.rejected).isEqualTo(KalmanLocationFilter.RejectReason.INACCURATE)
        val s = e.snapshot(t0 + 6_000)
        assertThat(s.status).isEqualTo(SessionStatus.ACQUIRING)
        assertThat(s.gpsAccuracy).isEqualTo(65f)
        assertThat(s.movingTimeMs).isEqualTo(6_000)
    }

    @Test fun `pausing before the first fix stops the clock and resuming starts it again`() {
        val e = TrackingEngine.start(Sport.WALK, t0, true, 1000.0)
        assertThat(e.pause(t0 + 20_000)).isTrue()
        assertThat(e.movingTime(t0 + 60_000)).isEqualTo(20_000)
        e.resume(t0 + 60_000)
        assertThat(e.state.status).isEqualTo(SessionStatus.ACQUIRING)
        assertThat(e.movingTime(t0 + 70_000)).isEqualTo(30_000)
        walk(e, 70, 100)
        assertThat(e.state.waitedMs).isEqualTo(30_000)
        assertThat(e.movingTime(t0 + 100_000)).isEqualTo(60_000)
    }

    @Test fun `a session killed before its first fix goes on counting when it is restored`() {
        val e = TrackingEngine.start(Sport.WALK, t0, true, 1000.0)
        val restored = TrackingEngine.restore(e.state, t0 + 30_000, nowMs = t0 + 90_000)
        assertThat(restored.state.status).isEqualTo(SessionStatus.ACQUIRING)
        assertThat(restored.movingTime(t0 + 100_000)).isEqualTo(40_000)
        walk(restored, 100, 130)
        assertThat(restored.state.waitedMs).isEqualTo(40_000)
        assertThat(restored.state.distance).isWithin(4.0).of(42.0)
    }

    @Test fun `a session that never got a fix keeps its time and has no pace`() {
        val e = TrackingEngine.start(Sport.RUN, t0, true, 1000.0)
        val done = e.finish(t0 + 600_000)
        assertThat(done.movingTimeMs).isEqualTo(600_000)
        assertThat(done.state.waitedMs).isEqualTo(600_000)
        assertThat(done.state.distance).isEqualTo(0.0)
        assertThat(done.splits).isEmpty()
    }

    @Test fun `a lost signal is reported while the clock keeps running`() {
        val e = TrackingEngine.start(Sport.WALK, t0, true, 1000.0)
        walk(e, 1, 60)
        assertThat(e.snapshot(t0 + 65_000).signalLost).isFalse()
        val lost = e.snapshot(t0 + 90_000)
        assertThat(lost.signalLost).isTrue()
        assertThat(lost.movingTimeMs).isEqualTo(90_000)
        assertThat(lost.currentSpeed).isEqualTo(0.0)
    }

    @Test fun `after a restart the clock goes on at once, and an old fix adds no time`() {
        val e = TrackingEngine.start(Sport.WALK, t0, false, 1000.0)
        for (i in 0..60) e.onLocation(LocationSample(t0 + i * 1000L, 36.83 + i * 0.0000125, 10.23, 5f, speed = 1.4f))
        // Killed after a minute, back twenty minutes later; the phone's last position is five minutes old.
        val back = t0 + 60_000 + 20 * 60_000
        val restored = TrackingEngine.restore(e.state, t0 + 60_000, nowMs = back)
        assertThat(restored.onLocation(LocationSample(back - 5 * 60_000, 36.84, 10.23, 5f)).rejected).isEqualTo(KalmanLocationFilter.RejectReason.OUT_OF_ORDER)
        assertThat(restored.movingTime(back + 30_000)).isEqualTo(90_000)
        // The first real fix comes after 30 s: those count, the twenty minutes do not.
        restored.onLocation(LocationSample(back + 30_000, 36.84, 10.23, 5f, speed = 1.4f))
        assertThat(restored.movingTime(back + 40_000)).isEqualTo(100_000)
        assertThat(restored.state.segment).isEqualTo(1)
    }

    @Test fun `heart rate feeds average and max, absurd values are ignored`() {
        val e = TrackingEngine.start(Sport.RUN, t0, true, 1000.0)
        e.onLocation(LocationSample(t0, 36.83, 10.23, 5f))
        listOf(120, 140, 160, 400, 10).forEach { e.onHeartRate(it, t0 + 1_000) }
        assertThat(e.state.hrMax).isEqualTo(160)
        assertThat(e.state.hrSum / e.state.hrCount).isEqualTo(140)
    }
}
