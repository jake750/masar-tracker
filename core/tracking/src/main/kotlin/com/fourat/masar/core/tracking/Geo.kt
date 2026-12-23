package com.fourat.masar.core.tracking

import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

object Geo {
    const val EARTH_RADIUS = 6_371_008.8

    /** Great-circle distance in metres (haversine). Accurate to well under 0.5% for our ranges. */
    fun distance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val p1 = Math.toRadians(lat1)
        val p2 = Math.toRadians(lat2)
        val dp = p2 - p1
        val dl = Math.toRadians(lon2 - lon1)
        val a = sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)
        return 2 * EARTH_RADIUS * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }

    fun bearing(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val p1 = Math.toRadians(lat1)
        val p2 = Math.toRadians(lat2)
        val dl = Math.toRadians(lon2 - lon1)
        val y = sin(dl) * cos(p2)
        val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
        return (Math.toDegrees(atan2(y, x)) + 360) % 360
    }
}

/**
 * Equirectangular projection around a fixed origin: turns lat/lon into east/north metres.
 * Over the few kilometres of a session the error is negligible, and it lets the Kalman filter
 * work in a flat, metric space.
 */
class LocalProjection(private val originLat: Double, private val originLon: Double) {
    private val cosLat = cos(Math.toRadians(originLat))

    fun toEast(lon: Double): Double = Math.toRadians(wrap(lon - originLon)) * Geo.EARTH_RADIUS * cosLat
    fun toNorth(lat: Double): Double = Math.toRadians(lat - originLat) * Geo.EARTH_RADIUS
    fun toLat(north: Double): Double = originLat + Math.toDegrees(north / Geo.EARTH_RADIUS)
    fun toLon(east: Double): Double = wrap(originLon + Math.toDegrees(east / (Geo.EARTH_RADIUS * cosLat)))

    /** Longitudes jump from 180 to -180 at the date line (Fiji); a step across it is short, not a lap of the Earth. */
    private fun wrap(degrees: Double): Double = when {
        degrees > 180 -> degrees - 360
        degrees < -180 -> degrees + 360
        else -> degrees
    }
}
