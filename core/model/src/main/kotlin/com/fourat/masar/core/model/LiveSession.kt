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
    /** Part of [movingTimeMs] that passed before the first fix: nothing was measured in it. */
    val waitedMs: Long = 0,
) {
    val isActive: Boolean
        get() = status == SessionStatus.RECORDING || status == SessionStatus.AUTO_PAUSED ||
            status == SessionStatus.PAUSED || status == SessionStatus.ACQUIRING

    /** Recording, but no fix has arrived for a while (tunnel, indoors, location switched off). */
    val signalLost: Boolean get() = status == SessionStatus.RECORDING && gpsAccuracy == null
    val averageSpeed: Double get() = averageSpeed(distanceMeters, movingTimeMs - waitedMs)
}

/** Over the time that was measured: minutes spent waiting for the first fix would make everyone look slow. */
internal fun averageSpeed(distanceMeters: Double, measuredMs: Long): Double = if (measuredMs <= 0) 0.0 else distanceMeters / (measuredMs / 1000.0)

/** GPS signal quality derived from the reported horizontal accuracy. */
enum class GpsSignal { NONE, WEAK, FAIR, STRONG;
    companion object {
        fun from(accuracy: Float?): GpsSignal = when {
            accuracy == null || accuracy > 100f -> NONE // a position from the network, not from satellites
            accuracy <= 10f -> STRONG
            accuracy <= 25f -> FAIR
            else -> WEAK
        }
    }
}
