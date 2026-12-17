package com.fourat.masar.app.wear

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.content.getSystemService
import com.fourat.masar.app.MainActivity
import com.fourat.masar.app.R
import com.fourat.masar.app.di.AppScope
import com.fourat.masar.core.data.session.LiveSessionBus
import com.fourat.masar.core.model.HeartRateBatch
import com.fourat.masar.core.model.LiveSession
import com.fourat.masar.core.model.SessionStatus
import com.fourat.masar.core.model.WearCommand
import com.fourat.masar.core.model.WearProtocol
import com.fourat.masar.feature.record.service.TrackingController
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import com.fourat.masar.core.data.repo.SettingsRepository
import com.fourat.masar.core.model.UnitSystem
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

internal val wearJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

/**
 * Phone → watch. Publishes the live session as one urgent DataItem, at most once a second and
 * only when the visible numbers change, so the watch can render without polling. Splits are
 * dropped from the payload (the watch never shows them) to keep each item tiny.
 */
@Singleton
class WearPublisher @Inject constructor(
    @ApplicationContext private val context: Context,
    private val bus: LiveSessionBus,
    private val settings: SettingsRepository,
    @AppScope private val scope: CoroutineScope,
) {
    private var job: Job? = null

    fun start() {
        if (job != null) return
        job = scope.launch {
            combine(
                bus.state.map { it.copy(splits = emptyList(), elapsedMs = it.elapsedMs / 1000 * 1000, movingTimeMs = it.movingTimeMs / 1000 * 1000) },
                settings.settings.map { it.units },
            ) { s, u -> s to u }
                .distinctUntilChanged()
                .collectLatest { (s, u) -> publish(s, u) }
        }
    }

    private suspend fun publish(session: LiveSession, units: UnitSystem) {
        runCatching {
            val request = PutDataMapRequest.create(WearProtocol.PATH_LIVE).apply {
                dataMap.putString("units", units.name)
                dataMap.putString(WearProtocol.KEY_PAYLOAD, wearJson.encodeToString(LiveSession.serializer(), session))
                dataMap.putLong("t", System.currentTimeMillis())
            }.asPutDataRequest().setUrgent()
            Wearable.getDataClient(context).putDataItem(request).await()
        } // No watch paired or Play services missing: nothing to do.
    }
}

/** Watch → phone: start/pause/resume/finish commands and heart-rate batches. */
@AndroidEntryPoint
class PhoneListenerService : WearableListenerService() {
    @Inject lateinit var controller: TrackingController
    @Inject lateinit var bus: LiveSessionBus

    override fun onMessageReceived(event: MessageEvent) {
        when (event.path) {
            WearProtocol.PATH_COMMAND -> {
                val cmd = runCatching { wearJson.decodeFromString(WearCommand.serializer(), event.data.decodeToString()) }.getOrNull() ?: return
                when (cmd) {
                    is WearCommand.Start -> {
                        if (bus.state.value.isActive) return
                        controller.start(cmd.sport)
                        if (controller.lastStartError != null) askToStart(this)
                    }
                    WearCommand.Pause -> controller.pause()
                    WearCommand.Resume -> controller.resume()
                    WearCommand.Finish -> if (bus.state.value.status != SessionStatus.IDLE) controller.finish()
                }
            }
            WearProtocol.PATH_HEART_RATE -> {
                val batch = runCatching { wearJson.decodeFromString(HeartRateBatch.serializer(), event.data.decodeToString()) }.getOrNull() ?: return
                batch.samples.forEach { controller.heartRate(it.bpm, it.timeMs) }
            }
        }
    }

    companion object {
        private const val CHANNEL = "watch"

        /**
         * Android 12+ won't let a background app start a location service. When the watch asks
         * to start while the phone app is closed, a high-priority notification lets the user
         * start it with one tap on the phone.
         */
        fun askToStart(context: Context) {
            val nm = context.getSystemService<NotificationManager>() ?: return
            nm.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.channel_watch), NotificationManager.IMPORTANCE_HIGH))
            val intent = Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_START, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            val pi = PendingIntent.getActivity(context, 7, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            nm.notify(
                77,
                NotificationCompat.Builder(context, CHANNEL)
                    .setSmallIcon(com.fourat.masar.feature.record.R.drawable.ic_stat_masar)
                    .setContentTitle(context.getString(R.string.watch_start_title))
                    .setContentText(context.getString(R.string.watch_start_body))
                    .setContentIntent(pi).setAutoCancel(true)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .build(),
            )
        }
    }
}
