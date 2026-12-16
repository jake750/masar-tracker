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

    /** Rebuilds cumulative moving time: gaps between segments (pauses) do not count. */
    fun movingTimeline(points: List<TrackPoint>): LongArray {
        val out = LongArray(points.size)
        for (k in 1 until points.size) {
            val dt = points[k].timeMs - points[k - 1].timeMs
            val counts = points[k].segment == points[k - 1].segment && dt in 1..30_000
            out[k] = out[k - 1] + if (counts) dt else 0
        }
        return out
    }
}
