package com.fourat.masar.core.model

import kotlinx.serialization.Serializable

@Serializable
data class Workout(
    val id: Long = 0,
    val sport: Sport,
    val title: String,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val movingTimeMs: Long,
    val distanceMeters: Double,
    val elevationGain: Double,
    val elevationLoss: Double,
    val maxSpeed: Double,
    val averageHeartRate: Int? = null,
    val maxHeartRate: Int? = null,
    val calories: Int = 0,
    val averageCadence: Int? = null,
    /** Google encoded polyline of the simplified route, for thumbnails and quick maps. */
    val polyline: String = "",
    val splits: List<Split> = emptyList(),
    val source: WorkoutSource = WorkoutSource.PHONE,
    val healthConnectId: String? = null,
    /** Part of [movingTimeMs] that passed before the first GPS fix. Counted as time, left out of the averages. */
    val waitedMs: Long = 0,
) {
    val elapsedMs: Long get() = endTimeMs - startTimeMs
    val averageSpeed: Double get() = averageSpeed(distanceMeters, movingTimeMs - waitedMs)
}

@Serializable
enum class WorkoutSource { PHONE, WATCH, SIMULATED, IMPORTED }

enum class RecordKind(val sport: Sport, val distanceMeters: Double?) {
    RUN_1K(Sport.RUN, 1_000.0),
    RUN_5K(Sport.RUN, 5_000.0),
    RUN_10K(Sport.RUN, 10_000.0),
    RUN_HALF(Sport.RUN, 21_097.5),
    RUN_LONGEST(Sport.RUN, null),
    RIDE_10K(Sport.RIDE, 10_000.0),
    RIDE_40K(Sport.RIDE, 40_000.0),
    RIDE_LONGEST(Sport.RIDE, null),
    RIDE_CLIMB(Sport.RIDE, null),
    WALK_LONGEST(Sport.WALK, null),
    ;

    val isBestEffort: Boolean get() = distanceMeters != null
}

/** A personal best. For best efforts [value] is a duration in ms, otherwise metres. */
data class PersonalRecord(
    val kind: RecordKind,
    val value: Double,
    val workoutId: Long,
    val achievedAtMs: Long,
)

enum class UnitSystem { METRIC, IMPERIAL }

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class GpsMode { PRECISE, BALANCED }
