package com.fourat.masar.core.tracking

import com.fourat.masar.core.model.GpsMode
import com.fourat.masar.core.model.SessionStatus
import com.fourat.masar.core.model.Sport
import com.fourat.masar.core.model.TrackPoint
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BestEffortsAndPolicyTest {
    private fun track(speeds: List<Double>): List<TrackPoint> {
        var d = 0.0
        return speeds.mapIndexed { i, v -> d += v; TrackPoint(i * 1000L, 0.0, 0.0, distance = d) }
    }

    @Test fun `finds the fast kilometre inside a slow run`() {
        val pts = track(List(600) { 3.0 } + List(400) { 5.0 } + List(600) { 3.0 })
        val best = BestEfforts.fastest(pts, BestEfforts.movingTimeline(pts), 1000.0)
        assertThat(best).isEqualTo(200_000)
    }

    @Test fun `no best effort when the run is too short`() {
        val pts = track(List(100) { 3.0 })
        assertThat(BestEfforts.fastest(pts, BestEfforts.movingTimeline(pts), 1000.0)).isNull()
    }

    @Test fun `pauses between segments are not moving time`() {
        val pts = listOf(
            TrackPoint(0, 0.0, 0.0, segment = 0), TrackPoint(1_000, 0.0, 0.0, segment = 0),
            TrackPoint(120_000, 0.0, 0.0, segment = 1), TrackPoint(121_000, 0.0, 0.0, segment = 1),
        )
        assertThat(BestEfforts.movingTimeline(pts).last()).isEqualTo(2_000)
    }

    @Test fun `sampling slows down while auto-paused and on low battery`() {
        val normal = SamplingPolicy.choose(Sport.RUN, GpsMode.BALANCED, SessionStatus.RECORDING, 80, false, false)
        val low = SamplingPolicy.choose(Sport.RUN, GpsMode.BALANCED, SessionStatus.RECORDING, 10, false, false)
        val paused = SamplingPolicy.choose(Sport.RUN, GpsMode.BALANCED, SessionStatus.AUTO_PAUSED, 80, false, false)
        val charging = SamplingPolicy.choose(Sport.RUN, GpsMode.BALANCED, SessionStatus.RECORDING, 10, true, true)
        assertThat(low.intervalMs).isGreaterThan(normal.intervalMs)
        assertThat(paused.intervalMs).isGreaterThan(normal.intervalMs)
        assertThat(charging.intervalMs).isEqualTo(normal.intervalMs)
    }

    @Test fun `gps is off during a manual pause and batches with the screen off`() {
        assertThat(SamplingPolicy.needsGps(SessionStatus.PAUSED)).isFalse()
        assertThat(SamplingPolicy.needsGps(SessionStatus.AUTO_PAUSED)).isTrue()
        val pocket = SamplingPolicy.choose(Sport.RUN, GpsMode.BALANCED, SessionStatus.RECORDING, 80, false, false, screenOn = false, liveFeedback = false)
        val spoken = SamplingPolicy.choose(Sport.RUN, GpsMode.BALANCED, SessionStatus.RECORDING, 80, false, false, screenOn = false, liveFeedback = true)
        assertThat(pocket.maxDelayMs).isGreaterThan(0)
        assertThat(spoken.maxDelayMs).isEqualTo(0)
    }

    @Test fun `rides always sample at 1 Hz unless the battery is low`() {
        assertThat(SamplingPolicy.choose(Sport.RIDE, GpsMode.BALANCED, SessionStatus.RECORDING, 50, false, false).intervalMs).isEqualTo(1_000)
    }

    @Test fun `gpx has one trkseg per segment, heart rate and escaped names`() {
        val pts = listOf(
            TrackPoint(0, 36.8, 10.2, altitude = 5.0, heartRate = 140, segment = 0),
            TrackPoint(1_000, 36.8001, 10.2, segment = 0),
            TrackPoint(60_000, 36.8002, 10.2, segment = 1),
        )
        val gpx = Gpx.write("Run <& fun>", Sport.RUN, 0, pts)
        assertThat(Regex("<trkseg>").findAll(gpx).count()).isEqualTo(2)
        assertThat(gpx).contains("<gpxtpx:hr>140</gpxtpx:hr>")
        assertThat(gpx).contains("Run &lt;&amp; fun&gt;")
        assertThat(gpx).contains("<time>1970-01-01T00:01:00Z</time>")
    }

    @Test fun `a 20 second stop is left out of best efforts as it is out of moving time`() {
        val pts = listOf(
            TrackPoint(0, 0.0, 0.0, distance = 0.0),
            TrackPoint(100_000, 0.0, 0.0, distance = 400.0),
            TrackPoint(120_000, 0.0, 0.0, distance = 408.0), // stood at a crossing
            TrackPoint(220_000, 0.0, 0.0, distance = 808.0),
        )
        assertThat(BestEfforts.movingTimeline(pts).last()).isEqualTo(200_000)
    }

    @Test fun `gpx drops characters that XML does not allow`() {
        val gpx = Gpx.write("Run\u0000\u000B home \uD83C", Sport.RUN, 0, emptyList())
        assertThat(gpx).contains("<name>Run home </name>")
    }

    @Test fun `calories are rounded, not cut`() {
        // 6 MET × 70 kg × 599.5 s = 69.94 kcal
        assertThat(Calories.estimate(Sport.RUN, 599_500, 900.0)).isEqualTo(70)
    }

    @Test fun `calorie estimate is in a sane range for a 5k run`() {
        assertThat(Calories.estimate(Sport.RUN, 27 * 60_000L, 5_000.0)).isIn(com.google.common.collect.Range.closed(300, 420))
    }
}
