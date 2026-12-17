package com.fourat.masar.core.tracking

import com.fourat.masar.core.model.LatLng
import com.fourat.masar.core.model.LocationSample
import com.fourat.masar.core.model.Sport
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Produces a realistic stream of raw GPS fixes along a real route, for demos, screenshots,
 * emulator runs and tests. It deliberately includes what real GPS does to a tracker: Gaussian
 * noise sized to the reported accuracy, a few wild jumps, a weak-signal stretch, a stop at a
 * crossing (to trigger auto-pause) and a gentle altitude profile.
 */
class RouteSimulator(
    private val route: List<LatLng> = DEMO_ROUTE,
    private val sport: Sport = Sport.RUN,
    /** Target speed in m/s (default ≈ 5:15 /km for runs). */
    private val speed: Double = defaultSpeed(sport),
    seed: Int = 7,
    private val noise: Boolean = true,
    /** Laps of the loop to run. */
    private val laps: Double = 1.2,
) {
    private val random = Random(seed)
    private val cumulative: DoubleArray
    val totalDistance: Double

    init {
        require(route.size >= 2)
        cumulative = DoubleArray(route.size)
        for (i in 1 until route.size) {
            cumulative[i] = cumulative[i - 1] + Geo.distance(route[i - 1].latitude, route[i - 1].longitude, route[i].latitude, route[i].longitude)
        }
        totalDistance = cumulative.last() * laps
    }

    /** Generates fixes every [intervalMs] from [startTimeMs] until the route is complete. */
    fun samples(startTimeMs: Long, intervalMs: Long = 1_000, fromDistance: Double = 0.0): Sequence<LocationSample> = sequence {
        var t = startTimeMs
        var travelled = fromDistance.coerceIn(0.0, totalDistance)
        var stopRemainingMs = 0L
        var stopped = fromDistance > totalDistance * 0.42
        val stopAt = totalDistance * 0.42
        var pace = speed
        while (travelled <= totalDistance) {
            val pos = positionAt(travelled % cumulative.last())
            val fraction = travelled / totalDistance
            val weak = noise && fraction in 0.62..0.66
            val accuracy = if (weak) 18f + random.nextFloat() * 10f else 3.5f + random.nextFloat() * 3f
            var lat = pos.latitude
            var lon = pos.longitude
            if (noise) {
                val (nx, ny) = gaussian(accuracy * 0.6)
                lat += Math.toDegrees(ny / Geo.EARTH_RADIUS)
                lon += Math.toDegrees(nx / (Geo.EARTH_RADIUS * cos(Math.toRadians(lat))))
                if (random.nextDouble() < 0.012) {
                    // A multipath jump: 60-150 m off, while the receiver still claims good accuracy.
                    val d = 60 + random.nextDouble() * 90
                    val a = random.nextDouble() * 2 * PI
                    lat += Math.toDegrees(d * sin(a) / Geo.EARTH_RADIUS)
                    lon += Math.toDegrees(d * cos(a) / (Geo.EARTH_RADIUS * cos(Math.toRadians(lat))))
                }
            }
            val altitude = 6.0 + 9.0 * sin(fraction * 2 * PI * 1.5) + (if (noise) gaussian(1.5).first else 0.0)
            yield(
                LocationSample(
                    timeMs = t,
                    latitude = lat,
                    longitude = lon,
                    accuracy = accuracy,
                    altitude = altitude,
                    verticalAccuracy = 6f,
                    speed = if (stopRemainingMs > 0) 0f else pace.toFloat(),
                ),
            )
            t += intervalMs
            if (!stopped && travelled >= stopAt) { stopped = true; stopRemainingMs = 25_000 }
            if (stopRemainingMs > 0) {
                stopRemainingMs -= intervalMs
            } else {
                // Small, smooth pace variation so the splits chart has something to show.
                pace = (speed * (1 + 0.06 * sin(travelled / 700.0) + (if (noise) (random.nextDouble() - 0.5) * 0.04 else 0.0)))
                travelled += pace * intervalMs / 1000.0
            }
        }
    }

    fun positionAt(distance: Double): LatLng {
        var lo = 0
        var hi = cumulative.size - 1
        while (lo < hi - 1) {
            val mid = (lo + hi) / 2
            if (cumulative[mid] <= distance) lo = mid else hi = mid
        }
        val seg = cumulative[hi] - cumulative[lo]
        val f = if (seg <= 0) 0.0 else ((distance - cumulative[lo]) / seg).coerceIn(0.0, 1.0)
        val a = route[lo]
        val b = route[hi]
        return LatLng(a.latitude + (b.latitude - a.latitude) * f, a.longitude + (b.longitude - a.longitude) * f)
    }

    private fun gaussian(sigma: Double): Pair<Double, Double> {
        val u1 = random.nextDouble().coerceAtLeast(1e-12)
        val u2 = random.nextDouble()
        val r = sqrt(-2 * ln(u1)) * sigma
        return r * cos(2 * PI * u2) to r * sin(2 * PI * u2)
    }

    companion object {
        fun defaultSpeed(sport: Sport) = when (sport) {
            Sport.RUN -> 3.2
            Sport.RIDE -> 7.5
            Sport.WALK -> 1.4
        }

        /** A 4.4 km loop around the Berges du Lac promenade in Tunis, routed on real footpaths (© OpenStreetMap contributors). */
        val DEMO_ROUTE: List<LatLng> by lazy { Polyline.decode(DEMO_POLYLINE) }

        private const val DEMO_POLYLINE = "cfy_F}yl}@_@tAMAIRSMkA}FKaAQ}@I_@SaAGWEOcAgFQ{@O_AQ{@Sy@a@qBc@cCSaAOy@Qy@s@wDHE_AoEEQG_@GYs@mEQFc@{BQ{@Oy@Oy@S}@iA{Fm@Pl@QS_A`@oAnKuDNGHEZKBAfAa@jEwA~Am@fAlFbBm@b@|BfBo@??b@`Cd@~BgBl@d@|BaBj@`AhFeBn@dAfFRbAP`ATfAr@\\z@Y\\|A?NN`@Px@Jn@dAnFfBfJbBm@b@|BdBm@d@bCVpAWqAoAd@CGEEGAG@EBCFAH?FuAf@aBh@cBj@aBl@}Af@MF}Ah@UMSIECu@jCGVGTYOICiAhE"
    }
}
