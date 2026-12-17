package com.fourat.masar.feature.record.service

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.fourat.masar.core.data.health.HealthConnectSyncWorker
import com.fourat.masar.core.data.repo.SettingsRepository
import com.fourat.masar.core.data.repo.UserSettings
import com.fourat.masar.core.data.repo.WorkoutRepository
import com.fourat.masar.core.data.session.ActiveSessionStore
import com.fourat.masar.core.data.session.LiveSessionBus
import com.fourat.masar.core.data.session.SavedSession
import com.fourat.masar.core.designsystem.format.Formatters
import com.fourat.masar.core.model.LatLng
import com.fourat.masar.core.model.LiveSession
import com.fourat.masar.core.model.SessionStatus
import com.fourat.masar.core.model.Sport
import com.fourat.masar.core.model.Workout
import com.fourat.masar.core.model.WorkoutSource
import com.fourat.masar.core.tracking.Calories
import com.fourat.masar.core.tracking.Polyline
import com.fourat.masar.core.tracking.SamplingPolicy
import com.fourat.masar.core.tracking.SamplingRequest
import com.fourat.masar.core.tracking.TrackingEngine
import com.fourat.masar.feature.record.R
import com.fourat.masar.feature.record.location.FusedLocationSource
import com.fourat.masar.feature.record.location.LocationSource
import com.fourat.masar.feature.record.location.SimulatedLocationSource
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject

/**
 * Records an activity with the screen off.
 *
 * - A foreground service of type `location`, so Android keeps GPS flowing in Doze and shows the
 *   user that recording is on. No background-location permission is needed or requested.
 * - All maths lives in [TrackingEngine]; this class only wires platform inputs into it.
 * - Every committed point is written to Room immediately and the engine is checkpointed every few
 *   seconds and on each status change. If the process dies, START_STICKY brings the service back
 *   and [restore] continues the same session; if Android refuses the restart, a notification
 *   offers a one-tap resume and nothing is lost.
 * - Sampling follows [SamplingPolicy] and is re-negotiated when status, battery or power-saver
 *   mode changes.
 */
@AndroidEntryPoint
class TrackingService : LifecycleService() {

    @Inject lateinit var store: ActiveSessionStore
    @Inject lateinit var bus: LiveSessionBus
    @Inject lateinit var settingsRepo: SettingsRepository
    @Inject lateinit var workouts: WorkoutRepository
    @Inject lateinit var fused: FusedLocationSource
    @Inject lateinit var controller: TrackingController

    private var engine: TrackingEngine? = null
    private var source: LocationSource? = null
    private var simulated = false
    private var settings = UserSettings()
    private var locationJob: Job? = null
    private var currentRequest: SamplingRequest? = null
    private var lastCheckpoint = 0L
    private var wakeLock: PowerManager.WakeLock? = null
    private var batteryPercent = 100
    private var charging = false
    private lateinit var cadence: CadenceMeter
    private lateinit var announcer: SplitAnnouncer
    private var started = false

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_BATTERY_CHANGED) {
                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                if (level >= 0) batteryPercent = level * 100 / scale.coerceAtLeast(1)
                val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
            }
            renegotiateSampling()
        }
    }

    override fun onCreate() {
        super.onCreate()
        TrackingNotifications.ensureChannels(this)
        cadence = CadenceMeter(this)
        announcer = SplitAnnouncer(this)
        registerReceiver(batteryReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        })
        lifecycleScope.launch { controller.commands.collect(::onCommand) }
        lifecycleScope.launch { settingsRepo.settings.collect { settings = it } }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (!goForeground()) {
            stopSelf()
            return START_NOT_STICKY
        }
        when (intent?.action) {
            ACTION_START -> {
                val sport = intent.getStringExtra(EXTRA_SPORT)?.let { runCatching { Sport.valueOf(it) }.getOrNull() } ?: Sport.RUN
                val simulate = if (intent.hasExtra(EXTRA_SIMULATE)) intent.getBooleanExtra(EXTRA_SIMULATE, false) else null
                val simSpeed = intent.getDoubleExtra(EXTRA_SIM_SPEED, 1.0)
                lifecycleScope.launch { start(sport, simulate, simSpeed) }
            }
            ACTION_PAUSE -> onCommand(Command.Pause)
            ACTION_RESUME -> onCommand(Command.Resume)
            else -> lifecycleScope.launch { restore() } // ACTION_RESTORE or a sticky restart (null intent)
        }
        return START_STICKY
    }

    private fun goForeground(): Boolean {
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) return false
        return try {
            ServiceCompat.startForeground(
                this, TrackingNotifications.ID,
                TrackingNotifications.build(this, bus.state.value, settings.units, System.currentTimeMillis()),
                if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0,
            )
            true
        } catch (e: Exception) {
            // Started from the background on Android 12+ (sticky restart): ask the user to tap.
            postAlert(getString(R.string.notif_resume_needed_title), getString(R.string.notif_resume_needed_body))
            false
        }
    }

    private suspend fun start(sport: Sport, simulateOverride: Boolean?, simSpeed: Double) {
        if (started) return
        started = true
        store.discard() // a fresh session never inherits stale points
        settings = settingsRepo.current()
        simulated = simulateOverride ?: settings.simulateGps
        settingsRepo.setLastSport(sport)
        source = if (simulated) SimulatedLocationSource(sport, simSpeed) else fused
        val now = source!!.now()
        engine = TrackingEngine.start(sport, now, settings.autoPause, Formatters.splitLength(settings.units))
        begin()
    }

    private suspend fun restore() {
        if (started) return
        val saved = store.load()
        if (saved == null) {
            stopEverything()
            return
        }
        started = true
        settings = settingsRepo.current()
        simulated = saved.simulated
        engine = TrackingEngine.restore(saved.state, saved.updatedAtMs)
        source = if (simulated) {
            val resumeAt = maxOf(saved.updatedAtMs, saved.state.lastCommitted?.timeMs ?: 0L) + 1_000
            SimulatedLocationSource(saved.state.sport, 1.0, saved.state.distance, resumeAt)
        } else fused
        NotificationManagerCompat.from(this).cancel(TrackingNotifications.ID_ALERT)
        begin()
    }

    private fun begin() {
        acquireWakeLock()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED || Build.VERSION.SDK_INT < 29) {
            cadence.start()
        }
        if (settings.announceSplits) announcer.prepare()
        renegotiateSampling()
        lifecycleScope.launch { tickLoop() }
    }

    /** Publishes a snapshot every second; checkpoints every 5 s; refreshes the notification. */
    private suspend fun tickLoop() {
        var n = 0
        while (lifecycleScope.isActive) {
            val e = engine ?: return
            val now = source?.now() ?: System.currentTimeMillis()
            feedCadence(e, n, now)
            publish(now)
            if (n % 5 == 0) checkpoint(now)
            n++
            delay(1_000)
        }
    }

    private fun feedCadence(e: TrackingEngine, tick: Int, now: Long) {
        if (simulated) {
            val base = when (e.sport) { Sport.RUN -> 168; Sport.WALK -> 108; Sport.RIDE -> return }
            e.onCadence(if (e.state.status == SessionStatus.RECORDING) base + (tick % 7) - 3 else 0, now)
            if (e.sport == Sport.RUN && e.state.status == SessionStatus.RECORDING) {
                // Plausible demo heart rate: warms up over the first ~2 km, drifts with the terrain.
                val d = e.state.distance
                val warm = 1 - kotlin.math.exp(-d / 1200.0)
                e.onHeartRate((134 + 22 * warm + 4 * kotlin.math.sin(d / 260.0) + (tick * 7919 % 3) - 1).toInt(), now)
            }
        } else {
            cadence.cadence()?.let { e.onCadence(it, now) }
        }
    }

    private fun publish(now: Long) {
        val e = engine ?: return
        val snapshot = e.snapshot(now, simulated)
        bus.publish(snapshot)
        NotificationManagerCompat.from(this).let { nm ->
            if (nm.areNotificationsEnabled()) {
                runCatching { nm.notify(TrackingNotifications.ID, TrackingNotifications.build(this, snapshot, settings.units, System.currentTimeMillis())) }
            }
        }
    }

    private suspend fun checkpoint(now: Long) {
        val e = engine ?: return
        store.checkpoint(e.state, simulated, now)
        lastCheckpoint = now
    }

    private fun renegotiateSampling() {
        val e = engine ?: return
        val src = source ?: return
        val power = getSystemService<PowerManager>()
        val req = SamplingPolicy.choose(e.sport, settings.gpsMode, e.state.status, batteryPercent, power?.isPowerSaveMode == true, charging)
        if (req == currentRequest && locationJob?.isActive == true) return
        currentRequest = req
        locationJob?.cancel()
        locationJob = lifecycleScope.launch {
            src.updates(req).collect { sample ->
                val eng = engine ?: return@collect
                val update = eng.onLocation(sample)
                update.committed?.let { store.appendPoint(it) }
                update.newSplit?.let { announcer.announce(it, eng.sport, settings.units, settings.announceSplits) }
                if (update.statusChanged != null) {
                    checkpoint(src.now())
                    publish(src.now())
                    renegotiateSampling()
                }
            }
        }
    }

    private fun onCommand(cmd: Command) {
        val e = engine ?: return
        val now = source?.now() ?: System.currentTimeMillis()
        when (cmd) {
            Command.Pause -> if (e.pause(now)) afterStatusChange(now)
            Command.Resume -> if (e.resume(now)) afterStatusChange(now)
            Command.Finish -> lifecycleScope.launch { finish(now) }
            Command.Discard -> lifecycleScope.launch {
                store.discard()
                bus.publish(LiveSession())
                stopEverything()
            }
            is Command.HeartRate -> e.onHeartRate(cmd.bpm, now)
        }
    }

    private fun afterStatusChange(now: Long) {
        publish(now)
        lifecycleScope.launch { checkpoint(now) }
        renegotiateSampling()
    }

    private suspend fun finish(now: Long) {
        val e = engine ?: return
        locationJob?.cancel()
        val done = e.finish(now)
        val st = done.state
        val points = store.activePoints()
        val latLngs = points.map { LatLng(it.latitude, it.longitude) }
        val hour = Instant.ofEpochMilli(st.startTimeMs).atZone(ZoneId.systemDefault()).hour
        val workout = Workout(
            sport = st.sport,
            title = WorkoutRepository.defaultTitle(st.sport, hour),
            startTimeMs = st.startTimeMs,
            endTimeMs = done.endTimeMs,
            movingTimeMs = done.movingTimeMs,
            distanceMeters = st.distance,
            elevationGain = st.elevation.gain,
            elevationLoss = st.elevation.loss,
            maxSpeed = st.maxSpeed,
            averageHeartRate = if (st.hrCount > 0) (st.hrSum / st.hrCount).toInt() else null,
            maxHeartRate = st.hrMax,
            averageCadence = if (st.cadenceCount > 0) (st.cadenceSum / st.cadenceCount).toInt() else null,
            calories = Calories.estimate(st.sport, done.movingTimeMs, st.distance, settings.weightKg),
            polyline = Polyline.encode(Polyline.simplify(latLngs, 4.0)),
            splits = done.splits,
            source = if (simulated) WorkoutSource.SIMULATED else WorkoutSource.PHONE,
        )
        val (id, records) = workouts.saveFinished(workout)
        bus.saved(SavedSession(id, records))
        bus.publish(LiveSession(status = SessionStatus.FINISHED, sport = st.sport))
        HealthConnectSyncWorker.enqueue(this)
        stopEverything()
        bus.publish(LiveSession())
    }

    private fun stopEverything() {
        locationJob?.cancel()
        engine = null
        started = false
        cadence.stop()
        announcer.release()
        releaseWakeLock()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        // GPS callbacks wake the CPU on their own; the lock keeps our maths and DB writes from
        // being deferred by aggressive OEM schedulers. Bounded so a bug can never drain a battery.
        wakeLock = getSystemService<PowerManager>()?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "masar:tracking")?.apply {
            setReferenceCounted(false)
            acquire(6 * 60 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
    }

    private fun postAlert(title: String, body: String) {
        TrackingNotifications.ensureChannels(this)
        val nm = NotificationManagerCompat.from(this)
        if (nm.areNotificationsEnabled()) runCatching { nm.notify(TrackingNotifications.ID_ALERT, TrackingNotifications.alert(this, title, body)) }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(batteryReceiver) }
        cadence.stop()
        announcer.release()
        releaseWakeLock()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.fourat.masar.action.START"
        const val ACTION_PAUSE = "com.fourat.masar.action.PAUSE"
        const val ACTION_RESUME = "com.fourat.masar.action.RESUME"
        const val ACTION_RESTORE = "com.fourat.masar.action.RESTORE"
        const val EXTRA_SPORT = "sport"
        const val EXTRA_SIMULATE = "simulate"
        const val EXTRA_SIM_SPEED = "sim_speed"

        /** Called at app start: if a session survived process death, re-attach to it. */
        suspend fun restoreIfNeeded(store: ActiveSessionStore, controller: TrackingController) {
            if (store.load() != null) controller.restore()
        }
    }
}
