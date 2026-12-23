package com.fourat.masar.feature.record.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.altitude.AltitudeConverter
import android.os.Build
import android.os.Looper
import android.os.SystemClock
import com.fourat.masar.core.model.LatLng
import com.fourat.masar.core.model.LocationSample
import com.fourat.masar.core.model.Sport
import com.fourat.masar.core.tracking.RouteSimulator
import com.fourat.masar.core.tracking.SamplingRequest
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/** Where fixes come from: real GPS, or the route simulator for demos and emulators. */
interface LocationSource {
    /** The clock the samples are stamped with. */
    fun now(): Long
    fun updates(request: SamplingRequest): Flow<LocationSample>

    /** Asks for the fixes the chip is still holding back (see [SamplingRequest.maxDelayMs]). */
    suspend fun flush() = Unit
}

/**
 * Session time: epoch milliseconds that advance with the monotonic clock. A user (or the network)
 * setting the wall clock back mid-run would otherwise make every later fix look older than the
 * last one, and the engine would refuse them all. [notBeforeMs] anchors a restored session after
 * its checkpoint even if the wall clock moved backwards while the process was dead.
 */
class SessionClock(notBeforeMs: Long = 0L) {
    private val anchorElapsed = SystemClock.elapsedRealtime()
    private val anchorWall = maxOf(System.currentTimeMillis(), notBeforeMs)

    fun now(): Long = anchorWall + (SystemClock.elapsedRealtime() - anchorElapsed)

    /** The session time of an event stamped on the monotonic clock (Location.elapsedRealtimeNanos). */
    fun ofElapsedNanos(nanos: Long): Long = anchorWall + (nanos / 1_000_000 - anchorElapsed)
}

@Singleton
class FusedLocationSource @Inject constructor(@ApplicationContext private val context: Context) : LocationSource {
    private val client = LocationServices.getFusedLocationProviderClient(context)

    @Volatile private var clock = SessionClock()

    /** Called once per (restored) session before the first update. */
    fun startClock(notBeforeMs: Long = 0L) { clock = SessionClock(notBeforeMs) }

    override fun now(): Long = clock.now()

    @SuppressLint("MissingPermission") // callers check ACCESS_FINE_LOCATION first
    override fun updates(request: SamplingRequest): Flow<LocationSample> = callbackFlow {
        val req = LocationRequest.Builder(
            if (request.highAccuracy) Priority.PRIORITY_HIGH_ACCURACY else Priority.PRIORITY_BALANCED_POWER_ACCURACY,
            request.intervalMs,
        )
            .setMinUpdateIntervalMillis(request.minIntervalMs)
            .setMinUpdateDistanceMeters(request.minDistanceM)
            .setWaitForAccurateLocation(false)
            .setMaxUpdateDelayMillis(request.maxDelayMs)
            .build()
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.locations.forEach { trySend(it) }
            }
        }
        client.requestLocationUpdates(req, callback, Looper.getMainLooper())
        awaitClose { client.removeLocationUpdates(callback) }
    }.map { location ->
        withMslAltitude(location)
        location.toSample(clock)
    }.flowOn(Dispatchers.Default)

    override suspend fun flush() { runCatching { client.flushLocations().await() } }

    private val altitudeConverter by lazy { if (Build.VERSION.SDK_INT >= 34) AltitudeConverter() else null }

    /**
     * GNSS altitude is height above the WGS84 ellipsoid, 35–45 m off sea level around Tunis. On
     * Android 14+ the platform geoid model converts it to mean sea level (shown in the app and
     * written to GPX). The conversion reads a small model from disk, hence the background thread.
     */
    private fun withMslAltitude(location: Location) {
        if (Build.VERSION.SDK_INT < 34 || !location.hasAltitude()) return
        runCatching { altitudeConverter?.addMslAltitudeToLocation(context, location) }
    }

    @SuppressLint("MissingPermission")
    suspend fun lastKnown(): LatLng? = runCatching { client.lastLocation.await() }.getOrNull()?.let { LatLng(it.latitude, it.longitude) }
}

/**
 * Stamps a fix on the session clock from its monotonic timestamp, so neither GPS time nor a wall
 * clock change can reorder fixes.
 */
internal fun Location.toSample(clock: SessionClock): LocationSample {
    return LocationSample(
        timeMs = clock.ofElapsedNanos(elapsedRealtimeNanos),
        latitude = latitude,
        longitude = longitude,
        accuracy = if (hasAccuracy()) accuracy else 50f,
        altitude = when {
            Build.VERSION.SDK_INT >= 34 && hasMslAltitude() -> mslAltitudeMeters
            hasAltitude() -> altitude
            else -> null
        },
        verticalAccuracy = when {
            Build.VERSION.SDK_INT >= 34 && hasMslAltitudeAccuracy() -> mslAltitudeAccuracyMeters
            hasVerticalAccuracy() -> verticalAccuracyMeters
            else -> null
        },
        speed = if (hasSpeed()) speed else null,
    )
}

/**
 * Replays the demo route in (optionally accelerated) real time. One instance serves one session:
 * its position survives sampling changes, and a restored session continues from where it was.
 */
class SimulatedLocationSource(
    sport: Sport,
    private val speedFactor: Double = 1.0,
    fromDistance: Double = 0.0,
    /** Where the virtual clock starts. A restored sped-up session passes its checkpoint time, which can be ahead of the wall clock. */
    virtualStartMs: Long = System.currentTimeMillis(),
) : LocationSource {
    private val elapsedStart = SystemClock.elapsedRealtime()
    private val virtualStart = maxOf(System.currentTimeMillis(), virtualStartMs)
    private val iterator = RouteSimulator(sport = sport, laps = if (sport == Sport.RIDE) 3.0 else 1.2)
        .samples(virtualStart + 1_500, 1_000, fromDistance).iterator()

    override fun now(): Long = virtualStart + ((SystemClock.elapsedRealtime() - elapsedStart) * speedFactor).toLong()

    override fun updates(request: SamplingRequest): Flow<LocationSample> = flow {
        while (iterator.hasNext()) {
            val next = iterator.next()
            val wait = ((next.timeMs - now()) / speedFactor).toLong()
            if (wait > 0) delay(wait)
            emit(next)
        }
    }
}
