package com.fourat.masar.core.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.fourat.masar.core.model.Sport
import com.fourat.masar.core.model.WorkoutSource

@Entity(tableName = "workouts", indices = [Index("startTimeMs")])
data class WorkoutEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sport: Sport,
    val title: String,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val movingTimeMs: Long,
    val distanceMeters: Double,
    val elevationGain: Double,
    val elevationLoss: Double,
    val maxSpeed: Double,
    val averageHeartRate: Int?,
    val maxHeartRate: Int?,
    val calories: Int,
    val averageCadence: Int?,
    val polyline: String,
    val splitsJson: String,
    val source: WorkoutSource,
    val healthConnectId: String?,
    /** Since version 2. Workouts recorded before it did not count the wait at all. */
    @ColumnInfo(defaultValue = "0") val waitedMs: Long = 0,
)

/** Track points. The in-progress session uses [ACTIVE_WORKOUT]; finishing re-parents them. */
@Entity(tableName = "track_points", indices = [Index(value = ["workoutId", "timeMs"])])
data class TrackPointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val workoutId: Long,
    val timeMs: Long,
    val latitude: Double,
    val longitude: Double,
    val altitude: Double?,
    val distance: Double,
    val speed: Double,
    val heartRate: Int?,
    val segment: Int,
) {
    companion object { const val ACTIVE_WORKOUT = 0L }
}

/** Singleton row holding the engine checkpoint of the session being recorded. */
@Entity(tableName = "active_session")
data class ActiveSessionEntity(
    @PrimaryKey val id: Int = 1,
    val engineStateJson: String,
    val simulated: Boolean,
    val updatedAtMs: Long,
)

@Entity(tableName = "personal_records")
data class PersonalRecordEntity(
    @PrimaryKey val kind: String,
    val value: Double,
    val workoutId: Long,
    val achievedAtMs: Long,
)

@Entity(tableName = "challenges")
data class ChallengeEntity(
    @PrimaryKey val id: String,
    val json: String,
    val weekEndMs: Long,
)
