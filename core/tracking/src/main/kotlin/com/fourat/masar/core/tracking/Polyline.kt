package com.fourat.masar.core.tracking

import com.fourat.masar.core.model.LatLng
import kotlin.math.abs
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

    fun decode(encoded: String): List<LatLng> {
        val out = ArrayList<LatLng>()
        var index = 0
        var lat = 0L
        var lon = 0L
        while (index < encoded.length) {
            val (dLat, i1) = read(encoded, index)
            val (dLon, i2) = read(encoded, i1)
            index = i2
            lat += dLat; lon += dLon
            out += LatLng(lat / 1e5, lon / 1e5)
        }
        return out
    }

    private fun read(s: String, start: Int): Pair<Long, Int> {
        var result = 0L
        var shift = 0
        var i = start
        while (i < s.length) {
            val b = s[i++].code - 63
            result = result or ((b and 0x1f).toLong() shl shift)
            shift += 5
            if (b < 0x20) break
        }
        val value = if (result and 1L != 0L) (result shr 1).inv() else result shr 1
        return value to i
    }

    /** Douglas–Peucker simplification with a tolerance in metres. */
    fun simplify(points: List<LatLng>, toleranceMeters: Double): List<LatLng> {
        if (points.size < 3) return points
        val proj = LocalProjection(points[0].latitude, points[0].longitude)
        val xs = DoubleArray(points.size) { proj.toEast(points[it].longitude) }
        val ys = DoubleArray(points.size) { proj.toNorth(points[it].latitude) }
        val keep = BooleanArray(points.size)
        keep[0] = true; keep[points.size - 1] = true
        val stack = ArrayDeque<Pair<Int, Int>>()
        stack.addLast(0 to points.size - 1)
        while (stack.isNotEmpty()) {
            val (a, b) = stack.removeLast()
            var maxD = 0.0
            var idx = -1
            for (k in a + 1 until b) {
                val d = perpendicular(xs[k], ys[k], xs[a], ys[a], xs[b], ys[b])
                if (d > maxD) { maxD = d; idx = k }
            }
            if (idx >= 0 && maxD > toleranceMeters) {
                keep[idx] = true
                stack.addLast(a to idx)
                stack.addLast(idx to b)
            }
        }
        return points.filterIndexed { i, _ -> keep[i] }
    }

    private fun perpendicular(px: Double, py: Double, ax: Double, ay: Double, bx: Double, by: Double): Double {
        val dx = bx - ax
        val dy = by - ay
        val len2 = dx * dx + dy * dy
        if (len2 == 0.0) return kotlin.math.hypot(px - ax, py - ay)
        return abs(dy * px - dx * py + bx * ay - by * ax) / kotlin.math.sqrt(len2)
    }
}
