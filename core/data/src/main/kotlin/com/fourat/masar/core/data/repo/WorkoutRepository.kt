package com.fourat.masar.core.data.repo

import androidx.room.withTransaction
import com.fourat.masar.core.data.db.MasarDatabase
import com.fourat.masar.core.data.db.PersonalRecordEntity
import com.fourat.masar.core.model.PersonalRecord
import com.fourat.masar.core.model.RecordKind
import com.fourat.masar.core.model.Sport
import com.fourat.masar.core.model.TrackPoint
import com.fourat.masar.core.model.Workout
import com.fourat.masar.core.tracking.BestEfforts
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WorkoutRepository @Inject constructor(private val db: MasarDatabase) {
    private val workouts = db.workouts()
    private val points = db.points()
    private val records = db.records()

    fun observeWorkouts(): Flow<List<Workout>> = workouts.observeAll().map { list -> list.map { it.toModel() } }
    fun observeWorkout(id: Long): Flow<Workout?> = workouts.observe(id).map { it?.toModel() }
    fun observeBetween(fromMs: Long, toMs: Long): Flow<List<Workout>> = workouts.observeBetween(fromMs, toMs).map { l -> l.map { it.toModel() } }
    suspend fun get(id: Long): Workout? = workouts.get(id)?.toModel()
    suspend fun all(): List<Workout> = workouts.all().map { it.toModel() }
    suspend fun points(id: Long): List<TrackPoint> = points.forWorkout(id).map { it.toModel() }

    fun observeRecords(): Flow<List<PersonalRecord>> = records.observeAll().map { l ->
        l.mapNotNull { e -> runCatching { RecordKind.valueOf(e.kind) }.getOrNull()?.let { PersonalRecord(it, e.value, e.workoutId, e.achievedAtMs) } }
    }

    /**
     * Saves the finished session: inserts the workout, moves the in-progress points onto it and
     * clears the checkpoint in one transaction, so a crash can never leave half a workout.
     * Returns the new id and the records it set.
     */
    suspend fun saveFinished(workout: Workout): Pair<Long, List<RecordKind>> {
        val id = db.withTransaction {
            val newId = workouts.insert(workout.toEntity())
            points.adoptActive(newId)
            db.activeSession().clear()
            newId
        }
        val newRecords = updateRecords(workout.copy(id = id), points(id))
        return id to newRecords
    }

    /** Imports a workout that already has its points (e.g. recorded on the watch alone). */
    suspend fun insertWithPoints(workout: Workout, track: List<TrackPoint>): Long {
        val id = db.withTransaction {
            val newId = workouts.insert(workout.toEntity())
            points.insertAll(track.map { it.toEntity(newId) })
            newId
        }
        updateRecords(workout.copy(id = id), track)
        return id
    }

    suspend fun rename(id: Long, title: String) = workouts.rename(id, title.trim().ifEmpty { "Workout" }.take(60))

    suspend fun delete(id: Long) {
        db.withTransaction {
            points.deleteFor(id)
            workouts.delete(id)
        }
        rebuildRecords()
    }

    suspend fun setHealthConnectId(id: Long, hcId: String) = workouts.setHealthConnectId(id, hcId)
    suspend fun notInHealthConnect(): List<Workout> = workouts.notInHealthConnect().map { it.toModel() }

    /** Checks a workout against current bests; returns the kinds it improved. */
    suspend fun updateRecords(workout: Workout, track: List<TrackPoint>): List<RecordKind> {
        val current = records.all().associateBy { it.kind }
        val improved = mutableListOf<RecordKind>()
        val timeline = BestEfforts.movingTimeline(track)
        for (kind in RecordKind.entries.filter { it.sport == workout.sport }) {
            val value: Double? = when {
                kind.isBestEffort -> BestEfforts.fastest(track, timeline, kind.distanceMeters!!)?.toDouble()
                kind == RecordKind.RIDE_CLIMB -> workout.elevationGain.takeIf { it > 0 }
                else -> workout.distanceMeters.takeIf { it > 0 }
            }
            if (value == null) continue
            val old = current[kind.name]
            val better = when {
                old == null -> true
                kind.isBestEffort -> value < old.value
                else -> value > old.value
            }
            if (better) {
                records.upsert(PersonalRecordEntity(kind.name, value, workout.id, workout.startTimeMs))
                improved += kind
            }
        }
        return improved
    }

    private suspend fun rebuildRecords() {
        records.clear()
        workouts.all().sortedBy { it.startTimeMs }.forEach { w -> updateRecords(w.toModel(), points(w.id)) }
    }

    companion object {
        fun defaultTitle(sport: Sport, hour: Int): String {
            val part = when (hour) { in 5..11 -> "Morning"; in 12..16 -> "Afternoon"; in 17..20 -> "Evening"; else -> "Night" }
            val what = when (sport) { Sport.RUN -> "Run"; Sport.RIDE -> "Ride"; Sport.WALK -> "Walk" }
            return "$part $what"
        }
    }
}
