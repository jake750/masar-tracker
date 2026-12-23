package com.fourat.masar.app.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.fourat.masar.app.MainActivity
import com.fourat.masar.app.R
import com.fourat.masar.app.di.AppScope
import com.fourat.masar.core.data.repo.SettingsRepository
import com.fourat.masar.core.data.repo.Weeks
import com.fourat.masar.core.data.repo.WorkoutRepository
import com.fourat.masar.core.data.session.LiveSessionBus
import com.fourat.masar.core.designsystem.format.Formatters
import com.fourat.masar.core.model.LiveSession
import com.fourat.masar.core.model.SessionStatus
import com.fourat.masar.core.model.UnitSystem
import com.fourat.masar.feature.record.service.TrackingController
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.time.Duration
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun workouts(): WorkoutRepository
    fun settings(): SettingsRepository
    fun bus(): LiveSessionBus
    fun controller(): TrackingController
}

private val Ink = Color(0xFF0E1113)
private val Volt = Color(0xFFD4FF3A)
private val Muted = Color(0xFF9BA3A7)
private val Raised = Color(0xFF1B2023)

/**
 * Home-screen widget: this week's distance against the goal, and a one-tap start. While a
 * session is running it turns into a live card with distance, time and pause/resume.
 * Always dark ink + volt so it reads on any wallpaper and matches the app icon.
 */
class MasarWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val ep = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java)
        val initialSettings = ep.settings().current()
        val weekMetersFlow = ep.workouts().observeDistance(Weeks.weekRangeMs(System.currentTimeMillis()))
        val initialWeek = weekMetersFlow.first()
        provideContent {
            // Collected inside the composition: the card follows the session and the week's
            // total while the widget session lives, instead of a snapshot taken before it.
            val live by ep.bus().state.collectAsState()
            val settings by ep.settings().settings.collectAsState(initialSettings)
            val weekMeters by weekMetersFlow.collectAsState(initialWeek)
            GlanceTheme {
                if (live.isActive) LiveContent(live, settings.units) else GoalContent(weekMeters, settings.weeklyGoalMeters, settings.units)
            }
        }
    }
}

@Composable
private fun GoalContent(meters: Double, goal: Double, units: UnitSystem) {
    val context = LocalContext.current
    val unit = context.getString(if (units == UnitSystem.METRIC) R.string.w_km else R.string.w_mi)
    val small = LocalSize.current.height < 100.dp
    Column(
        GlanceModifier.fillMaxSize().background(Ink).cornerRadius(24.dp).padding(16.dp)
            .clickable(actionStartActivity(Intent(context, MainActivity::class.java))),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(GlanceModifier.defaultWeight()) {
                Text(context.getString(R.string.w_this_week), style = TextStyle(color = ColorProvider(Muted, Muted), fontSize = 12.sp))
                Text(
                    "${Formatters.distance(meters, units)} $unit",
                    style = TextStyle(color = ColorProvider(Color.White, Color.White), fontSize = 26.sp, fontWeight = FontWeight.Bold), maxLines = 1,
                )
            }
            Box(
                GlanceModifier.size(48.dp).background(Volt).cornerRadius(24.dp)
                    .clickable(actionStartActivity(MainActivity.startRecordingIntent(context))),
                contentAlignment = Alignment.Center,
            ) { Image(ImageProvider(R.drawable.ic_widget_play), context.getString(R.string.w_start), GlanceModifier.size(22.dp)) }
        }
        if (!small) {
            Spacer(GlanceModifier.height(12.dp))
            LinearProgressIndicator(
                progress = if (goal > 0) (meters / goal).toFloat().coerceIn(0f, 1f) else 0f,
                modifier = GlanceModifier.fillMaxWidth().height(8.dp).cornerRadius(4.dp),
                color = ColorProvider(Volt, Volt), backgroundColor = ColorProvider(Raised, Raised),
            )
            Spacer(GlanceModifier.height(6.dp))
            Text(
                context.getString(R.string.w_goal, Formatters.distance(goal, units).removeSuffix(".00"), unit),
                style = TextStyle(color = ColorProvider(Muted, Muted), fontSize = 12.sp),
            )
        }
    }
}

@Composable
private fun LiveContent(live: LiveSession, units: UnitSystem) {
    val context = LocalContext.current
    val unit = context.getString(if (units == UnitSystem.METRIC) R.string.w_km else R.string.w_mi)
    val paused = live.status == SessionStatus.PAUSED
    Row(
        GlanceModifier.fillMaxSize().background(Volt).cornerRadius(24.dp).padding(16.dp)
            .clickable(actionStartActivity(Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_RECORD, true).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP))),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(GlanceModifier.defaultWeight()) {
            Text(
                context.getString(
                    when (live.status) {
                        SessionStatus.PAUSED -> R.string.w_paused
                        SessionStatus.AUTO_PAUSED -> R.string.w_auto_paused
                        SessionStatus.ACQUIRING -> R.string.w_acquiring
                        else -> R.string.w_recording
                    },
                ),
                style = TextStyle(color = ColorProvider(Ink, Ink), fontSize = 12.sp),
            )
            Text(
                "${Formatters.distance(live.distanceMeters, units)} $unit · ${Formatters.duration(live.movingTimeMs)}",
                style = TextStyle(color = ColorProvider(Ink, Ink), fontSize = 22.sp, fontWeight = FontWeight.Bold), maxLines = 1,
            )
        }
        Spacer(GlanceModifier.width(8.dp))
        Box(
            GlanceModifier.size(48.dp).background(Ink).cornerRadius(24.dp).clickable(actionRunCallback<TogglePauseAction>()),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                ImageProvider(if (paused) R.drawable.ic_widget_play else R.drawable.ic_widget_pause),
                context.getString(if (paused) R.string.w_resume else R.string.w_pause), GlanceModifier.size(22.dp),
            )
        }
    }
}

class TogglePauseAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val ep = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java)
        if (ep.bus().state.value.status == SessionStatus.PAUSED) ep.controller().resume() else ep.controller().pause()
    }
}

class MasarWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MasarWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetRefreshWorker.schedule(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WidgetRefreshWorker.cancel(context)
    }
}

/**
 * Redraws the widget just after midnight: the weekly total rolls over on a new week and a live
 * card left behind by a killed process goes back to the goal card (the process starting is
 * itself enough, [WidgetUpdater] redraws on start).
 */
class WidgetRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        runCatching { MasarWidget().updateAll(applicationContext) }
        return Result.success()
    }

    companion object {
        private const val NAME = "widget-midnight"

        fun schedule(context: Context) {
            val now = ZonedDateTime.now()
            val next = now.toLocalDate().plusDays(1).atStartOfDay(now.zone).plusMinutes(1)
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<WidgetRefreshWorker>(1, TimeUnit.DAYS)
                    .setInitialDelay(Duration.between(now, next))
                    .build(),
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(NAME)
        }
    }
}

/** Refreshes the widget when the week's total or the live numbers visibly change (≤ every 15 s while recording). */
@Singleton
class WidgetUpdater @Inject constructor(
    @ApplicationContext private val context: Context,
    private val bus: LiveSessionBus,
    private val workouts: WorkoutRepository,
    private val settings: SettingsRepository,
    @AppScope private val scope: CoroutineScope,
) {
    private var job: Job? = null

    @OptIn(kotlinx.coroutines.FlowPreview::class)
    fun start() {
        if (job != null) return
        job = scope.launch {
            combine(
                bus.state.map { Triple(it.isActive, it.status, (it.distanceMeters / 100).toInt() to it.movingTimeMs / 15_000) },
                workouts.observeTotals(),
                settings.settings.map { it.units to it.weeklyGoalMeters },
            ) { a, b, c -> Triple(a, b, c) }
                .distinctUntilChanged()
                .debounce(500)
                .collect {
                    if (GlanceAppWidgetManager(context).getGlanceIds(MasarWidget::class.java).isNotEmpty()) {
                        WidgetRefreshWorker.schedule(context)
                        runCatching { MasarWidget().updateAll(context) }
                    }
                }
        }
    }
}
