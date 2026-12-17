package com.fourat.masar.core.tracking

import com.fourat.masar.core.model.LatLng
import com.fourat.masar.core.model.LiveSession
import com.fourat.masar.core.model.LocationSample
import com.fourat.masar.core.model.SessionStatus
import com.fourat.masar.core.model.Split
import com.fourat.masar.core.model.Sport
import com.fourat.masar.core.model.TrackPoint
import kotlin.math.max
import kotlin.math.min
import kotlinx.serialization.Serializable

/**
 * Everything needed to resume a session after the process is killed. It is small (no track
 * points: those are already in the database) and is checkpointed every few seconds.
 */
@Serializable
data class EngineState(
    val sport: Sport,
    val autoPause: Boolean,
    val startTimeMs: Long,
    val status: SessionStatus = SessionStatus.ACQUIRING,
    val movingAccumMs: Long = 0,
    /** When the current moving stretch began; null while paused. */
    val movingSinceMs: Long? = null,
    val distance: Double = 0.0,
    val maxSpeed: Double = 0.0,
    val currentSpeed: Double = 0.0,
    val lastCommitted: TrackPoint? = null,
    val lastAccuracy: Float? = null,
    val segment: Int = 0,
    val elevation: ElevationState = ElevationState(),
    val splitState: SplitState,
    /** First time the speed fell below the auto-pause threshold, if it is still below. */
    val slowSinceMs: Long? = null,
    val fastSamples: Int = 0,
    val heartRate: Int? = null,
    /** When [heartRate] was measured; a reading older than [TrackingEngine.SENSOR_STALE_MS] is not shown or stamped. */
    val heartRateAtMs: Long? = null,
    val hrSum: Long = 0,
    val hrCount: Int = 0,
    val hrMax: Int? = null,
    val cadence: Int? = null,
    val cadenceAtMs: Long? = null,
    val cadenceSum: Long = 0,
    val cadenceCount: Int = 0,
    val pointCount: Int = 0,
    /**
     * Set after process death to the last moment the session is known to have been alive. The first
     * fix after it bridges the outage: a short, plausible gap is counted as if nothing happened; a
     * long or implausible one starts a new segment and adds neither distance nor moving time.
     */
    val bridgeFromMs: Long? = null,
)

/** What a sample did to the session, so the service can persist and announce it. */
data class EngineUpdate(
    val committed: TrackPoint? = null,
    val newSplit: Split? = null,
    val statusChanged: SessionStatus? = null,
    val rejected: KalmanLocationFilter.RejectReason? = null,
)

data class FinishedTrack(
    val state: EngineState,
    val endTimeMs: Long,
    val movingTimeMs: Long,
    val splits: List<Split>,
)

/**
 * Pure, deterministic tracking core. The Android service feeds it location fixes, heart rate and
 * user commands; it owns the maths (filtering, distance, moving time, auto-pause, elevation,
 * splits) and never touches the clock or the platform itself, which is what makes it unit-testable.
 */
class TrackingEngine private constructor(initial: EngineState) {

    var state: EngineState = initial
        private set

    private val filter = KalmanLocationFilter(initial.sport.accelerationNoise, initial.sport.maxPlausibleSpeed)

    companion object {
        /** Commit a point once it is Sport.minStep metres from the previous one, or this much time (ms) has passed, so slow walking still draws a line. */
        const val MAX_POINT_GAP_MS = 10_000L

        /** Fixes needed above the resume speed before an auto-pause ends. */
        const val RESUME_SAMPLES = 2

        /** Smoothing for the displayed speed / pace (EMA weight of the newest fix). */
        const val SPEED_ALPHA = 0.35

        /** Heart rate and cadence older than this are treated as unknown. */
        const val SENSOR_STALE_MS = 10_000L

        /** Longest outage (process death) still bridged as continuous movement. */
        const val MAX_BRIDGE_MS = 60_000L

        fun start(sport: Sport, startTimeMs: Long, autoPause: Boolean, splitLength: Double): TrackingEngine =
            TrackingEngine(EngineState(sport = sport, autoPause = autoPause, startTimeMs = startTimeMs, splitState = SplitState(splitLength)))

        /**
         * Rebuilds an engine after process death from a checkpoint taken at [checkpointMs]. The moving
         * stretch is closed at the checkpoint, so the outage itself is never counted unless the next
         * fix shows it was short and plausible (see [EngineState.bridgeFromMs]). The Kalman filter is
         * re-seeded by that fix.
         */
        fun restore(state: EngineState, checkpointMs: Long): TrackingEngine {
            val alive = max(checkpointMs, state.lastCommitted?.timeMs ?: checkpointMs)
            val accum = state.movingAccumMs + (state.movingSinceMs?.let { max(0, alive - it) } ?: 0)
            val bridging = state.status == SessionStatus.RECORDING || state.status == SessionStatus.AUTO_PAUSED
            return TrackingEngine(
                state.copy(
                    movingAccumMs = accum,
                    movingSinceMs = null,
                    bridgeFromMs = if (bridging) alive else null,
                    slowSinceMs = null,
                    fastSamples = 0,
                    heartRate = null,
                    heartRateAtMs = null,
                    cadence = null,
                    cadenceAtMs = null,
                ),
            )
        }
    }

    val sport: Sport get() = state.sport

    fun movingTime(nowMs: Long): Long =
        state.movingAccumMs + (state.movingSinceMs?.let { max(0, nowMs - it) } ?: 0)

    private fun EngineState.freshHeartRate(nowMs: Long): Int? =
        heartRate?.takeIf { heartRateAtMs != null && nowMs - heartRateAtMs in 0..SENSOR_STALE_MS }

    private fun EngineState.freshCadence(nowMs: Long): Int? =
        cadence?.takeIf { cadenceAtMs != null && nowMs - cadenceAtMs in 0..SENSOR_STALE_MS }

    fun onLocation(sample: LocationSample): EngineUpdate {
        val s = state
        if (s.status == SessionStatus.PAUSED || s.status == SessionStatus.FINISHED) return EngineUpdate()
        // After a restore the filter starts empty, so the engine itself refuses fixes from the past:
        // a stale batched fix (or a clock that went backwards) would otherwise rewind time and distance.
        val lastTime = s.bridgeFromMs ?: s.lastCommitted?.timeMs ?: s.movingSinceMs
        if (lastTime != null && sample.timeMs <= lastTime) {
            return EngineUpdate(rejected = KalmanLocationFilter.RejectReason.OUT_OF_ORDER)
        }

        val result = filter.process(sample.timeMs, sample.latitude, sample.longitude, sample.accuracy, sample.speed)
        if (result is KalmanLocationFilter.Result.Rejected) {
            state = s.copy(lastAccuracy = sample.accuracy)
            return EngineUpdate(rejected = result.reason)
        }
        result as KalmanLocationFilter.Result.Accepted
        // Doppler speed from the GNSS chip is far less noisy than differentiated positions; prefer it.
        // A re-seeded filter has no velocity yet, so without Doppler the previous estimate stands.
        val rawSpeed = sample.speed?.toDouble()?.takeIf { it >= 0 }
            ?: if (result.reseeded) s.currentSpeed else result.speed
        val speed = if (s.status == SessionStatus.ACQUIRING) rawSpeed else s.currentSpeed + SPEED_ALPHA * (rawSpeed - s.currentSpeed)
        var next = s.copy(lastAccuracy = sample.accuracy, currentSpeed = speed)
        var statusChange: SessionStatus? = null

        // First fix after process death: decide whether the outage was continuous movement.
        s.bridgeFromMs?.let { from ->
            val last = s.lastCommitted
            val step = last?.let { Geo.distance(it.latitude, it.longitude, result.latitude, result.longitude) } ?: 0.0
            val gapMs = sample.timeMs - (last?.timeMs ?: from)
            val plausible = gapMs > 0 && step / (gapMs / 1000.0) <= s.sport.maxPlausibleSpeed
            val bridged = sample.timeMs - from <= MAX_BRIDGE_MS && plausible
            next = if (bridged) {
                next.copy(bridgeFromMs = null, movingSinceMs = if (next.status == SessionStatus.RECORDING) from else null)
            } else {
                next.copy(
                    bridgeFromMs = null,
                    segment = next.segment + 1,
                    movingSinceMs = if (next.status == SessionStatus.RECORDING) sample.timeMs else null,
                )
            }
        }

        // First good fix: the clock starts now.
        if (next.status == SessionStatus.ACQUIRING) {
            next = next.copy(status = SessionStatus.RECORDING, movingSinceMs = sample.timeMs)
            statusChange = SessionStatus.RECORDING
        }

        // Auto-pause with hysteresis. Moving time stops retroactively at the moment speed first fell.
        if (next.autoPause) {
            val sp = next.sport
            when (next.status) {
                SessionStatus.RECORDING -> {
                    if (rawSpeed < sp.autoPauseSpeed) {
                        val slowSince = next.slowSinceMs ?: sample.timeMs
                        next = next.copy(slowSinceMs = slowSince)
                        if (sample.timeMs - slowSince >= sp.autoPauseDelayMs) {
                            next = next.copy(
                                status = SessionStatus.AUTO_PAUSED,
                                movingAccumMs = next.movingAccumMs + max(0, slowSince - (next.movingSinceMs ?: slowSince)),
                                movingSinceMs = null,
                                slowSinceMs = null,
                                fastSamples = 0,
                            )
                            statusChange = SessionStatus.AUTO_PAUSED
                        }
                    } else {
                        next = next.copy(slowSinceMs = null)
                    }
                }
                SessionStatus.AUTO_PAUSED -> {
                    val fast = if (rawSpeed > sp.autoResumeSpeed) next.fastSamples + 1 else 0
                    next = next.copy(fastSamples = fast)
                    if (fast >= RESUME_SAMPLES) {
                        next = next.copy(status = SessionStatus.RECORDING, movingSinceMs = sample.timeMs, fastSamples = 0)
                        statusChange = SessionStatus.RECORDING
                    }
                }
                else -> Unit
            }
        }

        val elevation = ElevationTracker.update(next.elevation, sample.altitude, sample.verticalAccuracy)
        next = next.copy(elevation = elevation)

        // Decide whether this fix becomes a track point.
        val last = next.lastCommitted
        val moving = next.status == SessionStatus.RECORDING
        var committed: TrackPoint? = null
        var newSplit: Split? = null
        if (last == null) {
            committed = point(sample, result, next, distance = next.distance)
        } else if (moving) {
            val step = Geo.distance(last.latitude, last.longitude, result.latitude, result.longitude)
            val gapMs = sample.timeMs - last.timeMs
            val sameSegment = last.segment == next.segment
            // Noisier fixes need longer steps, or their zig-zag is counted as distance.
            val minStep = max(next.sport.minStep, sample.accuracy * 0.75)
            // Standing still with auto-pause off: the fix cloud wanders a few metres. Neither the
            // forced time-based commit nor a step just over minStep may turn that into distance.
            val stationary = speed < next.sport.autoPauseSpeed && step < 2 * minStep
            val due = step >= minStep || (gapMs >= MAX_POINT_GAP_MS && !stationary)
            if (!sameSegment || result.reseeded || (due && !stationary)) {
                val plausible = gapMs > 0 && step / (gapMs / 1000.0) <= next.sport.maxPlausibleSpeed
                val add = when {
                    !sameSegment -> 0.0 // a manual pause or a long outage: ground covered meanwhile does not count
                    // The filter gave up on its track and jumped here (multipath, a sustained bad
                    // run of fixes). Only a physically possible jump counts in full; otherwise the
                    // athlete is assumed to have kept their pace across the gap.
                    result.reseeded -> if (plausible) step else min(step, s.currentSpeed * gapMs / 1000.0)
                    else -> step
                }
                val distance = next.distance + add
                committed = point(sample, result, next, distance)
                next = next.copy(distance = distance)
            }
        }
        if (committed != null) {
            val moved = movingTimeOf(next, sample.timeMs)
            val before = next.splitState.splits.size
            val split = SplitTracker.update(next.splitState, next.distance, moved, elevation.smoothed, next.freshHeartRate(sample.timeMs))
            if (split.splits.size > before) newSplit = split.splits.last()
            next = next.copy(
                splitState = split,
                lastCommitted = committed,
                pointCount = next.pointCount + 1,
                maxSpeed = if (moving) max(next.maxSpeed, speed) else next.maxSpeed,
            )
        }
        state = next
        return EngineUpdate(committed = committed, newSplit = newSplit, statusChanged = statusChange)
    }

    /** A heart-rate reading taken at [nowMs]; it only counts towards the averages while recording. */
    fun onHeartRate(bpm: Int, nowMs: Long) {
        if (bpm !in 30..240) return
        val s = state
        state = if (s.status == SessionStatus.RECORDING) {
            s.copy(heartRate = bpm, heartRateAtMs = nowMs, hrSum = s.hrSum + bpm, hrCount = s.hrCount + 1, hrMax = max(s.hrMax ?: 0, bpm))
        } else {
            s.copy(heartRate = bpm, heartRateAtMs = nowMs)
        }
    }

    /** Steps per minute measured at [nowMs]; only counted towards the average while moving. */
    fun onCadence(spm: Int, nowMs: Long) {
        if (spm !in 0..260) return
        val s = state
        state = if (s.status == SessionStatus.RECORDING && spm > 0) {
            s.copy(cadence = spm, cadenceAtMs = nowMs, cadenceSum = s.cadenceSum + spm, cadenceCount = s.cadenceCount + 1)
        } else {
            s.copy(cadence = spm, cadenceAtMs = nowMs)
        }
    }

    fun pause(nowMs: Long): Boolean {
        val s = state
        if (s.status != SessionStatus.RECORDING && s.status != SessionStatus.AUTO_PAUSED && s.status != SessionStatus.ACQUIRING) return false
        state = s.copy(
            status = SessionStatus.PAUSED,
            movingAccumMs = movingTime(nowMs),
            movingSinceMs = null,
            slowSinceMs = null,
            fastSamples = 0,
        )
        return true
    }

    fun resume(nowMs: Long): Boolean {
        val s = state
        if (s.status != SessionStatus.PAUSED) return false
        // A new segment: the gap walked while paused is not counted.
        state = s.copy(
            status = if (s.lastCommitted == null) SessionStatus.ACQUIRING else SessionStatus.RECORDING,
            movingSinceMs = if (s.lastCommitted == null) null else nowMs,
            segment = s.segment + 1,
        )
        filter.reset()
        return true
    }

    fun finish(nowMs: Long): FinishedTrack {
        val moving = movingTime(nowMs)
        val s = state.copy(
            status = SessionStatus.FINISHED,
            movingAccumMs = moving,
            movingSinceMs = null,
        )
        state = s
        val splitState = SplitTracker.update(s.splitState, s.distance, moving, s.elevation.smoothed, null)
        return FinishedTrack(s, nowMs, moving, SplitTracker.finish(splitState, s.elevation.smoothed))
    }

    fun snapshot(nowMs: Long, simulated: Boolean = false): LiveSession {
        val s = state
        return LiveSession(
            status = s.status,
            sport = s.sport,
            startTimeMs = s.startTimeMs,
            movingTimeMs = movingTime(nowMs),
            elapsedMs = max(0, nowMs - s.startTimeMs),
            distanceMeters = s.distance,
            currentSpeed = if (s.status == SessionStatus.RECORDING) s.currentSpeed else 0.0,
            elevationGain = s.elevation.gain,
            altitude = s.elevation.smoothed,
            heartRate = s.freshHeartRate(nowMs),
            cadence = s.freshCadence(nowMs)?.takeIf { s.status == SessionStatus.RECORDING },
            gpsAccuracy = s.lastAccuracy,
            splits = s.splitState.splits,
            lastPoint = s.lastCommitted?.let { LatLng(it.latitude, it.longitude) },
            simulated = simulated,
        )
    }

    private fun movingTimeOf(s: EngineState, nowMs: Long): Long =
        s.movingAccumMs + (s.movingSinceMs?.let { max(0, nowMs - it) } ?: 0)

    private fun point(
        sample: LocationSample,
        result: KalmanLocationFilter.Result.Accepted,
        s: EngineState,
        distance: Double,
    ) = TrackPoint(
        timeMs = sample.timeMs,
        latitude = result.latitude,
        longitude = result.longitude,
        altitude = s.elevation.smoothed ?: sample.altitude,
        distance = distance,
        speed = s.currentSpeed,
        heartRate = s.freshHeartRate(sample.timeMs),
        segment = s.segment,
    )
}
