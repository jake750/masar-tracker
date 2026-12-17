package com.fourat.masar.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.fourat.masar.core.data.db.MasarDatabase
import com.fourat.masar.core.data.health.HealthConnectManager
import com.fourat.masar.core.data.repo.WorkoutRepository
import com.fourat.masar.core.data.session.ActiveSessionStore
import com.fourat.masar.core.model.RecordKind
import com.fourat.masar.core.model.Sport
import com.fourat.masar.core.model.TrackPoint
import com.fourat.masar.core.model.Workout
import com.fourat.masar.core.model.WorkoutSource
import com.fourat.masar.core.tracking.TrackingEngine
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Room DAOs, the save transaction, records and the Health Connect queue, on an in-memory database. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WorkoutRepositoryTest {
    private lateinit var db: MasarDatabase
    private lateinit var repo: WorkoutRepository
    private lateinit var store: ActiveSessionStore

    @Before fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, MasarDatabase::class.java).allowMainThreadQueries().build()
        repo = WorkoutRepository(db, HealthConnectManager(context))
        store = ActiveSessionStore(db)
    }

    @After fun tearDown() = db.close()

    /** A straight run: one point every [stepMs] covering 10 m, so 1 km takes 100 × [stepMs]. */
    private fun track(start: Long, points: Int, stepMs: Long) =
        (0 until points).map { i -> TrackPoint(start + i * stepMs, 36.8 + i * 0.00009, 10.18, distance = i * 10.0, speed = 10_000.0 / stepMs) }

    private fun workout(start: Long, track: List<TrackPoint>, source: WorkoutSource = WorkoutSource.PHONE) = Workout(
        sport = Sport.RUN, title = "Run", startTimeMs = start, endTimeMs = track.last().timeMs,
        movingTimeMs = track.last().timeMs - start, distanceMeters = track.last().distance,
        elevationGain = 0.0, elevationLoss = 0.0, maxSpeed = 4.0, source = source,
    )

    @Test fun saveFinished_movesTheLiveTrackOntoTheWorkoutAndClearsTheCheckpoint() = runBlocking<Unit> {
        val start = 1_700_000_000_000L
        track(start, 5, 3_000).forEach { store.appendPoint(it) }
        store.checkpoint(TrackingEngine.start(Sport.RUN, start, true, 1_000.0).state, simulated = false, nowMs = start + 12_000)

        val (id, _) = repo.saveFinished(workout(start, track(start, 5, 3_000)))

        assertThat(repo.points(id)).hasSize(5)
        assertThat(store.activePoints()).isEmpty()
        assertThat(store.load()).isNull()
    }

    @Test fun deletingTheRecordHolder_handsTheRecordBack() = runBlocking<Unit> {
        val day = 86_400_000L
        val slow = 1_700_000_000_000L
        val fast = slow + day
        val slowId = repo.insertWithPoints(workout(slow, track(slow, 150, 3_000)), track(slow, 150, 3_000))
        val fastId = repo.insertWithPoints(workout(fast, track(fast, 150, 2_500)), track(fast, 150, 2_500))
        assertThat(repo.observeRecords().first().single { it.kind == RecordKind.RUN_1K }.workoutId).isEqualTo(fastId)

        repo.delete(fastId)

        val best = repo.observeRecords().first().single { it.kind == RecordKind.RUN_1K }
        assertThat(best.workoutId).isEqualTo(slowId)
        assertThat(best.value).isWithin(1.0).of(300_000.0)
        assertThat(repo.points(fastId)).isEmpty()
    }

    @Test fun simulatedWorkouts_neverWaitForHealthConnect() = runBlocking<Unit> {
        val t = 1_700_000_000_000L
        repo.insertWithPoints(workout(t, track(t, 10, 3_000), WorkoutSource.SIMULATED), track(t, 10, 3_000))
        val realId = repo.insertWithPoints(workout(t + 1, track(t + 1, 10, 3_000)), track(t + 1, 10, 3_000))
        assertThat(repo.notInHealthConnect().map { it.id }).containsExactly(realId)
    }

    @Test fun healthConnectRecords_getStableClientIds() = runBlocking<Unit> {
        assertThat(HealthConnectManager.clientId(42, "session")).isEqualTo("masar-42-session")
        val context = ApplicationProvider.getApplicationContext<Context>()
        val t = 1_700_000_000_000L
        // Simulated workouts are refused before Health Connect is touched.
        assertThat(HealthConnectManager(context).writeWorkout(workout(t, track(t, 5, 3_000), WorkoutSource.SIMULATED), emptyList())).isNull()
    }

    @Test fun liveRoute_appendsNewPointsAndRestartsAfterADiscard() = runBlocking<Unit> {
        val seen = Channel<List<TrackPoint>>(Channel.UNLIMITED)
        val job = launch(Dispatchers.IO) { store.observePoints().collect { seen.send(it) } }
        suspend fun awaitSize(n: Int): List<TrackPoint> = withTimeout(10_000) {
            var last: List<TrackPoint>
            do { last = seen.receive() } while (last.size != n)
            last
        }
        val t = 1_700_000_000_000L
        awaitSize(0)
        track(t, 3, 1_000).forEach { store.appendPoint(it) }
        assertThat(awaitSize(3).map { it.timeMs }).containsExactly(t, t + 1_000, t + 2_000).inOrder()
        track(t + 3_000, 2, 1_000).forEach { store.appendPoint(it) }
        assertThat(awaitSize(5).last().timeMs).isEqualTo(t + 4_000)

        store.discard()
        awaitSize(0)
        store.appendPoint(TrackPoint(t + 99_000, 36.8, 10.18))
        assertThat(awaitSize(1).single().timeMs).isEqualTo(t + 99_000)
        job.cancel()
    }
}
