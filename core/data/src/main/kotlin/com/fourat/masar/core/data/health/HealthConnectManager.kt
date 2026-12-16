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
        HealthPermission.getReadPermission(ExerciseSessionRecord::class),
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

    /** Writes a workout; returns the exercise session's Health Connect id. */
    suspend fun writeWorkout(workout: Workout, points: List<TrackPoint>): String? {
        val hc = client ?: return null
        val granted = grantedPermissions()
        val start = Instant.ofEpochMilli(workout.startTimeMs)
        val end = Instant.ofEpochMilli(workout.endTimeMs.coerceAtLeast(workout.startTimeMs + 1_000))
        val zone = ZoneId.systemDefault().rules.getOffset(start)
        val meta = Metadata.activelyRecorded(Device(type = Device.TYPE_PHONE))
        val routeAllowed = HealthPermission.PERMISSION_WRITE_EXERCISE_ROUTE in granted
        val route = if (routeAllowed && points.size >= 2) {
            ExerciseRoute(
                points.filter { it.timeMs in workout.startTimeMs..workout.endTimeMs }.map {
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
                startTime = start, startZoneOffset = zone, endTime = end, endZoneOffset = zone,
                exerciseType = when (workout.sport) {
                    Sport.RUN -> ExerciseSessionRecord.EXERCISE_TYPE_RUNNING
                    Sport.RIDE -> ExerciseSessionRecord.EXERCISE_TYPE_BIKING
                    Sport.WALK -> ExerciseSessionRecord.EXERCISE_TYPE_WALKING
                },
                title = workout.title,
                metadata = meta,
                exerciseRoute = route,
            ),
        )
        if (HealthPermission.getWritePermission(DistanceRecord::class) in granted && workout.distanceMeters > 0) {
            records += DistanceRecord(start, zone, end, zone, Length.meters(workout.distanceMeters), Metadata.activelyRecorded(Device(type = Device.TYPE_PHONE)))
        }
        if (HealthPermission.getWritePermission(ElevationGainedRecord::class) in granted && workout.elevationGain > 0) {
            records += ElevationGainedRecord(start, zone, end, zone, Length.meters(workout.elevationGain), Metadata.activelyRecorded(Device(type = Device.TYPE_PHONE)))
        }
        if (HealthPermission.getWritePermission(ActiveCaloriesBurnedRecord::class) in granted && workout.calories > 0) {
            records += ActiveCaloriesBurnedRecord(start, zone, end, zone, Energy.kilocalories(workout.calories.toDouble()), Metadata.activelyRecorded(Device(type = Device.TYPE_PHONE)))
        }
        val hr = points.mapNotNull { p -> p.heartRate?.let { HeartRateRecord.Sample(Instant.ofEpochMilli(p.timeMs), it.toLong()) } }
            .filter { it.time >= start && it.time <= end }
        if (HealthPermission.getWritePermission(HeartRateRecord::class) in granted && hr.isNotEmpty()) {
            records += HeartRateRecord(start, zone, end, zone, hr, Metadata.activelyRecorded(Device(type = Device.TYPE_WATCH)))
        }
        val response = hc.insertRecords(records)
        return response.recordIdsList.firstOrNull()
    }

    /** Heart rate written by any app for a time range (e.g. a chest strap app or another watch). */
    suspend fun readHeartRate(fromMs: Long, toMs: Long): List<HeartRateSample> {
        val hc = client ?: return emptyList()
        if (HealthPermission.getReadPermission(HeartRateRecord::class) !in grantedPermissions()) return emptyList()
        val response = hc.readRecords(
            ReadRecordsRequest(HeartRateRecord::class, TimeRangeFilter.between(Instant.ofEpochMilli(fromMs), Instant.ofEpochMilli(toMs))),
        )
        return response.records.flatMap { r -> r.samples.map { HeartRateSample(it.time.toEpochMilli(), it.beatsPerMinute.toInt()) } }
            .sortedBy { it.timeMs }
    }

    /** Number of exercise sessions other apps wrote in the last [days] days (shown in settings). */
    suspend fun countRecentSessions(days: Long = 30): Int {
        val hc = client ?: return 0
        if (HealthPermission.getReadPermission(ExerciseSessionRecord::class) !in grantedPermissions()) return 0
        val now = Instant.now()
        return runCatching {
            hc.readRecords(ReadRecordsRequest(ExerciseSessionRecord::class, TimeRangeFilter.between(now.minusSeconds(days * 86_400), now))).records.size
        }.getOrDefault(0)
    }
}
