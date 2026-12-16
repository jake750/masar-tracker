package com.fourat.masar.core.data.session

import com.fourat.masar.core.data.db.ActiveSessionEntity
import com.fourat.masar.core.data.db.MasarDatabase
import com.fourat.masar.core.data.db.TrackPointEntity
import com.fourat.masar.core.data.repo.toEntity
import com.fourat.masar.core.data.repo.toModel
import com.fourat.masar.core.model.TrackPoint
import com.fourat.masar.core.tracking.EngineState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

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

    fun observePoints(): Flow<List<TrackPoint>> = db.points().observeActive().map { l -> l.map { it.toModel() } }

    suspend fun activePoints(): List<TrackPoint> = db.points().forWorkout(TrackPointEntity.ACTIVE_WORKOUT).map { it.toModel() }

    suspend fun discard() {
        db.points().deleteFor(TrackPointEntity.ACTIVE_WORKOUT)
        db.activeSession().clear()
    }
}
