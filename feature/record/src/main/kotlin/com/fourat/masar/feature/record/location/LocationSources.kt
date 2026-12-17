package com.fourat.masar.feature.record.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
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
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/** Where fixes come from: real GPS, or the route simulator for demos and emulators. */
interface LocationSource {
    /** The clock the samples are stamped with. */
    fun now(): Long
    fun updates(request: SamplingRequest): Flow<LocationSample>
}

@Singleton
class FusedLocationSource @Inject constructor(@ApplicationContext context: Context) : LocationSource {
    private val client = LocationServices.getFusedLocationProviderClient(context)

    override fun now(): Long = System.currentTimeMillis()

    @SuppressLint("MissingPermission") // callers check ACCESS_FINE_LOCATION first
    override fun updates(request: SamplingRequest): Flow<LocationSample> = callbackFlow {
        val req = LocationRequest.Builder(
            if (request.highAccuracy) Priority.PRIORITY_HIGH_ACCURACY else Priority.PRIORITY_BALANCED_POWER_ACCURACY,
            request.intervalMs,
        )
            .setMinUpdateIntervalMillis(request.minIntervalMs)
            .setMinUpdateDistanceMeters(request.minDistanceM)
            .setWaitForAccurateLocation(false)
            .build()
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.locations.forEach { trySend(it.toSample()) }
            }
        }
        client.requestLocationUpdates(req, callback, Looper.getMainLooper())
        awaitClose { client.removeLocationUpdates(callback) }
    }

    @SuppressLint("MissingPermission")
    suspend fun lastKnown(): LatLng? = runCatching { client.lastLocation.await() }.getOrNull()?.let { LatLng(it.latitude, it.longitude) }
}

/**
 * Stamps a fix with wall-clock time derived from its age on the monotonic clock, so a phone whose
 * clock disagrees with GPS time still gets consistent moving times.
 */
internal fun Location.toSample(): LocationSample {
    val ageMs = (SystemClock.elapsedRealtimeNanos() - elapsedRealtimeNanos) / 1_000_000
    return LocationSample(
        timeMs = System.currentTimeMillis() - ageMs.coerceAtLeast(0),
        latitude = latitude,
        longitude = longitude,
        accuracy = if (hasAccuracy()) accuracy else 50f,
        altitude = if (hasAltitude()) altitude else null,
        verticalAccuracy = if (hasVerticalAccuracy()) verticalAccuracyMeters else null,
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
    private val wallStart = System.currentTimeMillis()
    private val virtualStart = maxOf(wallStart, virtualStartMs)
    private val iterator = RouteSimulator(sport = sport, laps = if (sport == Sport.RIDE) 3.0 else 1.2)
        .samples(virtualStart + 1_500, 1_000, fromDistance).iterator()

    override fun now(): Long = virtualStart + ((System.currentTimeMillis() - wallStart) * speedFactor).toLong()

    override fun updates(request: SamplingRequest): Flow<LocationSample> = flow {
        while (iterator.hasNext()) {
            val next = iterator.next()
            val wait = ((next.timeMs - now()) / speedFactor).toLong()
            if (wait > 0) delay(wait)
            emit(next)
        }
    }
}
