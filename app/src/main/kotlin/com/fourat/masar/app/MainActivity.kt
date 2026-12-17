package com.fourat.masar.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.fourat.masar.app.nav.MasarNavHost
import com.fourat.masar.core.data.repo.SettingsRepository
import com.fourat.masar.core.data.repo.UserSettings
import com.fourat.masar.core.data.session.ActiveSessionStore
import com.fourat.masar.core.data.session.LiveSessionBus
import com.fourat.masar.core.designsystem.theme.MasarTheme
import com.fourat.masar.feature.record.service.TrackingController
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What an incoming intent asks the UI to do. Consumed once by the nav host. */
sealed interface LaunchAction {
    data object OpenRecord : LaunchAction
    data class StartRecording(val sport: String?) : LaunchAction
    data class Challenge(val link: String) : LaunchAction
}

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    @Inject lateinit var settingsRepo: SettingsRepository

    @Inject lateinit var activeSession: ActiveSessionStore

    @Inject lateinit var controller: TrackingController

    @Inject lateinit var bus: LiveSessionBus

    private val pending = mutableStateOf<LaunchAction?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        val settings = settingsRepo.settings.map<UserSettings, UserSettings?> { it }.stateIn(lifecycleScope, SharingStarted.Eagerly, null)
        splash.setKeepOnScreenCondition { settings.value == null }
        if (savedInstanceState == null) { debugSimulation(intent); pending.value = parse(intent) }

        // A recording that outlived the process (killed by the system or an OEM task killer):
        // re-attach now that we are in the foreground and allowed to start the service.
        lifecycleScope.launch {
            if (!bus.state.value.isActive && activeSession.load() != null) controller.restore()
        }

        setContent {
            val s by settings.collectAsStateWithLifecycle()
            val current = s ?: return@setContent
            MasarTheme(themeMode = current.theme, units = current.units) {
                MasarNavHost(
                    onboardingDone = current.onboardingDone,
                    launchAction = pending.value,
                    onLaunchActionConsumed = { pending.value = null },
                    versionName = BuildConfig.VERSION_NAME,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        debugSimulation(intent)
        parse(intent)?.let { pending.value = it }
    }

    /**
     * Debug builds only: `masar://record?sport=RUN&simspeed=8` starts the simulated route faster
     * than real time (sample timestamps stay realistic), for emulator checks and screenshots.
     */
    private fun debugSimulation(intent: Intent?) {
        if (!BuildConfig.DEBUG) return
        val data = intent?.data ?: return
        val speed = data.getQueryParameter("simspeed")?.toDoubleOrNull() ?: return
        val sport = data.getQueryParameter("sport")?.let { runCatching { com.fourat.masar.core.model.Sport.valueOf(it) }.getOrNull() }
            ?: com.fourat.masar.core.model.Sport.RUN
        controller.start(sport, simulate = true, simulationSpeed = speed.coerceIn(1.0, 20.0))
        intent.data = Uri.parse("masar://record")
    }

    private fun parse(intent: Intent?): LaunchAction? {
        intent ?: return null
        val data = intent.data
        return when {
            data != null && data.scheme == "masar" && (data.host == "challenge" || data.host == "progress") -> LaunchAction.Challenge(data.toString())
            // A web page or another app may open the record screen, never start GPS by itself:
            // masar://record (with or without ?start=1) waits for a tap on Start.
            data != null && data.scheme == "masar" && data.host == "record" -> LaunchAction.OpenRecord
            intent.getBooleanExtra(EXTRA_START, false) && intent.component?.className == START_ALIAS ->
                LaunchAction.StartRecording(intent.getStringExtra(EXTRA_SPORT))
            intent.getBooleanExtra(EXTRA_OPEN_RECORD, false) -> LaunchAction.OpenRecord
            else -> null
        }
    }

    companion object {
        const val EXTRA_OPEN_RECORD = "open_record" // matches TrackingNotifications
        const val EXTRA_START = "start_recording"

        /** Non-exported alias: the only component whose EXTRA_START is honoured. */
        const val START_ALIAS = "com.fourat.masar.app.StartRecording"

        /** Intent for our own surfaces (widget, watch prompt) that should start recording at once. */
        fun startRecordingIntent(context: android.content.Context, sport: String? = null): Intent =
            Intent().setClassName(context, START_ALIAS)
                .putExtra(EXTRA_START, true)
                .apply { sport?.let { putExtra(EXTRA_SPORT, it) } }
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        const val EXTRA_SPORT = "sport"
    }
}
