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
import com.fourat.masar.core.model.TrackPoint
import com.fourat.masar.core.model.Workout
import com.fourat.masar.core.model.WorkoutSource
import com.fourat.masar.core.tracking.Calories
import com.fourat.masar.core.tracking.FinishedTrack
import com.fourat.masar.core.tracking.Polyline
import com.fourat.masar.core.tracking.RestorePolicy
import com.fourat.masar.core.tracking.SamplingPolicy
import com.fourat.masar.core.tracking.SamplingRequest
import com.fourat.masar.core.tracking.TrackingEngine
import com.fourat.masar.feature.record.R
import com.fourat.masar.feature.record.location.GpsLocationSource
import com.fourat.masar.feature.record.location.LocationSource
import com.fourat.masar.feature.record.location.SimulatedLocationSource
import dagger.hilt.android.AndroidEntryPoint
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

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

    @Inject lateinit var gps: GpsLocationSource

    @Inject lateinit var controller: TrackingController

    private var engine: TrackingEngine? = null
    private var source: LocationSource? = null
    private var simulated = false
    private var settings = UserSettings()
    private var locationJob: Job? = null
    private var tickJob: Job? = null
    private var currentRequest: SamplingRequest? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var batteryPercent = 100
    private var charging = false
    private var screenOn = true
    private lateinit var cadence: CadenceMeter
    private lateinit var announcer: SplitAnnouncer

    /** A session is attached (started or restored); later START / RESTORE requests are ignored. */
    private var started = false

    /** Finish or discard is under way: nothing may write the session back any more. */
    private var finishing = false
    private var lastNotified: NotificationKey? = null
    private var lastNotifiedAtMs = 0L

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_BATTERY_CHANGED -> {
                    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                    if (level >= 0) batteryPercent = level * 100 / scale.coerceAtLeast(1)
                    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                    charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
                }
                Intent.ACTION_SCREEN_ON -> screenOn = true
                Intent.ACTION_SCREEN_OFF -> screenOn = false
            }
            renegotiateSampling()
        }
    }

    override fun onCreate() {
        super.onCreate()
        TrackingNotifications.ensureChannels(this)
        cadence = CadenceMeter(this)
        announcer = SplitAnnouncer(this)
        screenOn = getSystemService<PowerManager>()?.isInteractive != false
        registerReceiver(
            systemReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_BATTERY_CHANGED)
                addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
            },
        )
        lifecycleScope.launch { controller.commands.collect(::onCommand) }
        lifecycleScope.launch { settingsRepo.settings.collect(::onSettings) }
    }

    /** A setting changed while recording (auto-pause, GPS mode, spoken splits) applies at once. */
    private fun onSettings(new: UserSettings) {
        settings = new
        val e = engine ?: return
        if (finishing) return
        if (new.announceSplits) announcer.prepare()
        val now = source?.now() ?: return
        if (e.setAutoPause(new.autoPause, now)) afterStatusChange(now) else renegotiateSampling()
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
            // Notification buttons can outlive the process: attach to the saved session first.
            ACTION_PAUSE -> lifecycleScope.launch { attach(); onCommand(Command.Pause) }
            ACTION_RESUME -> lifecycleScope.launch { attach(); onCommand(Command.Resume) }
            else -> lifecycleScope.launch { attach() } // ACTION_RESTORE or a sticky restart (null intent)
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
        // Never silently drop an interrupted session: continue it, or save it if it is long dead.
        store.load()?.let { saved ->
            if (canResume(saved)) {
                resumeSaved(saved)
                return
            }
            finalizeSaved(saved)
        }
        if (started) return
        started = true
        finishing = false
        store.discard()
        settings = settingsRepo.current()
        // The simulator is a tool for debug builds: no intent or old setting can start it in a release.
        simulated = settingsRepo.simulationAllowed && (simulateOverride ?: settings.simulateGps)
        settingsRepo.setLastSport(sport)
        source = if (simulated) SimulatedLocationSource(sport, simSpeed) else gps.also { it.startClock() }
        val now = source!!.now()
        engine = TrackingEngine.start(sport, now, settings.autoPause, Formatters.splitLength(settings.units))
        begin()
    }

    /** Re-attaches to a session that survived process death, if there is one. */
    private suspend fun attach() {
        if (started) return
        val saved = store.load()
        when {
            saved == null -> stopEverything()
            !canResume(saved) -> {
                finalizeSaved(saved)
                stopEverything()
            }
            else -> resumeSaved(saved)
        }
    }

    /** A simulated session left behind by an older version is closed, never continued by a release. */
    private fun canResume(saved: ActiveSessionStore.Saved) = (!saved.simulated || settingsRepo.simulationAllowed) &&
        RestorePolicy.shouldResume(saved.state.status, saved.updatedAtMs, System.currentTimeMillis())

    private suspend fun resumeSaved(saved: ActiveSessionStore.Saved) {
        started = true
        finishing = false
        settings = settingsRepo.current()
        simulated = saved.simulated
        val alive = aliveAt(saved)
        source = if (simulated) {
            SimulatedLocationSource(saved.state.sport, 1.0, saved.state.distance, alive + 1_000)
        } else {
            gps.also { it.startClock(notBeforeMs = alive + 1) }
        }
        engine = TrackingEngine.restore(saved.state, alive, nowMs = source!!.now())
        NotificationManagerCompat.from(this).cancel(TrackingNotifications.ID_ALERT)
        begin()
    }

    /**
     * A session found hours after the process died (or mid-save) is not continued: the athlete has
     * long stopped. It is saved as it was at its last checkpoint, and the user is told.
     */
    private suspend fun finalizeSaved(saved: ActiveSessionStore.Saved) {
        settings = settingsRepo.current() // the calorie estimate needs the real weight
        val alive = aliveAt(saved)
        val done = TrackingEngine.restore(saved.state, alive).finish(alive)
        val points = store.activePoints()
        if (!RestorePolicy.worthKeeping(points.size, done.state.distance)) {
            store.discard()
            return
        }
        save(done, points, saved.simulated)
        postAlert(getString(R.string.notif_saved_interrupted_title), getString(R.string.notif_saved_interrupted_body))
    }

    private fun aliveAt(saved: ActiveSessionStore.Saved): Long = maxOf(saved.updatedAtMs, saved.state.lastCommitted?.timeMs ?: 0L)

    private fun begin() {
        updateWakeLock()
        // Steps mean nothing on a bike: leave the sensor off.
        val mayCountSteps = Build.VERSION.SDK_INT < 29 ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED
        if (engine?.sport != Sport.RIDE && mayCountSteps) cadence.start()
        if (settings.announceSplits) announcer.prepare()
        renegotiateSampling()
        tickJob?.cancel()
        tickJob = lifecycleScope.launch { tickLoop() }
    }

    /** Publishes a snapshot every second; checkpoints every 5 s (every minute while paused); refreshes the notification on change. */
    private suspend fun tickLoop() {
        var n = 0
        while (lifecycleScope.isActive && !finishing) {
            val e = engine ?: return
            val now = source?.now() ?: System.currentTimeMillis()
            feedSensors(e, n, now)
            publish(now)
            if (n % (if (e.state.status == SessionStatus.PAUSED) 60 else 5) == 0) checkpoint(now)
            if (n > 0 && n % 3_600 == 0) updateWakeLock() // re-arms the bounded wake lock each hour
            n++
            delay(1_000)
        }
    }

    private fun feedSensors(e: TrackingEngine, tick: Int, now: Long) {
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

    private fun publish(now: Long, force: Boolean = false) {
        val e = engine ?: return
        val snapshot = e.snapshot(now, simulated)
        bus.publish(snapshot)
        // The notification is a system round-trip: post it when what it shows changes (the
        // chronometer ticks the time on its own), and at most every few seconds while moving.
        val key = NotificationKey(snapshot.status, Formatters.distance(snapshot.distanceMeters, settings.units), snapshot.heartRate, settings.units)
        val wall = System.currentTimeMillis()
        val statusChanged = key.status != lastNotified?.status
        if (!force && !statusChanged && (key == lastNotified || wall - lastNotifiedAtMs < NOTIFY_MIN_INTERVAL_MS)) return
        val nm = NotificationManagerCompat.from(this)
        if (nm.areNotificationsEnabled()) {
            runCatching { nm.notify(TrackingNotifications.ID, TrackingNotifications.build(this, snapshot, settings.units, wall)) }
        }
        lastNotified = key
        lastNotifiedAtMs = wall
    }

    private data class NotificationKey(val status: SessionStatus, val distance: String, val heartRate: Int?, val units: Any)

    private suspend fun checkpoint(now: Long) {
        val e = engine ?: return
        // A finished session must never be written back: the save transaction has just cleared it.
        if (finishing || e.state.status == SessionStatus.FINISHED) return
        store.checkpoint(e.state, simulated, now)
    }

    private fun renegotiateSampling() {
        val e = engine ?: return
        val src = source ?: return
        if (finishing) return
        if (!SamplingPolicy.needsGps(e.state.status)) {
            locationJob?.cancel()
            currentRequest = null
            return
        }
        val power = getSystemService<PowerManager>()
        val req = SamplingPolicy.choose(
            e.sport, settings.gpsMode, e.state.status, batteryPercent, power?.isPowerSaveMode == true, charging,
            screenOn = screenOn, liveFeedback = settings.announceSplits,
        )
        if (req == currentRequest && locationJob?.isActive == true) return
        val batching = isBatching()
        currentRequest = req
        val previous = locationJob
        locationJob = lifecycleScope.launch {
            // Dropping a batching request also drops what it holds back: collect that first.
            try { if (batching) drain(src) } finally { previous?.cancel() }
            src.updates(req).collect { sample ->
                val eng = engine ?: return@collect
                val update = eng.onLocation(sample) // ignored by the engine once finished
                update.committed?.let { store.appendPoint(it) }
                update.newSplit?.let { announcer.announce(it, eng.sport, settings.units, settings.announceSplits) }
                if (update.statusChanged != null) {
                    checkpoint(src.now())
                    publish(src.now(), force = true)
                    renegotiateSampling()
                }
            }
        }
    }

    /** The chip may be holding back up to 15 s of fixes (screen off, no spoken splits). */
    private fun isBatching() = (currentRequest?.maxDelayMs ?: 0) > 0 && locationJob?.isActive == true

    /** Fetches the fixes held back and gives them time to pass through the flow into the engine. */
    private suspend fun drain(src: LocationSource) {
        withTimeoutOrNull(FLUSH_TIMEOUT_MS) { src.flush() }
        delay(FLUSH_SETTLE_MS)
    }

    private fun onCommand(cmd: Command) {
        val e = engine ?: return
        if (finishing) return
        val now = source?.now() ?: System.currentTimeMillis()
        when (cmd) {
            Command.Pause -> lifecycleScope.launch {
                if (isBatching()) source?.let { drain(it) }
                if (!finishing && e.pause(now)) afterStatusChange(now)
            }
            Command.Resume -> if (e.resume(now)) afterStatusChange(now)
            Command.Finish -> {
                finishing = true // set before any suspension: a second Finish (watch + phone) is ignored
                lifecycleScope.launch { finish(e, now) }
            }
            Command.Discard -> {
                finishing = true
                lifecycleScope.launch {
                    stopJobs()
                    withContext(NonCancellable) { store.discard() }
                    bus.publish(LiveSession())
                    stopEverything()
                }
            }
            is Command.HeartRate -> e.onHeartRate(cmd.bpm, now)
        }
    }

    private fun afterStatusChange(now: Long) {
        publish(now, force = true)
        lifecycleScope.launch {
            checkpoint(now)
            updateWakeLock()
        }
        renegotiateSampling()
    }

    private fun stopJobs() {
        tickJob?.cancel()
        locationJob?.cancel()
        tickJob = null
        locationJob = null
    }

    private suspend fun finish(e: TrackingEngine, now: Long) {
        if (isBatching()) source?.let { drain(it) }
        stopJobs()
        val done = e.finish(now)
        val points = store.activePoints()
        val (id, records) = withContext(NonCancellable) { save(done, points, simulated) }
        bus.saved(SavedSession(id, records))
        bus.publish(LiveSession(status = SessionStatus.FINISHED, sport = done.state.sport))
        stopEverything()
        bus.publish(LiveSession())
    }

    private suspend fun save(done: FinishedTrack, points: List<TrackPoint>, simulated: Boolean): Pair<Long, List<com.fourat.masar.core.model.RecordKind>> {
        val st = done.state
        val thumbnail = withContext(Dispatchers.Default) {
            Polyline.encode(Polyline.simplify(points.map { LatLng(it.latitude, it.longitude) }, 4.0, MAX_THUMBNAIL_POINTS))
        }
        val hour = Instant.ofEpochMilli(st.startTimeMs).atZone(ZoneId.systemDefault()).hour
        val workout = Workout(
            sport = st.sport,
            title = defaultTitle(st.sport, hour),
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
            polyline = thumbnail,
            splits = done.splits,
            source = if (simulated) WorkoutSource.SIMULATED else WorkoutSource.PHONE,
            waitedMs = st.waitedMs,
        )
        val result = workouts.saveFinished(workout, points)
        if (!simulated) HealthConnectSyncWorker.enqueue(this)
        return result
    }

    /** "Morning run", "جري صباحي": the saved title follows the app language at save time. */
    private fun defaultTitle(sport: Sport, hour: Int): String {
        val part = when (hour) { in 5..11 -> 0; in 12..16 -> 1; in 17..20 -> 2; else -> 3 }
        val ids = when (sport) {
            Sport.RUN -> intArrayOf(R.string.title_run_morning, R.string.title_run_afternoon, R.string.title_run_evening, R.string.title_run_night)
            Sport.RIDE -> intArrayOf(R.string.title_ride_morning, R.string.title_ride_afternoon, R.string.title_ride_evening, R.string.title_ride_night)
            Sport.WALK -> intArrayOf(R.string.title_walk_morning, R.string.title_walk_afternoon, R.string.title_walk_evening, R.string.title_walk_night)
        }
        return getString(ids[part])
    }

    private fun stopEverything() {
        stopJobs()
        engine = null
        started = false
        source = null
        currentRequest = null
        lastNotified = null
        cadence.stop()
        announcer.release()
        releaseWakeLock()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /** A manual pause ignores every fix, so the phone may sleep until Resume. */
    private fun updateWakeLock() {
        val status = engine?.state?.status ?: return
        if (status == SessionStatus.PAUSED) releaseWakeLock() else acquireWakeLock()
    }

    private fun acquireWakeLock() {
        // GPS callbacks wake the CPU on their own; the lock keeps our maths and DB writes from
        // being deferred by aggressive OEM schedulers. Bounded (and re-armed hourly by the tick
        // loop) so a bug can never hold it forever.
        val lock = wakeLock ?: getSystemService<PowerManager>()?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "masar:tracking")?.apply {
            setReferenceCounted(false)
        }
        wakeLock = lock
        lock?.acquire(2 * 60 * 60 * 1000L)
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
        runCatching { unregisterReceiver(systemReceiver) }
        // Destroyed by the system mid-session: the checkpoint is safe, but nothing is recording any
        // more, so no screen may go on saying it is.
        if (started && !finishing) bus.publish(LiveSession())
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

        private const val NOTIFY_MIN_INTERVAL_MS = 5_000L
        private const val FLUSH_TIMEOUT_MS = 1_000L
        private const val FLUSH_SETTLE_MS = 200L

        /** Plenty for a list thumbnail; a ten-hour ride would otherwise carry thousands. */
        private const val MAX_THUMBNAIL_POINTS = 400
    }
}
