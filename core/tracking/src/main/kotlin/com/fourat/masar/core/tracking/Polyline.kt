package com.fourat.masar.core.tracking

import com.fourat.masar.core.model.LatLng
import kotlin.math.roundToLong

/** Google's encoded polyline format (precision 1e-5): compact route storage for list thumbnails. */
object Polyline {
    fun encode(points: List<LatLng>): String {
        val sb = StringBuilder()
        var lastLat = 0L
        var lastLon = 0L
        for (p in points) {
            val lat = (p.latitude * 1e5).roundToLong()
            val lon = (p.longitude * 1e5).roundToLong()
            write(lat - lastLat, sb)
            write(lon - lastLon, sb)
            lastLat = lat; lastLon = lon
        }
        return sb.toString()
    }

    private fun write(value: Long, sb: StringBuilder) {
        var v = if (value < 0) (value shl 1).inv() else value shl 1
        while (v >= 0x20) {
            sb.append(((0x20 or (v and 0x1f).toInt()) + 63).toChar())
            v = v shr 5
        }
        sb.append((v + 63).toInt().toChar())
    }

    /** A string cut in the middle of a point yields the whole points before the cut. */
    fun decode(encoded: String): List<LatLng> {
        val out = ArrayList<LatLng>(encoded.length / 4)
        var lat = 0L
        var lon = 0L
        var value = 0L
        var shift = 0
        var readingLongitude = false
        for (ch in encoded) {
            val b = ch.code - 63
            value = value or ((b and 0x1f).toLong() shl shift)
            shift += 5
            if (b >= 0x20) continue
            val delta = if (value and 1L != 0L) (value shr 1).inv() else value shr 1
            value = 0
            shift = 0
            if (readingLongitude) {
                lon += delta
                out += LatLng(lat / 1e5, lon / 1e5)
            } else {
                lat += delta
            }
            readingLongitude = !readingLongitude
        }
        return out
    }

    /**
     * Douglas–Peucker simplification with a tolerance in metres. When more than [maxPoints] would
     * remain, the tolerance grows until they fit: a ten-hour ride is drawn as small as a short run,
     * so its thumbnail needs no more points.
     */
    fun simplify(points: List<LatLng>, toleranceMeters: Double, maxPoints: Int = Int.MAX_VALUE): List<LatLng> {
        if (points.size < 3) return points
        val proj = LocalProjection(points[0].latitude, points[0].longitude)
        val xs = DoubleArray(points.size) { proj.toEast(points[it].longitude) }
        val ys = DoubleArray(points.size) { proj.toNorth(points[it].latitude) }
        var tolerance = toleranceMeters
        var keep = kept(xs, ys, tolerance)
        while (tolerance > 0 && keep.count { it } > maxOf(maxPoints, 2)) {
            tolerance *= 1.5
            keep = kept(xs, ys, tolerance)
        }
        return points.filterIndexed { i, _ -> keep[i] }
    }

    private fun kept(xs: DoubleArray, ys: DoubleArray, toleranceMeters: Double): BooleanArray {
        val keep = BooleanArray(xs.size)
        keep[0] = true; keep[xs.size - 1] = true
        val tolerance2 = toleranceMeters * toleranceMeters
        val stack = ArrayDeque<Pair<Int, Int>>()
        stack.addLast(0 to xs.size - 1)
        while (stack.isNotEmpty()) {
            val (a, b) = stack.removeLast()
            var maxD2 = 0.0
            var idx = -1
            for (k in a + 1 until b) {
                val d2 = segmentDistance2(xs[k], ys[k], xs[a], ys[a], xs[b], ys[b])
                if (d2 > maxD2) { maxD2 = d2; idx = k }
            }
            if (idx >= 0 && maxD2 > tolerance2) {
                keep[idx] = true
                stack.addLast(a to idx)
                stack.addLast(idx to b)
            }
        }
        return keep
    }

    /**
     * Squared distance from P to the segment AB. Not to the endless line through A and B: on an
     * out-and-back route the turning point lies on that line, far beyond both ends.
     */
    private fun segmentDistance2(px: Double, py: Double, ax: Double, ay: Double, bx: Double, by: Double): Double {
        val dx = bx - ax
        val dy = by - ay
        val len2 = dx * dx + dy * dy
        val t = if (len2 == 0.0) 0.0 else (((px - ax) * dx + (py - ay) * dy) / len2).coerceIn(0.0, 1.0)
        val ex = px - (ax + t * dx)
        val ey = py - (ay + t * dy)
        return ex * ex + ey * ey
    }
}
