package com.fourat.masar.core.tracking

import com.fourat.masar.core.model.Sport
import com.fourat.masar.core.model.TrackPoint
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToLong

/** GPX 1.1 writer with Garmin's TrackPointExtension for heart rate, readable by Strava and Komoot. */
object Gpx {
    fun write(name: String, sport: Sport, startTimeMs: Long, points: List<TrackPoint>): String =
        buildString { writeTo(this, name, sport, startTimeMs, points) }

    /** Writes point by point, so a ten-hour ride never sits in memory as one string. */
    fun writeTo(out: Appendable, name: String, sport: Sport, startTimeMs: Long, points: List<TrackPoint>) {
        val time = IsoTime(out)
        val title = escape(name)
        out.append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
        out.append(
            """<gpx version="1.1" creator="Masar" xmlns="http://www.topografix.com/GPX/1/1" """ +
                """xmlns:gpxtpx="http://www.garmin.com/xmlschemas/TrackPointExtension/v1" """ +
                """xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" """ +
                """xsi:schemaLocation="http://www.topografix.com/GPX/1/1 http://www.topografix.com/GPX/1/1/gpx.xsd">""",
        ).append('\n')
        out.append("  <metadata><name>").append(title).append("</name><time>")
        time.write(startTimeMs)
        out.append("</time></metadata>\n")
        out.append("  <trk>\n    <name>").append(title).append("</name>\n")
        out.append("    <type>").append(type(sport)).append("</type>\n")
        var segment: Int? = null
        for (p in points.inSegmentOrder()) {
            if (p.segment != segment) {
                if (segment != null) out.append("    </trkseg>\n")
                out.append("    <trkseg>\n")
                segment = p.segment
            }
            out.append("      <trkpt lat=\"")
            out.decimal(p.latitude, 7)
            out.append("\" lon=\"")
            out.decimal(p.longitude, 7)
            out.append("\">")
            p.altitude?.takeIf { it.isFinite() }?.let {
                out.append("<ele>")
                out.decimal(it, 1)
                out.append("</ele>")
            }
            out.append("<time>")
            time.write(p.timeMs)
            out.append("</time>")
            p.heartRate?.let {
                out.append("<extensions><gpxtpx:TrackPointExtension><gpxtpx:hr>").append(it.toString())
                out.append("</gpxtpx:hr></gpxtpx:TrackPointExtension></extensions>")
            }
            out.append("</trkpt>\n")
        }
        if (segment != null) out.append("    </trkseg>\n")
        out.append("  </trk>\n</gpx>\n")
    }

    private fun type(sport: Sport) = when (sport) {
        Sport.RUN -> "running"
        Sport.RIDE -> "cycling"
        Sport.WALK -> "walking"
    }

    /** Recorded tracks already come segment by segment; only a list that does not is sorted. */
    private fun List<TrackPoint>.inSegmentOrder(): List<TrackPoint> =
        if ((1 until size).all { this[it - 1].segment <= this[it].segment }) this else sortedBy { it.segment }

    /** String.format is the slow part of a large export: this writes the same digits without it. */
    private fun Appendable.decimal(value: Double, decimals: Int) {
        var scale = 1L
        repeat(decimals) { scale *= 10 }
        val scaled = (abs(value) * scale).roundToLong()
        if (value < 0 && scaled != 0L) append('-')
        append((scaled / scale).toString()).append('.')
        padded(scaled % scale, decimals)
    }

    private fun Appendable.padded(value: Long, width: Int) {
        val digits = value.toString()
        repeat(width - digits.length) { append('0') }
        append(digits)
    }

    /** UTC time to the second. The date only changes at midnight, so it is built once per day. */
    private class IsoTime(private val out: Appendable) {
        private var day = Long.MIN_VALUE
        private var date = ""

        fun write(ms: Long) {
            val seconds = Math.floorDiv(ms, 1000L)
            val newDay = Math.floorDiv(seconds, DAY_S)
            if (newDay != day) { day = newDay; date = LocalDate.ofEpochDay(newDay).toString() }
            val s = Math.floorMod(seconds, DAY_S)
            out.append(date).append('T')
            out.padded(s / 3600, 2)
            out.append(':')
            out.padded(s % 3600 / 60, 2)
            out.append(':')
            out.padded(s % 60, 2)
            out.append('Z')
        }
    }

    private const val DAY_S = 86_400L

    /** Escapes markup and drops what XML 1.0 forbids (control characters, half an emoji): one would make the file unreadable. */
    private fun escape(s: String) = buildString(s.length) {
        s.forEachIndexed { i, c ->
            when {
                c == '&' -> append("&amp;")
                c == '<' -> append("&lt;")
                c == '>' -> append("&gt;")
                c == '"' -> append("&quot;")
                c < ' ' && c != '\t' && c != '\n' && c != '\r' -> Unit
                c == '\uFFFE' || c == '\uFFFF' -> Unit
                c.isHighSurrogate() -> if (s.getOrNull(i + 1)?.isLowSurrogate() == true) append(c)
                c.isLowSurrogate() -> if (s.getOrNull(i - 1)?.isHighSurrogate() == true) append(c)
                else -> append(c)
            }
        }
    }
}
