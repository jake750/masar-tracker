package com.fourat.masar.feature.record.service

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.content.getSystemService
import com.fourat.masar.core.designsystem.format.Formatters
import com.fourat.masar.core.designsystem.format.Spoken
import com.fourat.masar.core.model.Split
import com.fourat.masar.core.model.Sport
import com.fourat.masar.core.model.UnitSystem
import com.fourat.masar.feature.record.R
import java.util.ArrayDeque

/**
 * Cadence from the hardware step counter (a low-power sensor that batches in hardware). Steps per
 * minute over a sliding 15 s window.
 */
internal class CadenceMeter(context: Context) : SensorEventListener {
    private val sensors = context.getSystemService<SensorManager>()
    private val sensor = sensors?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
    private val window = ArrayDeque<Pair<Long, Float>>()
    val available: Boolean get() = sensor != null

    fun start() {
        sensor?.let { sensors?.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL, 5_000_000) }
    }

    fun stop() {
        sensors?.unregisterListener(this)
        window.clear()
    }

    override fun onSensorChanged(event: SensorEvent) {
        val t = event.timestamp / 1_000_000
        window.addLast(t to event.values[0])
        while (window.size > 2 && t - window.first.first > 15_000) window.removeFirst()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private companion object { const val STALE_MS = 10_000L }

    /** null when there is not enough data yet, 0 once no step has arrived for [STALE_MS]. */
    fun cadence(): Int? {
        if (window.size < 2) return null
        // The step counter only reports when steps happen: a stopped runner sends nothing, so the
        // last window would otherwise be reported forever.
        if (SystemClock.elapsedRealtime() - window.last.first > STALE_MS) return 0
        val (t0, s0) = window.first
        val (t1, s1) = window.last
        val dt = (t1 - t0) / 60_000.0
        if (dt <= 0.05) return null
        return ((s1 - s0) / dt).toInt().coerceIn(0, 260)
    }
}

/** "Kilometre 3. Pace 5 minutes, 12 seconds." in the language of the app. */
internal fun splitAnnouncement(context: Context, split: Split, sport: Sport, units: UnitSystem): String {
    val metric = units == UnitSystem.METRIC
    val unitWord = context.getString(if (metric) R.string.record_split_unit_km else R.string.record_split_unit_mi)
    if (!sport.showsPace) {
        return context.getString(if (metric) R.string.announce_split_speed_km else R.string.announce_split_speed_mi, unitWord, split.index, Formatters.speed(split.speed, units))
    }
    val paceMs = if (split.speed > 0) (Formatters.splitLength(units) / split.speed * 1000).toLong() else 0
    return context.getString(R.string.announce_split, unitWord, split.index, Spoken.duration(paceMs, context.resources.configuration.locales[0]))
}

/** Spoken split announcements and a haptic double tap, so a split registers without looking. */
internal class SplitAnnouncer(private val context: Context) {
    private var tts: TextToSpeech? = null
    private var ready = false
    private val audio = context.getSystemService<AudioManager>()
    private val voice = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    /** Lowers the music for the length of the sentence instead of talking over it. */
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(voice).build()

    fun prepare() {
        if (tts != null) return
        tts = TextToSpeech(context) { status ->
            val engine = tts
            // Without a voice for the app's language the engine would read Arabic with English rules, or nothing: vibrate only.
            ready = status == TextToSpeech.SUCCESS && engine != null &&
                engine.setLanguage(context.resources.configuration.locales[0]) >= TextToSpeech.LANG_AVAILABLE
            if (ready) {
                engine?.setAudioAttributes(voice)
                engine?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit
                    override fun onDone(utteranceId: String?) = releaseFocus()

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) = releaseFocus()
                })
            }
        }
    }

    private fun releaseFocus() { audio?.abandonAudioFocusRequest(focus) }

    fun announce(split: Split, sport: Sport, units: UnitSystem, speak: Boolean) {
        vibrate()
        if (!speak || !ready) return
        audio?.requestAudioFocus(focus)
        val queued = tts?.speak(splitAnnouncement(context, split, sport, units), TextToSpeech.QUEUE_FLUSH, null, "split-${split.index}")
        if (queued != TextToSpeech.SUCCESS) releaseFocus()
    }

    private fun vibrate() {
        val v: Vibrator? = if (Build.VERSION.SDK_INT >= 31) context.getSystemService<VibratorManager>()?.defaultVibrator else @Suppress("DEPRECATION") context.getSystemService()
        v?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 60, 90, 60), -1))
    }

    fun release() {
        tts?.shutdown()
        releaseFocus()
        tts = null
        ready = false
    }
}
