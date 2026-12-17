package com.fourat.masar.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class SessionStatus { IDLE, ACQUIRING, RECORDING, AUTO_PAUSED, PAUSED, FINISHED }

/** Snapshot of an in-progress recording, emitted by the tracking service to UI, widget and watch. */
@Serializable
data class LiveSession(
    val status: SessionStatus = SessionStatus.IDLE,
    val sport: Sport = Sport.RUN,
    val startTimeMs: Long = 0,
    val movingTimeMs: Long = 0,
    val elapsedMs: Long = 0,
    val distanceMeters: Double = 0.0,
    /** Smoothed current speed in m/s. */
    val currentSpeed: Double = 0.0,
    val elevationGain: Double = 0.0,
    val altitude: Double? = null,
    val heartRate: Int? = null,
    /** Steps per minute from the phone's step counter. */
    val cadence: Int? = null,
    val gpsAccuracy: Float? = null,
    val splits: List<Split> = emptyList(),
    val lastPoint: LatLng? = null,
    val simulated: Boolean = false,
) {
    val isActive: Boolean
        get() = status == SessionStatus.RECORDING || status == SessionStatus.AUTO_PAUSED ||
            status == SessionStatus.PAUSED || status == SessionStatus.ACQUIRING
    val averageSpeed: Double get() = if (movingTimeMs <= 0) 0.0 else distanceMeters / (movingTimeMs / 1000.0)
}

/** GPS signal quality derived from the reported horizontal accuracy. */
enum class GpsSignal { NONE, WEAK, FAIR, STRONG;
    companion object {
        fun from(accuracy: Float?): GpsSignal = when {
            accuracy == null -> NONE
            accuracy <= 10f -> STRONG
            accuracy <= 25f -> FAIR
            else -> WEAK
        }
    }
}
