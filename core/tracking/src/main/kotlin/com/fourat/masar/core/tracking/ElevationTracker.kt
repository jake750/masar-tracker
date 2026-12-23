package com.fourat.masar.core.tracking

import kotlin.math.exp
import kotlin.math.max
import kotlinx.serialization.Serializable

/**
 * GPS altitude wanders by several metres even when standing still, so a naive sum of positive
 * differences grossly overstates climbing. We smooth it, then count a climb or a descent only once
 * the altitude has turned by more than a threshold from its last high or low point. Both the
 * smoothing and the threshold grow with the vertical accuracy the receiver reports: a noisy
 * altitude has to move further before we believe it.
 */
@Serializable
data class ElevationState(
    val smoothed: Double? = null,
    /** The last turning point: the highest altitude of the current climb or the lowest of the current descent. */
    val anchor: Double? = null,
    val gain: Double = 0.0,
    val loss: Double = 0.0,
    /** Direction of the current stretch; null until the altitude has moved by a full threshold. */
    val climbing: Boolean? = null,
)

object ElevationTracker {
    /** Smoothing time constant (s) for a good altitude, and the longest one used for a poor one. */
    const val MIN_TAU_S = 3.5
    const val MAX_TAU_S = 10.0
    const val THRESHOLD = 3.0
    const val MAX_VERTICAL_ACCURACY = 20f

    /** After a gap one new reading may move the smoothed altitude by at most this share. */
    private const val MAX_WEIGHT = 0.6

    /**
     * @param dtSeconds time since the previous altitude, so smoothing does not depend on the sampling rate.
     * @param counting false while auto-paused: the altitude is followed, but its wander is not climbing.
     */
    fun update(
        state: ElevationState,
        altitude: Double?,
        verticalAccuracy: Float? = null,
        dtSeconds: Double = 1.0,
        counting: Boolean = true,
    ): ElevationState {
        if (altitude == null || !altitude.isFinite()) return state
        if (verticalAccuracy != null && verticalAccuracy > MAX_VERTICAL_ACCURACY) return state
        val accuracy = verticalAccuracy?.takeIf { it.isFinite() }?.toDouble() ?: 0.0
        val tau = (accuracy * 1.5).coerceIn(MIN_TAU_S, MAX_TAU_S)
        val weight = (1 - exp(-dtSeconds / tau)).coerceIn(0.0, MAX_WEIGHT)
        val smoothed = state.smoothed?.let { it + weight * (altitude - it) } ?: altitude
        val anchor = state.anchor ?: smoothed
        val next = state.copy(smoothed = smoothed, anchor = anchor)
        if (!counting) return next
        val delta = smoothed - anchor
        val threshold = max(THRESHOLD, accuracy)
        return when {
            // Still going the same way: every new high (or low) counts, so a hill loses no remainder.
            delta > 0 && state.climbing == true -> next.copy(anchor = smoothed, gain = state.gain + delta)
            delta < 0 && state.climbing == false -> next.copy(anchor = smoothed, loss = state.loss - delta)
            delta >= threshold -> next.copy(anchor = smoothed, gain = state.gain + delta, climbing = true)
            delta <= -threshold -> next.copy(anchor = smoothed, loss = state.loss - delta, climbing = false)
            else -> next
        }
    }

    /** A new segment starts somewhere else: the height between the two is not climbing. */
    fun newSegment(state: ElevationState) = state.copy(smoothed = null, anchor = null, climbing = null)
}
