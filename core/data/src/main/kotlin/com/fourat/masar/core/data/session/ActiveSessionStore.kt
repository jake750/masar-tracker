package com.fourat.masar.core.data.session

import androidx.room.withTransaction
import com.fourat.masar.core.data.db.ActiveSessionEntity
import com.fourat.masar.core.data.db.MasarDatabase
import com.fourat.masar.core.data.db.TrackPointEntity
import com.fourat.masar.core.data.repo.toEntity
import com.fourat.masar.core.data.repo.toModel
import com.fourat.masar.core.model.TrackPoint
import com.fourat.masar.core.tracking.EngineState
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.serialization.json.Json

/**
 * Durable state of the session being recorded. Every committed point is written immediately and
 * the engine checkpoint every few seconds, so if Android kills the process (low memory, an OEM
 * battery killer, a crash) the service can pick the session up exactly where it was.
 */
@Singleton
class ActiveSessionStore @Inject constructor(private val db: MasarDatabase) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun appendPoint(point: TrackPoint) = db.points().insert(point.toEntity(TrackPointEntity.ACTIVE_WORKOUT))

    suspend fun checkpoint(state: EngineState, simulated: Boolean, nowMs: Long) =
        db.activeSession().save(ActiveSessionEntity(engineStateJson = json.encodeToString(EngineState.serializer(), state), simulated = simulated, updatedAtMs = nowMs))

    data class Saved(val state: EngineState, val simulated: Boolean, val updatedAtMs: Long)

    suspend fun load(): Saved? = db.activeSession().load()?.let { e ->
        runCatching { Saved(json.decodeFromString(EngineState.serializer(), e.engineStateJson), e.simulated, e.updatedAtMs) }.getOrNull()
    }

    /**
     * The live route. Loads the stored track once, then only the points added since: a two-hour
     * ride no longer re-reads thousands of rows on every fix. A discard or a new session (fewer
     * points, or a different first point) reloads from scratch.
     */
    fun observePoints(): Flow<List<TrackPoint>> = flow {
        val acc = ArrayList<TrackPoint>()
        db.points().observeActiveTail().collect { tail ->
            val restarted = tail.count < acc.size || (acc.isNotEmpty() && tail.firstMs != acc.first().timeMs)
            if (restarted) acc.clear()
            if (tail.count > acc.size) {
                acc += db.points().activeAfter(acc.lastOrNull()?.timeMs ?: Long.MIN_VALUE).map { it.toModel() }
            }
            emit(acc.toList())
        }
    }.flowOn(Dispatchers.Default)

    suspend fun activePoints(): List<TrackPoint> = db.points().forWorkout(TrackPointEntity.ACTIVE_WORKOUT).map { it.toModel() }

    /**
     * Forgets the session in progress, points and checkpoint together. Also called before a new
     * one starts: points whose checkpoint was lost would otherwise join the next workout.
     */
    suspend fun discard() = db.withTransaction {
        db.points().deleteFor(TrackPointEntity.ACTIVE_WORKOUT)
        db.activeSession().clear()
    }
}
