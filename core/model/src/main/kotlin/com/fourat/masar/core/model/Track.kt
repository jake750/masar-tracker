package com.fourat.masar.core.model

import kotlinx.serialization.Serializable

/** A raw fix from the location provider, before any filtering. */
@Serializable
data class LocationSample(
    val timeMs: Long,
    val latitude: Double,
    val longitude: Double,
    /** Horizontal accuracy radius in metres (68% confidence), as Android reports it. */
    val accuracy: Float,
    val altitude: Double? = null,
    val verticalAccuracy: Float? = null,
    val speed: Float? = null,
)

/** A point that survived filtering and belongs to the recorded track. */
@Serializable
data class TrackPoint(
    val timeMs: Long,
    val latitude: Double,
    val longitude: Double,
    val altitude: Double? = null,
    /** Metres from the start of the session, moving segments only. */
    val distance: Double = 0.0,
    val speed: Double = 0.0,
    val heartRate: Int? = null,
    /** Index of the moving segment; a new one starts after every pause. */
    val segment: Int = 0,
)

@Serializable
data class LatLng(val latitude: Double, val longitude: Double)

@Serializable
data class Split(
    val index: Int,
    /** Length of this split in metres (the last one is usually partial). */
    val distance: Double,
    val durationMs: Long,
    val elevationDelta: Double = 0.0,
    val averageHeartRate: Int? = null,
) {
    val speed: Double get() = if (durationMs <= 0) 0.0 else distance / (durationMs / 1000.0)
}

@Serializable
data class HeartRateSample(val timeMs: Long, val bpm: Int)
