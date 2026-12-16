package com.fourat.masar.core.tracking

import com.fourat.masar.core.model.Split
import kotlinx.serialization.Serializable

/**
 * Cuts the session into equal splits (1 km or 1 mile). Boundaries rarely fall exactly on a GPS
 * fix, so the time at the boundary is interpolated between the two fixes around it; that keeps
 * split times honest at 1 Hz sampling.
 */
@Serializable
data class SplitState(
    val splitLength: Double,
    val splits: List<Split> = emptyList(),
    val boundaryMovingMs: Long = 0,
    val boundaryAltitude: Double? = null,
    val lastDistance: Double = 0.0,
    val lastMovingMs: Long = 0,
    val hrSum: Long = 0,
    val hrCount: Int = 0,
)

object SplitTracker {
    fun update(
        state: SplitState,
        distance: Double,
        movingMs: Long,
        altitude: Double?,
        heartRate: Int?,
    ): SplitState {
        var s = state
        if (heartRate != null) s = s.copy(hrSum = s.hrSum + heartRate, hrCount = s.hrCount + 1)
        if (s.boundaryAltitude == null && altitude != null) s = s.copy(boundaryAltitude = altitude)
        var splits = s.splits
        var boundaryMs = s.boundaryMovingMs
        var boundaryAlt = s.boundaryAltitude
        var hrSum = s.hrSum
        var hrCount = s.hrCount
        while (distance >= (splits.size + 1) * s.splitLength) {
            val boundary = (splits.size + 1) * s.splitLength
            val span = distance - s.lastDistance
            val f = if (span <= 0) 1.0 else ((boundary - s.lastDistance) / span).coerceIn(0.0, 1.0)
            val tAtBoundary = s.lastMovingMs + ((movingMs - s.lastMovingMs) * f).toLong()
            val elev = if (altitude != null && boundaryAlt != null) altitude - boundaryAlt else 0.0
            splits = splits + Split(
                index = splits.size + 1,
                distance = s.splitLength,
                durationMs = tAtBoundary - boundaryMs,
                elevationDelta = elev,
                averageHeartRate = if (hrCount > 0) (hrSum / hrCount).toInt() else null,
            )
            boundaryMs = tAtBoundary
            boundaryAlt = altitude ?: boundaryAlt
            hrSum = 0; hrCount = 0
        }
        return s.copy(
            splits = splits,
            boundaryMovingMs = boundaryMs,
            boundaryAltitude = boundaryAlt,
            lastDistance = distance,
            lastMovingMs = movingMs,
            hrSum = hrSum,
            hrCount = hrCount,
        )
    }

    /** All full splits plus the final partial one, if it is longer than 50 m. */
    fun finish(state: SplitState, altitude: Double?): List<Split> {
        val done = state.splits.size * state.splitLength
        val rest = state.lastDistance - done
        if (rest < 50) return state.splits
        return state.splits + Split(
            index = state.splits.size + 1,
            distance = rest,
            durationMs = state.lastMovingMs - state.boundaryMovingMs,
            elevationDelta = if (altitude != null && state.boundaryAltitude != null) altitude - state.boundaryAltitude else 0.0,
            averageHeartRate = if (state.hrCount > 0) (state.hrSum / state.hrCount).toInt() else null,
        )
    }
}
