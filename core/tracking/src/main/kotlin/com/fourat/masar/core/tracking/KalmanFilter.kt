package com.fourat.masar.core.tracking

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Constant-velocity Kalman filter on one axis. State is (position, velocity) in metres and m/s.
 * Two of these (east and north) smooth a GPS track; they are independent because GPS noise is
 * close to isotropic and it keeps the maths readable and cheap.
 */
internal class AxisKalman(position: Double, variance: Double) {
    var p = position; private set
    var v = 0.0; private set

    // Covariance matrix [[pp, pv], [pv, vv]]
    private var pp = variance
    private var pv = 0.0
    private var vv = 25.0 // we do not know the starting velocity: ±5 m/s

    fun predict(dt: Double, accelNoise: Double) {
        if (dt <= 0) return
        p += v * dt
        val q = accelNoise * accelNoise
        val dt2 = dt * dt
        val dt3 = dt2 * dt
        val dt4 = dt3 * dt
        // P = F P Fᵀ + Q, F = [[1, dt], [0, 1]]
        val npp = pp + 2 * dt * pv + dt2 * vv + q * dt4 / 4
        val npv = pv + dt * vv + q * dt3 / 2
        val nvv = vv + q * dt2
        pp = npp; pv = npv; vv = nvv
    }

    /** Innovation variance for a measurement with variance [r]. */
    fun innovationVariance(r: Double) = pp + r

    fun update(z: Double, r: Double) {
        val s = pp + r
        val kp = pp / s
        val kv = pv / s
        val y = z - p
        p += kp * y
        v += kv * y
        // P = (I - K H) P
        val npp = (1 - kp) * pp
        val npv = (1 - kp) * pv
        val nvv = vv - kv * pv
        pp = npp; pv = npv; vv = max(nvv, 1e-6)
    }

    /** Velocity observation (H = [0, 1]) with variance [r], e.g. from GNSS Doppler speed. */
    fun updateVelocity(z: Double, r: Double) {
        val s = vv + r
        val kp = pv / s
        val kv = vv / s
        val y = z - v
        p += kp * y
        v += kv * y
        val npp = pp - kp * pv
        val npv = pv * (1 - kv)
        val nvv = vv * (1 - kv)
        pp = max(npp, 1e-6); pv = npv; vv = max(nvv, 1e-6)
    }
}

/**
 * 2-D GPS smoother with an outlier gate.
 *
 * Every fix is first predicted forward; the squared Mahalanobis distance of the innovation tells
 * us how surprising the fix is given its own reported accuracy. A fix that is both surprising
 * (beyond the 99.9% χ² bound for 2 degrees of freedom) and implies a physically impossible speed
 * for the sport is rejected as a jump. Several rejections in a row mean the filter, not the GPS,
 * is wrong (we came out of a tunnel), so it re-seeds on the new fix.
 */
class KalmanLocationFilter(
    private val accelerationNoise: Double,
    private val maxPlausibleSpeed: Double,
    private val maxAccuracy: Float = MAX_ACCURACY_M,
) {
    private var projection: LocalProjection? = null
    private var east: AxisKalman? = null
    private var north: AxisKalman? = null
    private var lastTimeMs = 0L
    private var consecutiveRejects = 0

    sealed interface Result {
        /** @param reseeded the filter jumped to this fix after several rejections: the step to it is not trustworthy. */
        data class Accepted(val latitude: Double, val longitude: Double, val speed: Double, val reseeded: Boolean = false) : Result
        data class Rejected(val reason: RejectReason) : Result
    }

    enum class RejectReason { INACCURATE, JUMP, OUT_OF_ORDER, INVALID }

    fun reset() {
        projection = null; east = null; north = null; consecutiveRejects = 0
    }

    /**
     * @param dopplerSpeed speed reported by the GNSS chip (m/s), if any. It is measured from the
     * Doppler shift of the satellite signals, independently of position, so it is a second, much
     * quieter sensor: near zero it acts as a zero-velocity update that pins a standing athlete.
     */
    fun process(timeMs: Long, lat: Double, lon: Double, accuracy: Float, dopplerSpeed: Float? = null): Result {
        // One NaN would spread through the covariance and ruin every later estimate.
        val valid = lat.isFinite() && lon.isFinite() && abs(lat) <= 90 && abs(lon) <= 180 && accuracy.isFinite() && accuracy >= 0
        if (!valid) return Result.Rejected(RejectReason.INVALID)
        if (accuracy > maxAccuracy) return Result.Rejected(RejectReason.INACCURATE)
        val r = (max(accuracy.toDouble(), 3.0)).let { it * it }
        val proj = projection ?: LocalProjection(lat, lon).also { projection = it }
        val zx = proj.toEast(lon)
        val zy = proj.toNorth(lat)
        val ex = east
        val ny = north
        if (ex == null || ny == null) {
            seed(zx, zy, r, timeMs)
            return Result.Accepted(lat, lon, 0.0)
        }
        if (timeMs <= lastTimeMs) return Result.Rejected(RejectReason.OUT_OF_ORDER)
        val dt = (timeMs - lastTimeMs) / 1000.0

        // Gate on a copy-free basis: compute the prediction without committing it.
        val predX = ex.p + ex.v * dt
        val predY = ny.p + ny.v * dt
        ex.predict(dt, accelerationNoise)
        ny.predict(dt, accelerationNoise)
        val dx = zx - predX
        val dy = zy - predY
        val d2 = dx * dx / ex.innovationVariance(r) + dy * dy / ny.innovationVariance(r)
        val jumpDistance = sqrt(dx * dx + dy * dy)
        val impliedSpeed = jumpDistance / dt
        val surprising = d2 > CHI2_2DOF_999
        val impossible = impliedSpeed > maxPlausibleSpeed && jumpDistance > 2 * accuracy
        lastTimeMs = timeMs
        if (surprising && impossible) {
            consecutiveRejects++
            if (consecutiveRejects >= RESEED_AFTER) {
                seed(zx, zy, r, timeMs)
                return Result.Accepted(lat, lon, 0.0, reseeded = true)
            }
            return Result.Rejected(RejectReason.JUMP)
        }
        consecutiveRejects = 0
        ex.update(zx, r)
        ny.update(zy, r)
        if (dopplerSpeed != null && dopplerSpeed >= 0f) {
            // Applying Doppler speed along the filter's heading while moving was tried and dropped:
            // the heading lags at corners, so a stiff speed pushes the estimate wide and adds ~3%
            // distance. The zero-velocity case has no heading problem and is kept.
            if (dopplerSpeed < ZUPT_SPEED) {
                ex.updateVelocity(0.0, ZUPT_VARIANCE)
                ny.updateVelocity(0.0, ZUPT_VARIANCE)
            }
        }
        val speed = sqrt(ex.v * ex.v + ny.v * ny.v)
        return Result.Accepted(proj.toLat(ny.p), proj.toLon(ex.p), speed)
    }

    private fun seed(x: Double, y: Double, r: Double, timeMs: Long) {
        east = AxisKalman(x, r)
        north = AxisKalman(y, r)
        lastTimeMs = timeMs
        consecutiveRejects = 0
    }

    companion object {
        /** A fix less accurate than this (metres) says too little about where a runner is. */
        const val MAX_ACCURACY_M = 40f

        /** 99.9% quantile of χ² with 2 degrees of freedom. */
        const val CHI2_2DOF_999 = 13.82
        const val RESEED_AFTER = 4
        const val ZUPT_SPEED = 0.3f
        const val ZUPT_VARIANCE = 0.05
    }
}
