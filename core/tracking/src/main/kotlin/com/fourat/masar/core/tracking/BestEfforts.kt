package com.fourat.masar.core.tracking

import com.fourat.masar.core.model.TrackPoint

/**
 * Fastest time to cover [targetMeters] anywhere inside a track, the way running apps find a 5 km
 * best effort inside a 12 km run. Two-pointer sweep over cumulative distance and moving time, with
 * the window start interpolated so the result does not depend on where fixes happen to fall.
 */
object BestEfforts {
    /** @param movingMs cumulative moving time for each point (same size as [points]). */
    fun fastest(points: List<TrackPoint>, movingMs: LongArray, targetMeters: Double): Long? {
        require(points.size == movingMs.size)
        if (points.isEmpty() || points.last().distance - points.first().distance < targetMeters) return null
        var best = Long.MAX_VALUE
        var i = 0
        for (j in points.indices) {
            val dj = points[j].distance
            // Advance i while the window starting at i+1 is still long enough.
            while (i + 1 < j && dj - points[i + 1].distance >= targetMeters) i++
            val di = points[i].distance
            if (dj - di < targetMeters) continue
            // Interpolate the exact start point between i and i+1.
            val startDistance = dj - targetMeters
            val ni = (i + 1).coerceAtMost(j)
            val span = points[ni].distance - di
            val f = if (span <= 0) 0.0 else ((startDistance - di) / span).coerceIn(0.0, 1.0)
            val startTime = movingMs[i] + ((movingMs[ni] - movingMs[i]) * f).toLong()
            val t = movingMs[j] - startTime
            if (t in 1 until best) best = t
        }
        return best.takeIf { it != Long.MAX_VALUE }
    }

    /**
     * Rebuilds cumulative moving time. Gaps between segments (pauses) do not count. A long gap
     * inside a segment counts in full when the athlete covered ground during it (a tunnel, a GPS
     * dropout): counting it as zero would credit that distance for free and fake a record. A long
     * gap with almost no ground covered is a stop (auto-pause) and does not count.
     */
    fun movingTimeline(points: List<TrackPoint>): LongArray {
        val out = LongArray(points.size)
        for (k in 1 until points.size) {
            val a = points[k - 1]
            val b = points[k]
            val dt = b.timeMs - a.timeMs
            val counts = when {
                a.segment != b.segment || dt <= 0 -> false
                dt <= SHORT_GAP_MS -> true
                else -> (b.distance - a.distance) / (dt / 1000.0) >= MOVING_ACROSS_GAP
            }
            out[k] = out[k - 1] + if (counts) dt else 0
        }
        return out
    }

    /** Just above [TrackingEngine.MAX_POINT_GAP_MS]: a longer silence is a stop unless ground was covered. */
    private const val SHORT_GAP_MS = 12_000L

    /** m/s: slower than this across a long gap means the athlete was standing. */
    private const val MOVING_ACROSS_GAP = 0.5
}
