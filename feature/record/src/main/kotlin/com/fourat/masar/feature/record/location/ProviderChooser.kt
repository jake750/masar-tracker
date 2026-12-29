package com.fourat.masar.feature.record.location

import com.fourat.masar.core.tracking.KalmanLocationFilter

/**
 * Decides which fixes to pass on when both Google's fused provider and the phone's own GPS are
 * listened to. The fused one is better when it works, but on a phone without (working) Play
 * services, or one that waits for the network, it can stay silent while the GPS chip already has a
 * position. Platform-free, so tests can drive it. All times are on the monotonic clock.
 */
internal class ProviderChooser(private val silenceMs: Long) {
    private var fusedUsableAt: Long? = null
    private var gpsUsableAt: Long? = null
    private var newestFixMs = Long.MIN_VALUE

    /** True until the fused provider delivers a usable fix, and again once it falls silent. */
    fun needsGps(nowMs: Long): Boolean = !isRecent(fusedUsableAt, nowMs)

    /** Whether to pass this fix on. [fixMs] is when it was measured, [nowMs] when it arrived. */
    fun offer(fromFused: Boolean, fixMs: Long, accuracy: Float, nowMs: Long): Boolean {
        val usable = accuracy <= KalmanLocationFilter.MAX_ACCURACY_M && nowMs - fixMs <= silenceMs
        if (fromFused) {
            // A kilometre-wide network position must not talk over a good GPS fix.
            if (usable) fusedUsableAt = nowMs else if (isRecent(gpsUsableAt, nowMs)) return false
        } else {
            if (!needsGps(nowMs)) return false
            if (usable) gpsUsableAt = nowMs
        }
        if (fixMs <= newestFixMs) return false
        newestFixMs = fixMs
        return true
    }

    private fun isRecent(atMs: Long?, nowMs: Long) = atMs != null && nowMs - atMs <= silenceMs

    companion object {
        /** How long the fused provider may be silent before the GPS chip is asked directly. */
        const val FUSED_SILENCE_MS = 6_000L
    }
}
