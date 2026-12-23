package com.fourat.masar.core.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.fourat.masar.core.model.Sport
import kotlinx.coroutines.flow.Flow

@Dao
interface WorkoutDao {
    @Query("SELECT * FROM workouts ORDER BY startTimeMs DESC")
    fun observeAll(): Flow<List<WorkoutEntity>>

    @Query("SELECT * FROM workouts WHERE id = :id")
    fun observe(id: Long): Flow<WorkoutEntity?>

    @Query("SELECT * FROM workouts WHERE id = :id")
    suspend fun get(id: Long): WorkoutEntity?

    @Query("SELECT TOTAL(distanceMeters) FROM workouts WHERE startTimeMs >= :fromMs AND startTimeMs < :toMs")
    fun observeDistance(fromMs: Long, toMs: Long): Flow<Double>

    @Query("SELECT COUNT(*) AS count, TOTAL(distanceMeters) AS meters FROM workouts")
    fun observeTotals(): Flow<WorkoutTotals>

    @Query("SELECT * FROM workouts WHERE sport = :sport ORDER BY startTimeMs")
    suspend fun ofSport(sport: Sport): List<WorkoutEntity>

    @Insert
    suspend fun insert(workout: WorkoutEntity): Long

    @Query("UPDATE workouts SET title = :title WHERE id = :id")
    suspend fun rename(id: Long, title: String)

    @Query("UPDATE workouts SET healthConnectId = :hcId WHERE id = :id")
    suspend fun setHealthConnectId(id: Long, hcId: String)

    @Query("SELECT * FROM workouts WHERE healthConnectId IS NULL AND source != 'SIMULATED'")
    suspend fun notInHealthConnect(): List<WorkoutEntity>

    @Query("DELETE FROM workouts WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface TrackPointDao {
    @Insert
    suspend fun insert(point: TrackPointEntity)

    @Insert
    suspend fun insertAll(points: List<TrackPointEntity>)

    @Query("SELECT * FROM track_points WHERE workoutId = :workoutId ORDER BY timeMs")
    suspend fun forWorkout(workoutId: Long): List<TrackPointEntity>

    /** Re-runs on every insert, but reads two numbers instead of the whole track. */
    @Query("SELECT COUNT(*) AS count, MIN(timeMs) AS firstMs FROM track_points WHERE workoutId = 0")
    fun observeActiveTail(): Flow<ActiveTail>

    @Query("SELECT * FROM track_points WHERE workoutId = 0 AND timeMs > :afterMs ORDER BY timeMs")
    suspend fun activeAfter(afterMs: Long): List<TrackPointEntity>

    @Query("UPDATE track_points SET workoutId = :workoutId WHERE workoutId = 0")
    suspend fun adoptActive(workoutId: Long)

    @Query("DELETE FROM track_points WHERE workoutId = :workoutId")
    suspend fun deleteFor(workoutId: Long)
}

@Dao
interface ActiveSessionDao {
    @Upsert
    suspend fun save(entity: ActiveSessionEntity)

    @Query("SELECT * FROM active_session WHERE id = 1")
    suspend fun load(): ActiveSessionEntity?

    @Query("DELETE FROM active_session")
    suspend fun clear()
}

@Dao
interface RecordDao {
    @Query("SELECT * FROM personal_records")
    fun observeAll(): Flow<List<PersonalRecordEntity>>

    @Query("SELECT * FROM personal_records")
    suspend fun all(): List<PersonalRecordEntity>

    @Upsert
    suspend fun upsert(record: PersonalRecordEntity)

    @Query("SELECT * FROM personal_records WHERE workoutId = :workoutId")
    suspend fun heldBy(workoutId: Long): List<PersonalRecordEntity>

    @Query("DELETE FROM personal_records WHERE workoutId = :workoutId")
    suspend fun deleteHeldBy(workoutId: Long)
}

@Dao
interface ChallengeDao {
    @Query("SELECT * FROM challenges ORDER BY weekEndMs DESC")
    fun observeAll(): Flow<List<ChallengeEntity>>

    @Query("SELECT * FROM challenges WHERE id = :id")
    suspend fun get(id: String): ChallengeEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(challenge: ChallengeEntity)

    @Query("DELETE FROM challenges WHERE id = :id")
    suspend fun delete(id: String)
}

data class ActiveTail(val count: Int, val firstMs: Long?)

data class WorkoutTotals(val count: Int, val meters: Double)
