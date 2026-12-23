package com.fourat.masar.core.data.repo

import androidx.room.withTransaction
import com.fourat.masar.core.data.db.MasarDatabase
import com.fourat.masar.core.data.db.PersonalRecordEntity
import com.fourat.masar.core.data.db.WorkoutTotals
import com.fourat.masar.core.data.health.HealthConnectManager
import com.fourat.masar.core.model.PersonalRecord
import com.fourat.masar.core.model.RecordKind
import com.fourat.masar.core.model.Sport
import com.fourat.masar.core.model.TrackPoint
import com.fourat.masar.core.model.Workout
import com.fourat.masar.core.tracking.BestEfforts
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

@Singleton
class WorkoutRepository @Inject constructor(
    private val db: MasarDatabase,
    private val health: HealthConnectManager,
) {
    private val workouts = db.workouts()
    private val points = db.points()
    private val records = db.records()

    // Every workout carries its splits as JSON: decoding a few hundred of them must not happen on
    // the collector's thread, which is the main thread for every screen.
    fun observeWorkouts(): Flow<List<Workout>> = workouts.observeAll().map { list -> list.map { it.toModel() } }.flowOn(Dispatchers.Default)
    fun observeWorkout(id: Long): Flow<Workout?> = workouts.observe(id).map { it?.toModel() }.flowOn(Dispatchers.Default)

    /** Metres covered by the workouts that started in [range], summed by the database. */
    fun observeDistance(range: LongRange): Flow<Double> = workouts.observeDistance(range.first, range.last + 1)
    fun observeTotals(): Flow<WorkoutTotals> = workouts.observeTotals()
    suspend fun get(id: Long): Workout? = workouts.get(id)?.toModel()
    suspend fun points(id: Long): List<TrackPoint> = withContext(Dispatchers.Default) { points.forWorkout(id).map { it.toModel() } }

    fun observeRecords(): Flow<List<PersonalRecord>> = records.observeAll().map { l ->
        l.mapNotNull { e -> runCatching { RecordKind.valueOf(e.kind) }.getOrNull()?.let { PersonalRecord(it, e.value, e.workoutId, e.achievedAtMs) } }
    }

    /**
     * Saves the finished session: inserts the workout, moves the in-progress points onto it and
     * clears the checkpoint in one transaction, so a crash can never leave half a workout.
     * Returns the new id and the records it set. Pass the [track] when it is already in memory.
     */
    suspend fun saveFinished(workout: Workout, track: List<TrackPoint>? = null): Pair<Long, List<RecordKind>> {
        val id = db.withTransaction {
            val newId = workouts.insert(workout.toEntity())
            points.adoptActive(newId)
            db.activeSession().clear()
            newId
        }
        // The workout is safe by now: trouble with its records must not look like a failed save.
        val newRecords = try {
            updateRecords(workout.copy(id = id), track ?: points(id))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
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

    /** An empty title keeps the one it has. */
    suspend fun rename(id: Long, title: String) {
        val clean = title.trim().take(60)
        if (clean.isNotEmpty()) workouts.rename(id, clean)
    }

    /**
     * Deletes a workout and hands the records it held to the next best ones, all or nothing:
     * leaving the screen half-way cannot lose records.
     */
    suspend fun delete(id: Long) = withContext(NonCancellable) {
        db.withTransaction {
            val lost = records.heldBy(id).mapNotNull { e -> RecordKind.entries.firstOrNull { it.name == e.kind } }
            records.deleteHeldBy(id)
            points.deleteFor(id)
            workouts.delete(id)
            restoreRecords(lost)
        }
    }

    /** Removes what was written to Health Connect for a deleted workout (nothing when not connected). */
    suspend fun deleteFromHealthConnect(id: Long) = withContext(NonCancellable) { runCatching { health.deleteWorkout(id) } }

    suspend fun setHealthConnectId(id: Long, hcId: String) = workouts.setHealthConnectId(id, hcId)
    suspend fun notInHealthConnect(): List<Workout> = workouts.notInHealthConnect().map { it.toModel() }

    /** Checks a workout against the current bests of [kinds]; returns the ones it improved. */
    private suspend fun updateRecords(workout: Workout, track: List<TrackPoint>, kinds: Collection<RecordKind> = RecordKind.entries): List<RecordKind> {
        val current = records.all().associateBy { it.kind }
        val better = withContext(Dispatchers.Default) { improvements(workout, track, kinds, current) }
        if (better.isNotEmpty()) db.withTransaction { better.forEach { (kind, value) -> records.upsert(PersonalRecordEntity(kind.name, value, workout.id, workout.startTimeMs)) } }
        return better.keys.toList()
    }

    private fun improvements(
        workout: Workout,
        track: List<TrackPoint>,
        kinds: Collection<RecordKind>,
        current: Map<String, PersonalRecordEntity>,
    ): Map<RecordKind, Double> {
        val improved = LinkedHashMap<RecordKind, Double>()
        val timeline by lazy(LazyThreadSafetyMode.NONE) { BestEfforts.movingTimeline(track) }
        for (kind in kinds.filter { it.sport == workout.sport }) {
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
            if (better) improved[kind] = value
        }
        return improved
    }

    /** Finds the best of [kinds] again among the remaining workouts, reading a track only when it can matter. */
    private suspend fun restoreRecords(kinds: List<RecordKind>) {
        for ((sport, lost) in kinds.groupBy { it.sport }) {
            val shortestEffort = lost.mapNotNull { it.distanceMeters }.minOrNull()
            for (entity in workouts.ofSport(sport)) {
                val track = if (shortestEffort != null && entity.distanceMeters >= shortestEffort) points(entity.id) else emptyList()
                updateRecords(entity.toModel(), track, lost)
            }
        }
    }
}
