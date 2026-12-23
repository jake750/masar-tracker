package com.fourat.masar.feature.record.service

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.fourat.masar.core.data.session.LiveSessionBus
import com.fourat.masar.core.data.session.SessionCommands
import com.fourat.masar.core.model.SessionStatus
import com.fourat.masar.core.model.Sport
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

sealed interface Command {
    data object Pause : Command
    data object Resume : Command
    data object Finish : Command
    data object Discard : Command
    data class HeartRate(val bpm: Int, val timeMs: Long) : Command
}

/**
 * Entry point for everything that wants to drive the recorder: screens, the widget, the watch.
 * Starting goes through startForegroundService (the service must exist); everything else is an
 * in-process command the running service collects.
 */
@Singleton
class TrackingController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val bus: LiveSessionBus,
) : SessionCommands {
    private val _commands = MutableSharedFlow<Command>(extraBufferCapacity = 64)
    internal val commands: SharedFlow<Command> = _commands

    /** Last error from trying to start the service in the background (e.g. from the watch). */
    @Volatile var lastStartError: Throwable? = null
        private set

    override fun start(sport: Sport) {
        if (bus.state.value.isActive) return
        startService(TrackingService.ACTION_START) { putExtra(TrackingService.EXTRA_SPORT, sport.name) }
    }

    fun start(sport: Sport, simulate: Boolean, simulationSpeed: Double = 1.0) {
        if (bus.state.value.isActive) return
        startService(TrackingService.ACTION_START) {
            putExtra(TrackingService.EXTRA_SPORT, sport.name)
            putExtra(TrackingService.EXTRA_SIMULATE, simulate)
            putExtra(TrackingService.EXTRA_SIM_SPEED, simulationSpeed)
        }
    }

    /** Re-attaches to a session that survived process death. */
    fun restore() = startService(TrackingService.ACTION_RESTORE)

    override fun pause() {
        val status = bus.state.value.status
        if (status == SessionStatus.ACQUIRING || status == SessionStatus.RECORDING || status == SessionStatus.AUTO_PAUSED) _commands.tryEmit(Command.Pause)
    }
    override fun resume() { _commands.tryEmit(Command.Resume) }
    override fun finish() { _commands.tryEmit(Command.Finish) }
    override fun discard() { _commands.tryEmit(Command.Discard) }
    override fun heartRate(bpm: Int, timeMs: Long) { _commands.tryEmit(Command.HeartRate(bpm, timeMs)) }

    private fun startService(action: String, extras: Intent.() -> Unit = {}): Boolean = try {
        lastStartError = null
        // A location service cannot come to the foreground without the permission, and Android
        // crashes an app whose foreground service stops before it gets there.
        if (!hasLocationPermission()) throw SecurityException("Location permission is missing")
        ContextCompat.startForegroundService(context, Intent(context, TrackingService::class.java).setAction(action).apply(extras))
        true
    } catch (e: Exception) {
        // Android 12+ refuses foreground-service starts from the background (e.g. a watch
        // command while the phone app is closed). The caller shows a tap-to-start notification.
        lastStartError = e
        false
    }

    private fun hasLocationPermission() = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        .any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RecordBindings {
    @Binds abstract fun commands(controller: TrackingController): SessionCommands
}
