package com.fourat.masar.core.map

import com.fourat.masar.core.model.LatLng
import com.fourat.masar.core.tracking.Geo

/**
 * A run of consecutive points drawn as one line feature, [from]..[to] inclusive. [speedFraction]
 * is 0 (slowest 10 %) to 1 (fastest 10 %), or null when the route has no speeds.
 */
internal data class RoutePiece(val from: Int, val to: Int, val speedFraction: Float?)

/**
 * Splits a route into short pieces that never cross a segment break, each coloured by its own
 * average speed. About [maxPieces] pieces over the whole route: fine enough to show a sprint
 * finish, few enough for the map to draw instantly.
 */
internal fun routePieces(points: List<LatLng>, segments: List<Int>?, speeds: List<Double>?, maxPieces: Int = 240): List<RoutePiece> {
    if (points.size < 2) return emptyList()
    val seg = segments?.takeIf { it.size == points.size }
    val spd = speeds?.takeIf { it.size == points.size }
    val moving = spd?.filter { it > 0.3 }?.sorted().orEmpty()
    val lo = moving.getOrElse((moving.size * 0.1).toInt()) { 0.0 }
    val hi = moving.getOrElse((moving.size * 0.9).toInt()) { 1.0 }.coerceAtLeast(lo + 0.1)
    val step = if (spd == null) Int.MAX_VALUE else (points.size / maxPieces).coerceAtLeast(1)
    val out = ArrayList<RoutePiece>()
    var start = 0
    fun close(end: Int) {
        if (end > start) {
            val f = spd?.let { s -> ((s.subList(start, end + 1).average() - lo) / (hi - lo)).coerceIn(0.0, 1.0).toFloat() }
            out += RoutePiece(start, end, f)
        }
    }
    for (i in 1 until points.size) {
        val newSegment = seg != null && seg[i] != seg[i - 1]
        if (newSegment) {
            close(i - 1)
            start = i
        } else if (i - start >= step) {
            close(i)
            start = i // the next piece starts on this point, so the line stays continuous
        }
    }
    close(points.lastIndex)
    return out
}

/** The points after which the way was not recorded: each is joined to the next one by a dashed line. */
internal fun routeGaps(points: List<LatLng>, segments: List<Int>?): List<Int> {
    val seg = segments?.takeIf { it.size == points.size } ?: return emptyList()
    return (0 until points.lastIndex).filter { seg[it] != seg[it + 1] }
}

/** Length of the drawn line in metres (gaps between segments excluded); used by tests. */
internal fun drawnLength(points: List<LatLng>, pieces: List<RoutePiece>): Double = pieces.sumOf { p ->
    (p.from + 1..p.to).sumOf { Geo.distance(points[it - 1].latitude, points[it - 1].longitude, points[it].latitude, points[it].longitude) }
}
