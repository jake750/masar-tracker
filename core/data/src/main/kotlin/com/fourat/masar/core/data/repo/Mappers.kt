package com.fourat.masar.core.data.repo

import com.fourat.masar.core.data.db.TrackPointEntity
import com.fourat.masar.core.data.db.WorkoutEntity
import com.fourat.masar.core.model.Split
import com.fourat.masar.core.model.TrackPoint
import com.fourat.masar.core.model.Workout
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

internal val MasarJson = Json { ignoreUnknownKeys = true; encodeDefaults = false }
private val splitList = ListSerializer(Split.serializer())

internal fun WorkoutEntity.toModel() = Workout(
    id = id, sport = sport, title = title, startTimeMs = startTimeMs, endTimeMs = endTimeMs,
    movingTimeMs = movingTimeMs, distanceMeters = distanceMeters, elevationGain = elevationGain,
    elevationLoss = elevationLoss, maxSpeed = maxSpeed, averageHeartRate = averageHeartRate,
    maxHeartRate = maxHeartRate, calories = calories, averageCadence = averageCadence, polyline = polyline,
    splits = runCatching { MasarJson.decodeFromString(splitList, splitsJson) }.getOrDefault(emptyList()),
    source = source, healthConnectId = healthConnectId, waitedMs = waitedMs,
)

internal fun Workout.toEntity() = WorkoutEntity(
    id = id, sport = sport, title = title, startTimeMs = startTimeMs, endTimeMs = endTimeMs,
    movingTimeMs = movingTimeMs, distanceMeters = distanceMeters, elevationGain = elevationGain,
    elevationLoss = elevationLoss, maxSpeed = maxSpeed, averageHeartRate = averageHeartRate,
    maxHeartRate = maxHeartRate, calories = calories, averageCadence = averageCadence, polyline = polyline,
    splitsJson = MasarJson.encodeToString(splitList, splits), source = source, healthConnectId = healthConnectId, waitedMs = waitedMs,
)

internal fun TrackPointEntity.toModel() = TrackPoint(timeMs, latitude, longitude, altitude, distance, speed, heartRate, segment)

internal fun TrackPoint.toEntity(workoutId: Long) = TrackPointEntity(
    workoutId = workoutId, timeMs = timeMs, latitude = latitude, longitude = longitude, altitude = altitude,
    distance = distance, speed = speed, heartRate = heartRate, segment = segment,
)
