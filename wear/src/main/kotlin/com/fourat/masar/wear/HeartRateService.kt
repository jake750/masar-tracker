package com.fourat.masar.wear

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import androidx.health.services.client.HealthServices
import androidx.health.services.client.MeasureCallback
import androidx.health.services.client.data.Availability
import androidx.health.services.client.data.DataPointContainer
import androidx.health.services.client.data.DataType
import androidx.health.services.client.data.DeltaDataType
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import androidx.wear.ongoing.OngoingActivity
import androidx.wear.ongoing.Status
import com.fourat.masar.core.model.HeartRateBatch
import com.fourat.masar.core.model.HeartRateSample
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Runs on the watch while the phone records: measures heart rate with Health Services and sends
 * it to the phone in 5-second batches (one message instead of one per beat saves both radios).
 * It is a foreground service with an Ongoing Activity, so the workout shows on the watch face
 * and in the recents tile, and keeps measuring with the screen off.
 */
class HeartRateService : LifecycleService() {
    private val pending = mutableListOf<HeartRateSample>()

    private val callback = object : MeasureCallback {
        override fun onAvailabilityChanged(dataType: DeltaDataType<*, *>, availability: Availability) = Unit
        override fun onDataReceived(data: DataPointContainer) {
            val now = System.currentTimeMillis()
            data.getData(DataType.HEART_RATE_BPM).forEach { p ->
                val bpm = p.value.toInt()
                if (bpm in 30..230) synchronized(pending) { pending += HeartRateSample(now, bpm) }
                _bpm.value = bpm
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }
        if (!hasSensorPermission(this) || !startInForeground()) { stopSelf(); return START_NOT_STICKY }
        if (!running) {
            running = true
            HealthServices.getClient(this).measureClient.registerMeasureCallback(DataType.HEART_RATE_BPM, callback)
            val link = PhoneLink.get(this)
            link.attach()
            // The service follows the phone's session by itself: it stops when the phone
            // finishes or discards, whether or not the watch screen is on.
            lifecycleScope.launch {
                runCatching { link.refresh() }
                link.live.collect { if (!it.isActive) stopSelf() }
            }
            lifecycleScope.launch {
                while (isActive) {
                    delay(5_000)
                    val batch = synchronized(pending) { pending.toList().also { pending.clear() } }
                    if (batch.isNotEmpty()) link.sendHeartRate(HeartRateBatch(batch))
                }
            }
        }
        return START_STICKY
    }

    private fun startInForeground(): Boolean {
        val nm = getSystemService<NotificationManager>() ?: return false
        nm.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.channel_workout), NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val builder = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_masar)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.recording))
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setOngoing(true)
            .setContentIntent(open)
        OngoingActivity.Builder(applicationContext, NOTIFICATION_ID, builder)
            .setStaticIcon(R.drawable.ic_stat_masar)
            .setTouchIntent(open)
            .setStatus(Status.Builder().addTemplate(getString(R.string.recording)).build())
            .build()
            .apply(applicationContext)
        return try {
            ServiceCompat.startForeground(
                this, NOTIFICATION_ID, builder.build(),
                if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH else 0,
            )
            true
        } catch (e: Exception) {
            false
        }
    }

    override fun onDestroy() {
        if (running) {
            HealthServices.getClient(this).measureClient.unregisterMeasureCallbackAsync(DataType.HEART_RATE_BPM, callback)
            PhoneLink.get(this).detach()
        }
        running = false
        _bpm.value = null
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "workout"
        private const val NOTIFICATION_ID = 11
        private const val ACTION_STOP = "stop"

        @Volatile private var running = false
        private val _bpm = MutableStateFlow<Int?>(null)
        val bpm: StateFlow<Int?> = _bpm.asStateFlow()

        val sensorPermission: String
            get() = if (Build.VERSION.SDK_INT >= 36) "android.permission.health.READ_HEART_RATE" else Manifest.permission.BODY_SENSORS

        fun hasSensorPermission(context: Context) = ContextCompat.checkSelfPermission(context, sensorPermission) == PackageManager.PERMISSION_GRANTED

        fun start(context: Context) {
            if (running || !hasSensorPermission(context)) return
            runCatching { ContextCompat.startForegroundService(context, Intent(context, HeartRateService::class.java)) }
        }

        fun stop(context: Context) {
            if (!running) return
            runCatching { context.startService(Intent(context, HeartRateService::class.java).setAction(ACTION_STOP)) }
        }
    }
}
