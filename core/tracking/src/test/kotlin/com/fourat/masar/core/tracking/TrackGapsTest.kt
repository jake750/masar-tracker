package com.fourat.masar.core.tracking

import com.fourat.masar.core.model.TrackPoint
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** The drawn line is broken exactly where the way was not recorded. */
class TrackGapsTest {
    /** One point every 3 s, about 4.4 m apart, walking north. */
    private fun walk(fromMs: Long, fromLat: Double, count: Int, segment: Int = 0) =
        List(count) { TrackPoint(timeMs = fromMs + it * 3_000L, latitude = fromLat + it * 0.00004, longitude = 35.2, segment = segment) }

    @Test
    fun anUnbrokenWalk_isOneRun() {
        val points = walk(0, 31.9, 50)
        assertThat(trackRuns(points).toSet()).containsExactly(0)
        assertThat(trackGaps(points)).isEqualTo(TrackGaps())
    }

    @Test
    fun aPauseWalkedAcross_isNotCounted() {
        val points = walk(0, 31.9, 10) + walk(300_000, 31.905, 10, segment = 1)
        assertThat(trackRuns(points)).isEqualTo(List(10) { 0 } + List(10) { 1 })
        assertThat(trackGaps(points)).isEqualTo(TrackGaps(uncounted = true))
    }

    @Test
    fun aPauseOnTheSpot_isNothingToExplain() {
        val points = walk(0, 31.9, 10) + walk(300_000, 31.9004, 10, segment = 1)
        assertThat(trackGaps(points)).isEqualTo(TrackGaps())
    }

    @Test
    fun lostSignal_breaksTheLineInsideASegment() {
        val points = walk(0, 31.9, 10) + walk(120_000, 31.9012, 10)
        assertThat(trackRuns(points)).isEqualTo(List(10) { 0 } + List(10) { 1 })
        assertThat(trackGaps(points)).isEqualTo(TrackGaps(straight = true))
    }

    @Test
    fun standingStillForMinutes_isNotAGap() {
        val points = walk(0, 31.9, 10) + walk(600_000, 31.9004, 10)
        assertThat(trackRuns(points).toSet()).containsExactly(0)
    }

    @Test
    fun theEngineCountsTheStraightLineAcrossLostSignal_andNothingAcrossAPause() {
        // The same 200 m without a fix, once as a tunnel and once as a manual pause.
        fun distanceAcross(pause: Boolean): Pair<Double, TrackGaps> {
            val engine = TrackingEngine.start(com.fourat.masar.core.model.Sport.WALK, 0, autoPause = false, splitLength = 1_000.0)
            val points = ArrayList<TrackPoint>()
            fun feed(fromMs: Long, fromM: Double) = repeat(30) {
                val at = fromM + it * 1.4
                engine.onLocation(
                    com.fourat.masar.core.model.LocationSample(timeMs = fromMs + it * 1_000L, latitude = 31.9 + at / 111_195.0, longitude = 35.2, accuracy = 5f, speed = 1.4f),
                ).committed?.let { p -> points += p }
            }
            feed(1_000, 0.0)
            if (pause) engine.pause(31_000)
            if (pause) engine.resume(170_000)
            feed(171_000, 240.0)
            return points.last().distance to trackGaps(points)
        }
        val (tunnel, tunnelGaps) = distanceAcross(pause = false)
        val (paused, pausedGaps) = distanceAcross(pause = true)
        assertThat(tunnel).isWithin(15.0).of(280.0)
        assertThat(tunnelGaps).isEqualTo(TrackGaps(straight = true))
        assertThat(paused).isWithin(15.0).of(80.0)
        assertThat(pausedGaps).isEqualTo(TrackGaps(uncounted = true))
    }
}
