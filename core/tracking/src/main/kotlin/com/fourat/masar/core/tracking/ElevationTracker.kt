package com.fourat.masar.core.tracking

import kotlin.math.abs
import kotlinx.serialization.Serializable

/**
 * GPS altitude wanders by several metres even when standing still, so a naive sum of positive
 * differences grossly overstates climbing. We smooth with an exponential moving average, then
 * only count a climb or descent once it moves past a hysteresis threshold from the last anchor.
 */
@Serializable
data class ElevationState(
    val smoothed: Double? = null,
    val anchor: Double? = null,
    val gain: Double = 0.0,
    val loss: Double = 0.0,
)

object ElevationTracker {
    const val ALPHA = 0.25
    const val THRESHOLD = 3.0
    const val MAX_VERTICAL_ACCURACY = 20f

    fun update(state: ElevationState, altitude: Double?, verticalAccuracy: Float? = null): ElevationState {
        if (altitude == null) return state
        if (verticalAccuracy != null && verticalAccuracy > MAX_VERTICAL_ACCURACY) return state
        val smoothed = state.smoothed?.let { it + ALPHA * (altitude - it) } ?: altitude
        val anchor = state.anchor ?: smoothed
        val delta = smoothed - anchor
        return when {
            delta >= THRESHOLD -> state.copy(smoothed = smoothed, anchor = smoothed, gain = state.gain + delta)
            delta <= -THRESHOLD -> state.copy(smoothed = smoothed, anchor = smoothed, loss = state.loss + abs(delta))
            else -> state.copy(smoothed = smoothed, anchor = anchor)
        }
    }
}
