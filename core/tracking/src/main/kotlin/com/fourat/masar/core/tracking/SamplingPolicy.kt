package com.fourat.masar.core.tracking

import com.fourat.masar.core.model.GpsMode
import com.fourat.masar.core.model.SessionStatus
import com.fourat.masar.core.model.Sport

/**
 * Battery-aware location request settings. GPS is the biggest drain in a tracker, so the interval
 * stretches when precision matters less: while auto-paused, on low battery, or when the user picks
 * the balanced mode. Rides stay at 1 Hz because a cyclist covers 8 m per second.
 */
data class SamplingRequest(val intervalMs: Long, val minIntervalMs: Long, val minDistanceM: Float, val highAccuracy: Boolean)

object SamplingPolicy {
    fun choose(
        sport: Sport,
        mode: GpsMode,
        status: SessionStatus,
        batteryPercent: Int,
        powerSave: Boolean,
        charging: Boolean,
    ): SamplingRequest {
        val lowPower = !charging && (powerSave || batteryPercent in 0..15)
        if (status == SessionStatus.AUTO_PAUSED || status == SessionStatus.PAUSED) {
            // Stay responsive enough to notice the athlete setting off again.
            return SamplingRequest(intervalMs = if (lowPower) 8_000 else 4_000, minIntervalMs = 2_000, minDistanceM = 0f, highAccuracy = true)
        }
        val base = when {
            sport == Sport.RIDE -> 1_000L
            mode == GpsMode.PRECISE -> 1_000L
            sport == Sport.WALK -> 3_000L
            else -> 2_000L
        }
        val interval = if (lowPower) base * 2 else base
        return SamplingRequest(intervalMs = interval, minIntervalMs = 1_000, minDistanceM = 0f, highAccuracy = true)
    }
}
