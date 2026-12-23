package com.fourat.masar.feature.activities

import com.fourat.masar.core.designsystem.format.Formatters
import com.fourat.masar.core.model.HeartRateSample
import com.fourat.masar.core.model.Split
import com.fourat.masar.core.model.TrackPoint
import com.fourat.masar.core.model.UnitSystem
import kotlin.math.abs

/**
 * How long one split of this workout is. Splits are cut while recording, so a run recorded in
 * kilometres still has kilometre splits after switching the app to miles. A single short split
 * says nothing about the length: then it is the current unit.
 */
internal fun splitLength(splits: List<Split>, units: UnitSystem): Double {
    val longest = splits.maxOfOrNull { it.distance } ?: 0.0
    return when {
        longest >= Formatters.METERS_PER_MILE * 0.98 -> Formatters.METERS_PER_MILE
        longest >= 1_000 * 0.98 && splits.size > 1 -> 1_000.0
        else -> Formatters.splitLength(units)
    }
}

/** Gives each point the heart rate measured nearest to it, up to half a minute away. */
internal fun withHeartRate(track: List<TrackPoint>, samples: List<HeartRateSample>): List<TrackPoint> {
    if (samples.isEmpty()) return track
    var j = 0
    return track.map { p ->
        while (j + 1 < samples.size && abs(samples[j + 1].timeMs - p.timeMs) <= abs(samples[j].timeMs - p.timeMs)) j++
        if (abs(samples[j].timeMs - p.timeMs) < 30_000) p.copy(heartRate = samples[j].bpm) else p
    }
}

/**
 * Waiting at a light leaves a few very slow points, and a pace axis that reaches them flattens the
 * whole run into a line. They are held at a floor just under the slow end of the run itself.
 */
internal fun holdSlowOutliers(speeds: List<Double>): List<Double> {
    if (speeds.size < 20) return speeds
    val floor = speeds.sorted()[speeds.size / 20] * 0.9
    return speeds.map { it.coerceAtLeast(floor) }
}
