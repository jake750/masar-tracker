package com.fourat.masar.core.tracking

import com.fourat.masar.core.model.TrackPoint

/** Longer than any pause between two points of a tracked runner: nothing was measured in between. */
private const val LOST_SIGNAL_MS = 20_000L

/** A shorter jump is not worth a dashed line or a remark. */
private const val MIN_GAP_M = 40.0

/** Parts of a track where the phone did not know the way, so any line drawn there is a guess. */
data class TrackGaps(
    /** Not recorded (a pause, or Android stopped the app) and not part of the distance. */
    val uncounted: Boolean = false,
    /** GPS was lost on the way: the distance across is the straight line, the least it can have been. */
    val straight: Boolean = false,
)

private fun jump(a: TrackPoint, b: TrackPoint) = Geo.distance(a.latitude, a.longitude, b.latitude, b.longitude)

private fun lostSignal(a: TrackPoint, b: TrackPoint) = b.timeMs - a.timeMs >= LOST_SIGNAL_MS && jump(a, b) >= MIN_GAP_M

/**
 * Numbers the stretches that were really recorded, one entry per point. The number changes at a
 * pause and where the signal was lost, so the map can tell the way walked from the way guessed.
 */
fun trackRuns(points: List<TrackPoint>): List<Int> {
    var run = 0
    return points.mapIndexed { i, p ->
        if (i > 0 && (p.segment != points[i - 1].segment || lostSignal(points[i - 1], p))) run++
        run
    }
}

/** What to say about the gaps of a track. */
fun trackGaps(points: List<TrackPoint>): TrackGaps {
    var gaps = TrackGaps()
    for (i in 1 until points.size) {
        val a = points[i - 1]
        val b = points[i]
        if (a.segment != b.segment) {
            if (jump(a, b) >= MIN_GAP_M) gaps = gaps.copy(uncounted = true)
        } else if (lostSignal(a, b)) {
            gaps = gaps.copy(straight = true)
        }
    }
    return gaps
}
