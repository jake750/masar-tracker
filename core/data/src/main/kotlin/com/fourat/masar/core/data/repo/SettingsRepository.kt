package com.fourat.masar.core.data.repo

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.fourat.masar.core.model.GpsMode
import com.fourat.masar.core.model.Sport
import com.fourat.masar.core.model.ThemeMode
import com.fourat.masar.core.model.UnitSystem
import java.io.IOException
import javax.inject.Inject
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.retryWhen

data class UserSettings(
    val units: UnitSystem = UnitSystem.METRIC,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val gpsMode: GpsMode = GpsMode.PRECISE,
    val autoPause: Boolean = true,
    val weeklyGoalMeters: Double = 20_000.0,
    val onboardingDone: Boolean = false,
    val displayName: String = "",
    val healthConnect: Boolean = false,
    val weightKg: Double = 70.0,
    val lastSport: Sport = Sport.RUN,
    /** Feed the recorder from the built-in route simulator instead of GPS. Debug builds only: always false in a release. */
    val simulateGps: Boolean = false,
    val announceSplits: Boolean = true,
)

/** True in debug builds: whether the route simulator may replace GPS. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class SimulationAllowed

@Singleton
class SettingsRepository @Inject constructor(
    private val store: DataStore<Preferences>,
    @param:SimulationAllowed val simulationAllowed: Boolean,
) {
    private companion object {
        const val QUICK_READS = 3L
    }

    private object K {
        val units = stringPreferencesKey("units")
        val theme = stringPreferencesKey("theme")
        val gps = stringPreferencesKey("gps_mode")
        val autoPause = booleanPreferencesKey("auto_pause")
        val goal = doublePreferencesKey("weekly_goal_m")
        val onboarding = booleanPreferencesKey("onboarding_done")
        val name = stringPreferencesKey("display_name")
        val hc = booleanPreferencesKey("health_connect")
        val weight = doublePreferencesKey("weight_kg")
        val sport = stringPreferencesKey("last_sport")
        val simulate = booleanPreferencesKey("simulate_gps")
        val announce = booleanPreferencesKey("announce_splits")
    }

    val settings: Flow<UserSettings> = readable().map { p ->
        val d = UserSettings()
        UserSettings(
            units = p[K.units]?.let { runCatching { UnitSystem.valueOf(it) }.getOrNull() } ?: d.units,
            theme = p[K.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: d.theme,
            gpsMode = p[K.gps]?.let { runCatching { GpsMode.valueOf(it) }.getOrNull() } ?: d.gpsMode,
            autoPause = p[K.autoPause] ?: d.autoPause,
            weeklyGoalMeters = p[K.goal] ?: d.weeklyGoalMeters,
            onboardingDone = p[K.onboarding] ?: d.onboardingDone,
            displayName = p[K.name] ?: d.displayName,
            healthConnect = p[K.hc] ?: d.healthConnect,
            weightKg = p[K.weight] ?: d.weightKg,
            lastSport = p[K.sport]?.let { runCatching { Sport.valueOf(it) }.getOrNull() } ?: d.lastSport,
            // Up to 1.2.0 every build had this switch, among the ordinary recording settings. Someone who
            // turned it on then (or restored a backup of it) must not go on recording a loop in Tunis.
            simulateGps = simulationAllowed && p[K.simulate] ?: d.simulateGps,
            announceSplits = p[K.announce] ?: d.announceSplits,
        )
    }

    suspend fun current(): UserSettings = settings.first()

    /**
     * A read that fails is tried again. If it keeps failing the app opens with the defaults (no
     * reason not to open at all), and the real settings replace them as soon as they can be read.
     */
    private fun readable(): Flow<Preferences> = flow {
        var known = false
        emitAll(
            store.data.onEach { known = true }.retryWhen { cause, attempt ->
                if (cause !is IOException) return@retryWhen false
                if (!known && attempt >= QUICK_READS) { known = true; emit(emptyPreferences()) }
                delay(if (attempt < QUICK_READS) 100 else 5_000)
                true
            },
        )
    }

    /** A full disk loses the change, not the app. */
    private suspend fun edit(change: (MutablePreferences) -> Unit) {
        try { store.edit { change(it) } } catch (_: IOException) { }
    }

    suspend fun setUnits(v: UnitSystem) = edit { it[K.units] = v.name }
    suspend fun setTheme(v: ThemeMode) = edit { it[K.theme] = v.name }
    suspend fun setGpsMode(v: GpsMode) = edit { it[K.gps] = v.name }
    suspend fun setAutoPause(v: Boolean) = edit { it[K.autoPause] = v }
    suspend fun setWeeklyGoal(meters: Double) = edit { it[K.goal] = meters }
    suspend fun setOnboardingDone(v: Boolean) = edit { it[K.onboarding] = v }
    suspend fun setDisplayName(v: String) = edit { it[K.name] = v.trim().take(24) }
    suspend fun setHealthConnect(v: Boolean) = edit { it[K.hc] = v }
    suspend fun setWeight(v: Double) = edit { it[K.weight] = v }
    suspend fun setLastSport(v: Sport) = edit { it[K.sport] = v.name }
    suspend fun setSimulateGps(v: Boolean) = edit { if (simulationAllowed) it[K.simulate] = v else it.remove(K.simulate) }
    suspend fun setAnnounceSplits(v: Boolean) = edit { it[K.announce] = v }
}
