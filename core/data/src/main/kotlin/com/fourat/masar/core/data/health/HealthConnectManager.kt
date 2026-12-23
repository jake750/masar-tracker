package com.fourat.masar.core.data.health

import android.content.Context
import androidx.activity.result.contract.ActivityResultContract
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ElevationGainedRecord
import androidx.health.connect.client.records.ExerciseRoute
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Length
import com.fourat.masar.core.model.HeartRateSample
import com.fourat.masar.core.model.Sport
import com.fourat.masar.core.model.TrackPoint
import com.fourat.masar.core.model.Workout
import com.fourat.masar.core.model.WorkoutSource
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

enum class HealthConnectAvailability { AVAILABLE, NEEDS_UPDATE, UNAVAILABLE }

/**
 * Health Connect bridge. Writes each finished workout as an exercise session with its route,
 * distance, climb, calories and heart-rate series; reads heart rate back so a workout recorded
 * without a strap can borrow the series another app or watch wrote for the same time.
 */
@Singleton
class HealthConnectManager @Inject constructor(@ApplicationContext private val context: Context) {

    val permissions: Set<String> = setOf(
        HealthPermission.getWritePermission(ExerciseSessionRecord::class),
        HealthPermission.getWritePermission(DistanceRecord::class),
        HealthPermission.getWritePermission(ElevationGainedRecord::class),
        HealthPermission.getWritePermission(ActiveCaloriesBurnedRecord::class),
        HealthPermission.getWritePermission(HeartRateRecord::class),
        HealthPermission.getReadPermission(HeartRateRecord::class),
        HealthPermission.PERMISSION_WRITE_EXERCISE_ROUTE,
    )

    fun availability(): HealthConnectAvailability = when (HealthConnectClient.getSdkStatus(context)) {
        HealthConnectClient.SDK_AVAILABLE -> HealthConnectAvailability.AVAILABLE
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> HealthConnectAvailability.NEEDS_UPDATE
        else -> HealthConnectAvailability.UNAVAILABLE
    }

    private val client: HealthConnectClient? get() =
        if (availability() == HealthConnectAvailability.AVAILABLE) HealthConnectClient.getOrCreate(context) else null

    fun permissionContract(): ActivityResultContract<Set<String>, Set<String>> =
        PermissionController.createRequestPermissionResultContract()

    suspend fun grantedPermissions(): Set<String> = runCatching { client?.permissionController?.getGrantedPermissions() }.getOrNull() ?: emptySet()

    suspend fun hasWriteAccess(): Boolean =
        grantedPermissions().contains(HealthPermission.getWritePermission(ExerciseSessionRecord::class))

    /**
     * Writes a workout; returns the exercise session's Health Connect id. Every record carries a
     * client id derived from the workout id, so a retried sync replaces instead of duplicating and
     * a deleted workout can be removed again. Simulated workouts are never written.
     */
    suspend fun writeWorkout(workout: Workout, points: List<TrackPoint>): String? {
        if (workout.source == WorkoutSource.SIMULATED) return null
        val hc = client ?: return null
        val response = hc.insertRecords(records(workout, points, grantedPermissions()))
        return response.recordIdsList.firstOrNull()
    }

    /** Health Connect refuses a whole workout over one value out of range, so those are left out. */
    internal fun records(workout: Workout, points: List<TrackPoint>, granted: Set<String>): List<Record> {
        fun meta(kind: String, type: Int = Device.TYPE_PHONE) =
            Metadata.activelyRecorded(Device(type = type), clientId(workout.id, kind), CLIENT_RECORD_VERSION)
        val start = Instant.ofEpochMilli(workout.startTimeMs)
        val end = Instant.ofEpochMilli(workout.endTimeMs.coerceAtLeast(workout.startTimeMs + 1_000))
        val rules = ZoneId.systemDefault().rules
        val zone = rules.getOffset(start)
        val endZone = rules.getOffset(end) // a night run can cross a clock change
        val inside = points.filter { it.timeMs >= start.toEpochMilli() && it.timeMs < end.toEpochMilli() }
        val routeAllowed = HealthPermission.PERMISSION_WRITE_EXERCISE_ROUTE in granted
        val route = if (routeAllowed && inside.size >= 2) {
            ExerciseRoute(
                inside.map {
                    ExerciseRoute.Location(
                        time = Instant.ofEpochMilli(it.timeMs),
                        latitude = it.latitude,
                        longitude = it.longitude,
                        altitude = it.altitude?.let(Length::meters),
                    )
                },
            )
        } else {
            null
        }
        val records = mutableListOf<Record>(
            ExerciseSessionRecord(
                startTime = start, startZoneOffset = zone, endTime = end, endZoneOffset = endZone,
                exerciseType = when (workout.sport) {
                    Sport.RUN -> ExerciseSessionRecord.EXERCISE_TYPE_RUNNING
                    Sport.RIDE -> ExerciseSessionRecord.EXERCISE_TYPE_BIKING
                    Sport.WALK -> ExerciseSessionRecord.EXERCISE_TYPE_WALKING
                },
                title = workout.title,
                metadata = meta("session"),
                exerciseRoute = route,
            ),
        )
        if (HealthPermission.getWritePermission(DistanceRecord::class) in granted && workout.distanceMeters > 0) {
            records += DistanceRecord(start, zone, end, endZone, Length.meters(workout.distanceMeters), meta("distance"))
        }
        if (HealthPermission.getWritePermission(ElevationGainedRecord::class) in granted && workout.elevationGain > 0) {
            records += ElevationGainedRecord(start, zone, end, endZone, Length.meters(workout.elevationGain), meta("elevation"))
        }
        if (HealthPermission.getWritePermission(ActiveCaloriesBurnedRecord::class) in granted && workout.calories > 0) {
            records += ActiveCaloriesBurnedRecord(start, zone, end, endZone, Energy.kilocalories(workout.calories.toDouble()), meta("calories"))
        }
        val hr = inside.mapNotNull { p -> p.heartRate?.takeIf { it in 1..300 }?.let { HeartRateRecord.Sample(Instant.ofEpochMilli(p.timeMs), it.toLong()) } }
        if (HealthPermission.getWritePermission(HeartRateRecord::class) in granted && hr.isNotEmpty()) {
            // Phones have no heart-rate sensor: a phone workout's heart rate came from the watch.
            records += HeartRateRecord(start, zone, end, endZone, hr, meta("heart_rate", Device.TYPE_WATCH))
        }
        return records
    }

    /** Heart rate written by any app for a time range (e.g. a chest strap app or another watch). */
    suspend fun readHeartRate(fromMs: Long, toMs: Long): List<HeartRateSample> {
        val hc = client ?: return emptyList()
        if (HealthPermission.getReadPermission(HeartRateRecord::class) !in grantedPermissions()) return emptyList()
        val range = TimeRangeFilter.between(Instant.ofEpochMilli(fromMs), Instant.ofEpochMilli(toMs))
        val samples = mutableListOf<HeartRateSample>()
        var page: String? = null
        do { // some watches write one record per minute: a long ride spans several pages
            val response = hc.readRecords(ReadRecordsRequest(HeartRateRecord::class, range, pageToken = page))
            response.records.forEach { r -> r.samples.mapTo(samples) { HeartRateSample(it.time.toEpochMilli(), it.beatsPerMinute.toInt()) } }
            page = response.pageToken
        } while (!page.isNullOrEmpty())
        return samples.sortedBy { it.timeMs }
    }

    /** Removes everything Masar wrote for a workout (used when it is deleted in the app). */
    suspend fun deleteWorkout(workoutId: Long) {
        val hc = client ?: return
        val kinds = listOf(
            ExerciseSessionRecord::class to "session",
            DistanceRecord::class to "distance",
            ElevationGainedRecord::class to "elevation",
            ActiveCaloriesBurnedRecord::class to "calories",
            HeartRateRecord::class to "heart_rate",
        )
        for ((type, kind) in kinds) {
            runCatching { hc.deleteRecords(type, emptyList(), listOf(clientId(workoutId, kind))) }
        }
    }

    companion object {
        const val CLIENT_RECORD_VERSION = 1L
        fun clientId(workoutId: Long, kind: String) = "masar-$workoutId-$kind"
    }
}
