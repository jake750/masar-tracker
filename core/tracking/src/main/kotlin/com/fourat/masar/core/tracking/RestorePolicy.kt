package com.fourat.masar.core.tracking

import com.fourat.masar.core.model.SessionStatus

/**
 * What the recorder does with a checkpoint it finds when it starts (after a crash, a reboot or a
 * process kill). A recent, unfinished session continues; anything else is saved as it was at the
 * checkpoint, or dropped when there is nothing worth keeping. Nothing is ever dropped silently
 * just because the user tapped Start again.
 */
object RestorePolicy {
    /** A session silent for longer than this is over: resuming it would bridge hours of nothing. */
    const val STALE_AFTER_MS = 2 * 60 * 60 * 1000L

    /** The network may set the clock back a little while the process is dead; that is not a checkpoint from the future. */
    const val CLOCK_TOLERANCE_MS = 2 * 60 * 1000L

    /** Shorter interrupted sessions are noise (a mis-tap, a test), not workouts. */
    const val MIN_KEEP_METERS = 100.0

    fun shouldResume(status: SessionStatus, checkpointMs: Long, nowMs: Long): Boolean =
        status != SessionStatus.FINISHED && status != SessionStatus.IDLE && nowMs - checkpointMs in -CLOCK_TOLERANCE_MS..STALE_AFTER_MS

    fun worthKeeping(pointCount: Int, distanceMeters: Double): Boolean =
        pointCount >= 2 && distanceMeters >= MIN_KEEP_METERS
}
