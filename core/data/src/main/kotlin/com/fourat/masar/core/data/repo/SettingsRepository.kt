package com.fourat.masar.core.data.repo

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.fourat.masar.core.model.GpsMode
import com.fourat.masar.core.model.Sport
import com.fourat.masar.core.model.ThemeMode
import com.fourat.masar.core.model.UnitSystem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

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
    /** Feed the recorder from the built-in route simulator instead of GPS (demos, emulator). */
    val simulateGps: Boolean = false,
    val announceSplits: Boolean = true,
)

@Singleton
class SettingsRepository @Inject constructor(private val store: DataStore<Preferences>) {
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

    val settings: Flow<UserSettings> = store.data.map { p ->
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
            simulateGps = p[K.simulate] ?: d.simulateGps,
            announceSplits = p[K.announce] ?: d.announceSplits,
        )
    }

    suspend fun current(): UserSettings = settings.first()

    suspend fun setUnits(v: UnitSystem) = store.edit { it[K.units] = v.name }
    suspend fun setTheme(v: ThemeMode) = store.edit { it[K.theme] = v.name }
    suspend fun setGpsMode(v: GpsMode) = store.edit { it[K.gps] = v.name }
    suspend fun setAutoPause(v: Boolean) = store.edit { it[K.autoPause] = v }
    suspend fun setWeeklyGoal(meters: Double) = store.edit { it[K.goal] = meters }
    suspend fun setOnboardingDone(v: Boolean) = store.edit { it[K.onboarding] = v }
    suspend fun setDisplayName(v: String) = store.edit { it[K.name] = v.trim().take(24) }
    suspend fun setHealthConnect(v: Boolean) = store.edit { it[K.hc] = v }
    suspend fun setWeight(v: Double) = store.edit { it[K.weight] = v }
    suspend fun setLastSport(v: Sport) = store.edit { it[K.sport] = v.name }
    suspend fun setSimulateGps(v: Boolean) = store.edit { it[K.simulate] = v }
    suspend fun setAnnounceSplits(v: Boolean) = store.edit { it[K.announce] = v }
}
