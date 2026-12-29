package com.fourat.masar.feature.record.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.content.getSystemService
import com.fourat.masar.core.designsystem.R as DsR
import com.fourat.masar.core.designsystem.format.Formatters
import com.fourat.masar.core.model.LiveSession
import com.fourat.masar.core.model.SessionStatus
import com.fourat.masar.core.model.Sport
import com.fourat.masar.core.model.UnitSystem
import com.fourat.masar.feature.record.R

internal object TrackingNotifications {
    const val CHANNEL = "recording"
    const val ALERTS = "recording_alerts"
    const val ID = 41
    const val ID_ALERT = 42
    const val EXTRA_OPEN_RECORD = "open_record"

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService<NotificationManager>() ?: return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.notif_channel), NotificationManager.IMPORTANCE_LOW).apply {
                description = context.getString(R.string.notif_channel_desc)
                setShowBadge(false)
            },
        )
        nm.createNotificationChannel(NotificationChannel(ALERTS, context.getString(R.string.notif_alerts_channel), NotificationManager.IMPORTANCE_HIGH))
    }

    fun openApp(context: Context): PendingIntent {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)!!
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(EXTRA_OPEN_RECORD, true)
        return PendingIntent.getActivity(context, 1, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun serviceAction(context: Context, action: String, code: Int) = PendingIntent.getService(
        context, code, Intent(context, TrackingService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun build(context: Context, s: LiveSession, units: UnitSystem, nowMs: Long): Notification {
        val sportName = context.getString(
            when (s.sport) { Sport.RUN -> DsR.string.sport_run; Sport.RIDE -> DsR.string.sport_ride; Sport.WALK -> DsR.string.sport_walk },
        )
        val unit = context.getString(if (units == UnitSystem.METRIC) DsR.string.unit_km else DsR.string.unit_mi)
        val title = context.getString(R.string.notif_title, sportName, Formatters.distance(s.distanceMeters, units), unit)
        val paceUnit = context.getString(
            when {
                s.sport.showsPace && units == UnitSystem.METRIC -> DsR.string.unit_pace_km
                s.sport.showsPace -> DsR.string.unit_pace_mi
                units == UnitSystem.METRIC -> DsR.string.unit_kmh
                else -> DsR.string.unit_mph
            },
        )
        val ticking = s.status == SessionStatus.RECORDING || s.status == SessionStatus.ACQUIRING
        val text = when (s.status) {
            SessionStatus.PAUSED -> context.getString(R.string.notif_paused) + " · " + Formatters.duration(s.movingTimeMs)
            SessionStatus.AUTO_PAUSED -> context.getString(R.string.record_status_auto_paused) + " · " + Formatters.duration(s.movingTimeMs)
            SessionStatus.ACQUIRING -> context.getString(R.string.record_status_acquiring)
            else -> Formatters.primarySpeed(s.sport, s.currentSpeed, units) + " " + paceUnit + "  ·  " +
                s.heartRate?.let { "$it ${context.getString(DsR.string.unit_bpm)}" }.orEmpty()
        }.trim().trimEnd('·').trim()
        val b = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_masar)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openApp(context))
            .setColor(0xFFD4FF3A.toInt())
        // The system chronometer ticks the moving time without waking us every second; it only runs
        // while the moving clock does.
        if (ticking) b.setUsesChronometer(true).setShowWhen(true).setWhen(nowMs - s.movingTimeMs)
        else b.setUsesChronometer(false).setShowWhen(false)
        when (s.status) {
            SessionStatus.PAUSED -> {
                b.addAction(0, context.getString(R.string.record_resume), serviceAction(context, TrackingService.ACTION_RESUME, 11))
                // Finishing stays a deliberate hold on the record screen; the button takes you there.
                b.addAction(0, context.getString(R.string.notif_finish), openApp(context))
            }
            SessionStatus.FINISHED, SessionStatus.IDLE -> Unit
            else -> b.addAction(0, context.getString(R.string.record_pause), serviceAction(context, TrackingService.ACTION_PAUSE, 10))
        }
        return b.build()
    }

    fun alert(context: Context, title: String, body: String): Notification =
        NotificationCompat.Builder(context, ALERTS)
            .setSmallIcon(R.drawable.ic_stat_masar)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openApp(context))
            .build()
}
