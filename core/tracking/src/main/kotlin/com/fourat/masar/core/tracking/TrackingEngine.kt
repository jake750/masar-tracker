package com.fourat.masar.core.tracking

import com.fourat.masar.core.model.LatLng
import com.fourat.masar.core.model.LiveSession
import com.fourat.masar.core.model.LocationSample
import com.fourat.masar.core.model.SessionStatus
import com.fourat.masar.core.model.Split
import com.fourat.masar.core.model.Sport
import com.fourat.masar.core.model.TrackPoint
import kotlin.math.exp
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
    /** When [currentSpeed] was measured, i.e. the time of the newest accepted fix. */
    val speedAtMs: Long? = null,
    /** When [lastAccuracy] was reported, by an accepted fix or a refused one. */
    val accuracyAtMs: Long? = null,
    /** While auto-paused: the moment moving time stopped. */
    val autoPausedAtMs: Long? = null,
    /** While auto-paused: when the current run of fast fixes set off, if there is one. */
    val fastSinceMs: Long? = null,
    /**
     * Ground covered since the last track point according to Doppler speed, plus or minus what earlier steps
     * left unused or took too much; null when it was not measured all the way.
     */
    val dopplerMeters: Double? = 0.0,
    /**
     * Part of the moving time that passed before the first fix. The clock runs from the tap on
     * Start, but nothing was measured yet, so pace and splits leave this time out.
     */
    val waitedMs: Long = 0,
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

        /** Smoothing time constant for the displayed speed / pace. In seconds, so the lag is the same at every sampling rate. */
        const val SPEED_TAU_S = 2.3

        /** No fix for this long means the signal is lost. Longer than the batches the chip may hold back (15 s). */
        const val GPS_LOST_MS = 20_000L

        /** Up to this gap the athlete is taken to have set off halfway between the last slow fix and the first fast one. */
        const val MAX_SET_OFF_GAP_MS = 20_000L

        /**
         * Position noise zig-zags across the true line and lengthens every short step, by up to a
         * tenth when walking. A step may not be longer than what Doppler speed says was covered,
         * plus this margin. The difference is carried over to the next steps, because the filter cuts
         * a corner and makes up for it in the next step...
         */
        const val DOPPLER_MARGIN = 1.03

        /** ...but is never cut below this share: some receivers report too low a speed at walking pace. */
        const val MIN_STEP_SHARE = 0.88

        /** Heart rate and cadence older than this are treated as unknown. */
        const val SENSOR_STALE_MS = 10_000L

        /** Longest outage (process death) still bridged as continuous movement. */
        const val MAX_BRIDGE_MS = 60_000L

        fun start(sport: Sport, startTimeMs: Long, autoPause: Boolean, splitLength: Double): TrackingEngine =
            TrackingEngine(
                // The clock runs from here, with or without a position: a first fix can take minutes.
                EngineState(sport = sport, autoPause = autoPause, startTimeMs = startTimeMs, movingSinceMs = startTimeMs, splitState = SplitState(splitLength)),
            )

        /**
         * Rebuilds an engine after process death from a checkpoint taken at [checkpointMs]. The moving
         * stretch is closed at the checkpoint, so the outage itself is never counted unless the next
         * fix shows it was short and plausible (see [EngineState.bridgeFromMs]). The Kalman filter is
         * re-seeded by that fix. The clock goes on from [nowMs], without waiting for it: the fix may
         * take minutes. Fixes from before [nowMs] are refused: Android may first hand over an old one,
         * which put minutes on the clock that nobody ran.
         */
        fun restore(state: EngineState, checkpointMs: Long, nowMs: Long? = null): TrackingEngine {
            val alive = max(checkpointMs, state.lastCommitted?.timeMs ?: checkpointMs)
            val accum = state.movingAccumMs + (state.movingSinceMs?.let { max(0, alive - it) } ?: 0)
            val bridging = state.status == SessionStatus.RECORDING || state.status == SessionStatus.AUTO_PAUSED
            return TrackingEngine(
                state.copy(
                    movingAccumMs = accum,
                    movingSinceMs = when (state.status) {
                        SessionStatus.ACQUIRING -> max(nowMs ?: alive, alive)
                        SessionStatus.RECORDING -> nowMs?.let { max(it, alive) }
                        else -> null
                    },
                    bridgeFromMs = if (bridging) alive else null,
                    slowSinceMs = null,
                    fastSamples = 0,
                    fastSinceMs = null,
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
        val lastTime = s.bridgeFromMs ?: s.lastCommitted?.timeMs
        // The provider may first hand over a cached fix from before Start or Resume.
        val notBefore = max(s.startTimeMs, s.movingSinceMs ?: s.startTimeMs)
        if (sample.timeMs < notBefore || (lastTime != null && sample.timeMs <= lastTime)) {
            return EngineUpdate(rejected = KalmanLocationFilter.RejectReason.OUT_OF_ORDER)
        }

        val result = filter.process(sample.timeMs, sample.latitude, sample.longitude, sample.accuracy, sample.speed)
        if (result is KalmanLocationFilter.Result.Rejected) {
            if (result.reason != KalmanLocationFilter.RejectReason.INVALID) state = s.copy(lastAccuracy = sample.accuracy, accuracyAtMs = sample.timeMs)
            return EngineUpdate(rejected = result.reason)
        }
        result as KalmanLocationFilter.Result.Accepted
        val last = s.lastCommitted
        val step = last?.let { Geo.distance(it.latitude, it.longitude, result.latitude, result.longitude) } ?: 0.0
        // Doppler speed from the GNSS chip is far less noisy than differentiated positions; prefer it,
        // unless it is impossible for the sport.
        val doppler = sample.speed?.toDouble()?.takeIf { it >= 0 && it <= s.sport.maxPlausibleSpeed }
        // Noisier fixes need longer steps, or their zig-zag is counted as distance. Without Doppler
        // nothing else tells wandering fixes from walking, so the step must clearly beat the noise.
        val minStep = max(s.sport.minStep, sample.accuracy * if (doppler != null) 0.75 else 2.0)
        val rawSpeed = doppler ?: positionSpeed(s, result, step, sample.timeMs)
        val sinceFix = s.speedAtMs?.let { (sample.timeMs - it) / 1000.0 }
        val speed = if (s.status == SessionStatus.ACQUIRING || sinceFix == null) {
            rawSpeed
        } else {
            s.currentSpeed + (1 - exp(-sinceFix / SPEED_TAU_S)) * (rawSpeed - s.currentSpeed)
        }
        // Only on foot: a bike's steps are too long for noise to matter, and cutting them loses real ground.
        val measured = s.sport != Sport.RIDE && doppler != null && doppler >= s.sport.autoPauseSpeed &&
            sinceFix != null && sinceFix * 1000 <= MAX_POINT_GAP_MS
        val dopplerMeters = if (measured) s.dopplerMeters?.plus(doppler * sinceFix) else null
        var next = s.copy(
            lastAccuracy = sample.accuracy,
            accuracyAtMs = sample.timeMs,
            currentSpeed = speed,
            speedAtMs = sample.timeMs,
            dopplerMeters = dopplerMeters,
        )
        var statusChange: SessionStatus? = null

        // First fix after process death: decide whether the outage was continuous movement.
        s.bridgeFromMs?.let { from ->
            val gapMs = sample.timeMs - (last?.timeMs ?: from)
            val plausible = gapMs > 0 && step / (gapMs / 1000.0) <= s.sport.maxPlausibleSpeed
            val bridged = sample.timeMs - from <= MAX_BRIDGE_MS && plausible
            next = if (bridged) {
                next.copy(bridgeFromMs = null, movingSinceMs = if (next.status == SessionStatus.RECORDING) from else null)
            } else {
                next.copy(
                    bridgeFromMs = null,
                    segment = next.segment + 1,
                    elevation = ElevationTracker.newSegment(next.elevation),
                    movingSinceMs = if (next.status == SessionStatus.RECORDING) next.movingSinceMs ?: sample.timeMs else null,
                    // The set-off is searched for from here on, never back inside the outage.
                    autoPausedAtMs = if (next.status == SessionStatus.AUTO_PAUSED) sample.timeMs else null,
                )
            }
        }

        // First good fix: distance starts now. The clock has been running since Start.
        if (next.status == SessionStatus.ACQUIRING) {
            next = next.copy(
                status = SessionStatus.RECORDING,
                movingSinceMs = next.movingSinceMs ?: sample.timeMs,
                waitedMs = movingTimeOf(next, sample.timeMs),
            )
            statusChange = SessionStatus.RECORDING
        }

        // Auto-pause with hysteresis. Moving time stops retroactively at the moment speed first fell,
        // and starts again retroactively at the moment the athlete set off.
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
                                fastSinceMs = null,
                                autoPausedAtMs = slowSince,
                            )
                            statusChange = SessionStatus.AUTO_PAUSED
                        }
                    } else {
                        next = next.copy(slowSinceMs = null)
                    }
                }
                SessionStatus.AUTO_PAUSED -> {
                    // Without Doppler, noise alone looks fast: the athlete must also have left the spot.
                    val isFast = rawSpeed > sp.autoResumeSpeed && (doppler != null || step >= minStep)
                    val fast = if (isFast) next.fastSamples + 1 else 0
                    val fastSince = if (isFast) next.fastSinceMs ?: setOffTime(s.speedAtMs, sample.timeMs, step, rawSpeed) else null
                    // Slower than the resume speed (a steep climb), but clearly under way.
                    val leftSlowly = rawSpeed >= sp.autoPauseSpeed && step >= 2 * minStep
                    next = next.copy(fastSamples = fast, fastSinceMs = fastSince)
                    if (fast >= RESUME_SAMPLES || leftSlowly) {
                        val setOff = fastSince ?: (sample.timeMs - (step / rawSpeed * 1000).toLong())
                        next = next.copy(
                            status = SessionStatus.RECORDING,
                            movingSinceMs = max(setOff, next.autoPausedAtMs ?: setOff),
                            fastSamples = 0,
                            fastSinceMs = null,
                            autoPausedAtMs = null,
                        )
                        statusChange = SessionStatus.RECORDING
                    }
                }
                else -> Unit
            }
        }

        val moving = next.status == SessionStatus.RECORDING
        val elevation = ElevationTracker.update(next.elevation, sample.altitude, sample.verticalAccuracy, sinceFix ?: 1.0, counting = moving)
        next = next.copy(elevation = elevation)

        // Decide whether this fix becomes a track point.
        var committed: TrackPoint? = null
        var newSplit: Split? = null
        if (last == null) {
            committed = point(sample, result, next, distance = next.distance)
        } else if (moving) {
            val gapMs = sample.timeMs - last.timeMs
            val sameSegment = last.segment == next.segment
            // Standing still with auto-pause off: the fix cloud wanders a few metres. Neither the
            // forced time-based commit nor a step just over minStep may turn that into distance.
            val stationary = if (doppler != null) speed < next.sport.autoPauseSpeed && step < 2 * minStep else step < minStep
            val due = step >= minStep || (gapMs >= MAX_POINT_GAP_MS && !stationary)
            if (!sameSegment || result.reseeded || (due && !stationary)) {
                val plausible = gapMs > 0 && step / (gapMs / 1000.0) <= next.sport.maxPlausibleSpeed
                val add = when {
                    !sameSegment -> 0.0 // a manual pause or a long outage: ground covered meanwhile does not count
                    // Only a physically possible step counts in full. An impossible one is the filter
                    // correcting itself (a poor first fix, a run of multipath): there the athlete is
                    // assumed to have kept their pace across the gap.
                    plausible -> withoutZigZag(step, dopplerMeters)
                    else -> min(step, s.currentSpeed * gapMs / 1000.0)
                }
                val distance = next.distance + add
                committed = point(sample, result, next, distance)
                next = next.copy(distance = distance)
            }
        }
        if (committed != null) {
            val moved = movingTimeOf(next, sample.timeMs) - next.waitedMs
            val before = next.splitState.splits.size
            val split = SplitTracker.update(next.splitState, next.distance, moved, elevation.smoothed, next.freshHeartRate(sample.timeMs))
            if (split.splits.size > before) newSplit = split.splits.last()
            next = next.copy(
                splitState = split,
                lastCommitted = committed,
                dopplerMeters = dopplerMeters?.let { (it - (next.distance - s.distance)).coerceIn(-2 * minStep, 2 * minStep) } ?: 0.0,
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
            fastSinceMs = null,
            autoPausedAtMs = null,
        )
        return true
    }

    fun resume(nowMs: Long): Boolean {
        val s = state
        if (s.status != SessionStatus.PAUSED) return false
        // A new segment: the gap walked while paused is not counted.
        state = s.copy(
            status = if (s.lastCommitted == null) SessionStatus.ACQUIRING else SessionStatus.RECORDING,
            movingSinceMs = nowMs,
            segment = s.segment + 1,
            elevation = ElevationTracker.newSegment(s.elevation),
        )
        filter.reset()
        return true
    }

    /**
     * Applies the auto-pause setting to the running session. Turning it off during an auto-pause
     * starts the clock again at [nowMs]. Returns true when that changed the status.
     */
    fun setAutoPause(enabled: Boolean, nowMs: Long): Boolean {
        val s = state
        if (s.autoPause == enabled) return false
        val resumes = !enabled && s.status == SessionStatus.AUTO_PAUSED
        state = s.copy(
            autoPause = enabled,
            status = if (resumes) SessionStatus.RECORDING else s.status,
            movingSinceMs = if (resumes) nowMs else s.movingSinceMs,
            slowSinceMs = null,
            fastSamples = 0,
            fastSinceMs = null,
            autoPausedAtMs = null,
        )
        return resumes
    }

    fun finish(nowMs: Long): FinishedTrack {
        val moving = movingTime(nowMs)
        val s = state.copy(
            status = SessionStatus.FINISHED,
            movingAccumMs = moving,
            movingSinceMs = null,
            // Finished without a single fix: all of it was waiting.
            waitedMs = if (state.lastCommitted == null) moving else state.waitedMs,
        )
        state = s
        val altitude = s.elevation.smoothed ?: s.lastCommitted?.altitude
        val splitState = SplitTracker.update(s.splitState, s.distance, moving - s.waitedMs, altitude, null)
        return FinishedTrack(s, nowMs, moving, SplitTracker.finish(splitState, altitude))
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
            currentSpeed = if (s.status == SessionStatus.RECORDING && isFresh(s.speedAtMs, nowMs)) s.currentSpeed else 0.0,
            elevationGain = s.elevation.gain,
            altitude = s.elevation.smoothed,
            heartRate = s.freshHeartRate(nowMs),
            cadence = s.freshCadence(nowMs)?.takeIf { s.status == SessionStatus.RECORDING },
            gpsAccuracy = s.lastAccuracy.takeIf { isFresh(s.accuracyAtMs, nowMs) },
            splits = s.splitState.splits,
            lastPoint = s.lastCommitted?.let { LatLng(it.latitude, it.longitude) },
            simulated = simulated,
            waitedMs = if (s.lastCommitted == null) movingTime(nowMs) else s.waitedMs,
        )
    }

    /** After [GPS_LOST_MS] without a fix, the last speed and accuracy say nothing about now. */
    private fun isFresh(atMs: Long?, nowMs: Long) = atMs != null && nowMs - atMs <= GPS_LOST_MS

    /**
     * Speed from positions, for fixes without Doppler. The filter's own estimate is noisy enough to
     * look like walking while standing; once no point was committed for a while, the net speed since
     * the last one is the better witness. A re-seeded filter has no velocity yet: the previous
     * estimate stands.
     */
    private fun positionSpeed(s: EngineState, result: KalmanLocationFilter.Result.Accepted, step: Double, timeMs: Long): Double {
        val filtered = if (result.reseeded) s.currentSpeed else result.speed
        val gapMs = timeMs - (s.lastCommitted?.timeMs ?: timeMs)
        return if (s.status == SessionStatus.RECORDING && gapMs >= MAX_POINT_GAP_MS) min(filtered, step / (gapMs / 1000.0)) else filtered
    }

    private fun withoutZigZag(step: Double, dopplerMeters: Double?): Double =
        if (dopplerMeters == null) step else min(step, max(dopplerMeters * DOPPLER_MARGIN, step * MIN_STEP_SHARE))

    /** When an auto-paused athlete set off, seen from the first fast fix at [fastMs]. */
    private fun setOffTime(lastSlowMs: Long?, fastMs: Long, step: Double, speed: Double): Long {
        val gap = fastMs - (lastSlowMs ?: return fastMs)
        // After a long silence the ground covered says more than the middle of the gap.
        return if (gap <= MAX_SET_OFF_GAP_MS) fastMs - gap / 2 else fastMs - min(gap, (step / speed * 1000).toLong())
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
