package com.fourat.masar.core.data

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.fourat.masar.core.data.db.ActiveSessionEntity
import com.fourat.masar.core.data.db.MasarDatabase
import com.fourat.masar.core.data.export.GpxExporter
import com.fourat.masar.core.data.health.HealthConnectManager
import com.fourat.masar.core.data.health.syncEach
import com.fourat.masar.core.data.repo.SettingsRepository
import com.fourat.masar.core.data.repo.UserSettings
import com.fourat.masar.core.data.repo.Weeks
import com.fourat.masar.core.data.repo.WorkoutRepository
import com.fourat.masar.core.data.session.ActiveSessionStore
import com.fourat.masar.core.model.RecordKind
import com.fourat.masar.core.model.Sport
import com.fourat.masar.core.model.TrackPoint
import com.fourat.masar.core.model.Workout
import com.google.common.truth.Truth.assertThat
import java.io.File
import java.io.IOException
import java.time.DayOfWeek
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What must hold when something goes wrong: a broken file, a refused record, a half-dead session. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DataSafetyTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val health = HealthConnectManager(context)
    private lateinit var db: MasarDatabase
    private lateinit var repo: WorkoutRepository
    private lateinit var store: ActiveSessionStore
    private val t0 = 1_700_000_000_000L

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, MasarDatabase::class.java).allowMainThreadQueries().build()
        repo = WorkoutRepository(db, health)
        store = ActiveSessionStore(db)
    }

    @After fun tearDown() = db.close()

    private fun track(start: Long, points: Int = 20, stepMs: Long = 3_000) =
        (0 until points).map { i -> TrackPoint(start + i * stepMs, 36.8 + i * 0.00009, 10.18, distance = i * 10.0, speed = 10_000.0 / stepMs) }

    private fun workout(start: Long, distance: Double = 5_000.0, title: String = "Morning Run", sport: Sport = Sport.RUN) = Workout(
        sport = sport, title = title, startTimeMs = start, endTimeMs = start + 1_800_000, movingTimeMs = 1_800_000,
        distanceMeters = distance, elevationGain = 0.0, elevationLoss = 0.0, maxSpeed = 4.0,
    )

    // ---- workouts ----

    @Test fun renamingToNothing_keepsTheTitleItHad() = runBlocking<Unit> {
        val id = repo.insertWithPoints(workout(t0, title = "جري صباحي"), track(t0))
        repo.rename(id, "   ")
        assertThat(repo.get(id)!!.title).isEqualTo("جري صباحي")
    }

    @Test fun theWeeksDistance_countsOnlyThatWeek() = runBlocking<Unit> {
        repo.insertWithPoints(workout(t0, 5_000.0), track(t0))
        repo.insertWithPoints(workout(t0 + 1_000, 3_000.0), track(t0 + 1_000))
        repo.insertWithPoints(workout(t0 + 10_000, 9_000.0), track(t0 + 10_000))
        assertThat(repo.observeDistance(t0 until t0 + 10_000).first()).isWithin(0.01).of(8_000.0)
        assertThat(repo.observeDistance(0L until 10L).first()).isEqualTo(0.0)
    }

    @Test fun deletingAWorkout_touchesOnlyTheRecordsItHeld() = runBlocking<Unit> {
        val run = repo.insertWithPoints(workout(t0, 5_000.0), track(t0))
        val ride = repo.insertWithPoints(workout(t0 + 1, 30_000.0, sport = Sport.RIDE), track(t0 + 1))
        // A best that no stored workout can reproduce, e.g. after an import: deleting a ride must not lose it.
        db.records().upsert(com.fourat.masar.core.data.db.PersonalRecordEntity(RecordKind.RUN_10K.name, 2_400_000.0, run, t0))

        repo.delete(ride)

        val left = repo.observeRecords().first()
        assertThat(left.map { it.kind }).containsExactly(RecordKind.RUN_10K, RecordKind.RUN_LONGEST)
    }

    // ---- the session being recorded ----

    @Test fun aNewSession_neverInheritsPointsOfALostOne() = runBlocking<Unit> {
        track(t0, 5).forEach { store.appendPoint(it) }
        db.activeSession().save(ActiveSessionEntity(engineStateJson = "{broken", simulated = false, updatedAtMs = t0))
        assertThat(store.load()).isNull()

        store.discard()

        assertThat(store.activePoints()).isEmpty()
    }

    // ---- settings ----

    @Test fun unreadableSettings_fallBackToDefaultsInsteadOfCrashing() = runTest {
        val broken = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = flow { throw IOException("disk") }
            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences) = throw IOException("disk")
        }
        val settings = SettingsRepository(broken, simulationAllowed = false)
        assertThat(settings.current()).isEqualTo(UserSettings())
        settings.setAutoPause(false) // a full disk must not take the app down either
    }

    @Test fun oneFailedRead_doesNotHideTheStoredSettings() = runTest {
        var reads = 0
        val stored = preferencesOf(booleanPreferencesKey("onboarding_done") to true)
        val hiccup = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = flow { if (reads++ == 0) throw IOException("busy") else emit(stored) }
            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences) = stored
        }
        assertThat(SettingsRepository(hiccup, simulationAllowed = false).current().onboardingDone).isTrue()
    }

    @Test fun settingsThatBecomeReadableLater_replaceTheDefaults() = runTest {
        var broken = true
        val stored = preferencesOf(booleanPreferencesKey("onboarding_done") to true)
        val late = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = flow { if (broken) throw IOException("disk") else emit(stored) }
            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences) = stored
        }
        val seen = SettingsRepository(late, simulationAllowed = false).settings.onEach { broken = false }.take(2).toList()
        assertThat(seen.map { it.onboardingDone }).containsExactly(false, true).inOrder()
    }

    /** What a phone holds after someone turned "Simulated GPS" on in 1.2.0 or earlier, or restored a backup of it. */
    private fun storeWithSimulationOn(): DataStore<Preferences> = object : DataStore<Preferences> {
        private val state = MutableStateFlow(preferencesOf(booleanPreferencesKey("simulate_gps") to true, booleanPreferencesKey("auto_pause") to false))
        override val data: Flow<Preferences> = state
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences = transform(state.value).also { state.value = it }
    }

    @Test fun simulatedGpsLeftOnByAnOlderVersion_isOffInARelease() = runTest {
        val store = storeWithSimulationOn()
        val release = SettingsRepository(store, simulationAllowed = false)
        assertThat(release.current().simulateGps).isFalse()
        assertThat(release.current().autoPause).isFalse() // the other settings stay as they were
        release.setSimulateGps(true) // nothing in a release can turn it on again
        assertThat(release.current().simulateGps).isFalse()
        assertThat(SettingsRepository(store, simulationAllowed = true).current().simulateGps).isFalse()
    }

    @Test fun debugBuildsKeepTheSimulator() = runTest {
        val debug = SettingsRepository(storeWithSimulationOn(), simulationAllowed = true)
        assertThat(debug.current().simulateGps).isTrue()
        debug.setSimulateGps(false)
        assertThat(debug.current().simulateGps).isFalse()
    }

    // ---- updating from an older version ----

    @Test fun workoutsRecordedWithTheFirstDatabaseVersion_surviveTheUpdate() = runBlocking<Unit> {
        val name = "update-test.db"
        val schema = JSONObject(File("schemas/com.fourat.masar.core.data.db.MasarDatabase/1.json").readText()).getJSONObject("database")
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { old ->
            val tables = schema.getJSONArray("entities")
            for (i in 0 until tables.length()) {
                val table = tables.getJSONObject(i)
                fun sql(o: JSONObject) = o.getString("createSql").replace("\${TABLE_NAME}", table.getString("tableName"))
                old.execSQL(sql(table))
                val indices = table.optJSONArray("indices") ?: continue
                for (j in 0 until indices.length()) old.execSQL(sql(indices.getJSONObject(j)))
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) old.execSQL(setup.getString(i))
            old.execSQL(
                "INSERT INTO workouts (sport, title, startTimeMs, endTimeMs, movingTimeMs, distanceMeters, elevationGain, elevationLoss, maxSpeed, calories, polyline, splitsJson, source) " +
                    "VALUES ('WALK', 'Morning Walk', $t0, ${t0 + 2_700_000}, 2696000, 2430.0, 0, 0, 1.6, 120, '', '[]', 'PHONE')",
            )
            old.version = 1
        }

        val updated = Room.databaseBuilder(context, MasarDatabase::class.java, name).allowMainThreadQueries().build()
        val w = WorkoutRepository(updated, health).observeWorkouts().first().single()
        updated.close()

        assertThat(w.title).isEqualTo("Morning Walk")
        assertThat(w.waitedMs).isEqualTo(0)
        assertThat(w.averageSpeed).isWithin(0.001).of(2430.0 / 2696.0)
    }

    @Test fun theWaitForTheFirstFix_isStoredWithTheWorkout() = runBlocking<Unit> {
        val id = repo.insertWithPoints(workout(t0, 1_500.0).copy(movingTimeMs = 1_800_000, waitedMs = 300_000), track(t0 + 300_000))
        val w = repo.get(id)!!
        assertThat(w.waitedMs).isEqualTo(300_000)
        assertThat(w.averageSpeed).isWithin(0.001).of(1.0)
    }

    // ---- Health Connect ----

    @Test fun oneRefusedWorkout_doesNotBlockTheOthers() = runBlocking<Unit> {
        val list = listOf(workout(t0).copy(id = 1), workout(t0).copy(id = 2), workout(t0).copy(id = 3))
        val written = mutableListOf<Long>()
        val allDone = syncEach(list) { if (it.id == 1L) throw IllegalArgumentException("bad record") else written += it.id }
        assertThat(written).containsExactly(2L, 3L).inOrder()
        assertThat(allDone).isFalse()
    }

    @Test fun aRouteThatEndsExactlyWithTheWorkout_isAccepted() {
        val points = track(t0, 20)
        val w = workout(t0).copy(id = 1, endTimeMs = points.last().timeMs)
        val records = health.records(w, points, health.permissions)
        assertThat(records).isNotEmpty()
    }

    // ---- export ----

    @Test fun exporting_keepsLettersOfEveryLanguageAndCleansUpOldFiles() = runBlocking<Unit> {
        val dir = File(context.cacheDir, "gpx").apply { mkdirs() }
        val old = File(dir, "old.gpx").apply { writeText("x"); setLastModified(System.currentTimeMillis() - 3 * 86_400_000L) }
        val id = repo.insertWithPoints(workout(t0, title = "Après-midi: جري/run"), track(t0))

        val file = GpxExporter(context, repo).write(id)!!

        assertThat(file.name).endsWith("_Après-midi_جريrun.gpx")
        assertThat(file.readText()).contains("<trkpt")
        assertThat(old.exists()).isFalse()
    }

    // ---- weeks ----

    @Test @Config(sdk = [34], qualifiers = "ar-rEG") fun choosingTheAppLanguage_keepsTheRegionsFirstDayOfTheWeek() {
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar")) // what a per-app language choice leaves: no region
            assertThat(Weeks.firstDay()).isEqualTo(DayOfWeek.SATURDAY)
        } finally {
            Locale.setDefault(before)
        }
    }

    /** Android 13 and later put the app's language in front of the phone's, for the whole process. */
    @Suppress("DEPRECATION")
    @Test fun onAndroid13_theRegionComesFromThePhonesOwnLanguage() {
        val system = Resources.getSystem()
        val before = Locale.getDefault()
        val config = Configuration(system.configuration)
        try {
            system.updateConfiguration(Configuration(config).apply { setLocales(LocaleList.forLanguageTags("ar,en-EG")) }, system.displayMetrics)
            Locale.setDefault(Locale.forLanguageTag("ar"))
            assertThat(Weeks.firstDay()).isEqualTo(DayOfWeek.SATURDAY)
        } finally {
            system.updateConfiguration(config, system.displayMetrics)
            Locale.setDefault(before)
        }
    }
}
