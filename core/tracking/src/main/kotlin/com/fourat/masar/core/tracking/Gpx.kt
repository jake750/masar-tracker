package com.fourat.masar.core.tracking

import com.fourat.masar.core.model.Sport
import com.fourat.masar.core.model.TrackPoint
import java.time.Instant
import java.time.format.DateTimeFormatter

/** GPX 1.1 writer with Garmin's TrackPointExtension for heart rate, readable by Strava and Komoot. */
object Gpx {
    fun write(name: String, sport: Sport, startTimeMs: Long, points: List<TrackPoint>): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
        append(
            """<gpx version="1.1" creator="Masar" xmlns="http://www.topografix.com/GPX/1/1" """ +
                """xmlns:gpxtpx="http://www.garmin.com/xmlschemas/TrackPointExtension/v1" """ +
                """xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" """ +
                """xsi:schemaLocation="http://www.topografix.com/GPX/1/1 http://www.topografix.com/GPX/1/1/gpx.xsd">""",
        ).append('\n')
        append("  <metadata><name>").append(escape(name)).append("</name><time>").append(iso(startTimeMs)).append("</time></metadata>\n")
        append("  <trk>\n    <name>").append(escape(name)).append("</name>\n")
        append("    <type>").append(sport.name.lowercase().let { if (it == "ride") "cycling" else if (it == "run") "running" else "walking" }).append("</type>\n")
        points.groupBy { it.segment }.toSortedMap().values.forEach { seg ->
            append("    <trkseg>\n")
            seg.forEach { p ->
                append("      <trkpt lat=\"").append("%.7f".format(java.util.Locale.ROOT, p.latitude))
                append("\" lon=\"").append("%.7f".format(java.util.Locale.ROOT, p.longitude)).append("\">")
                p.altitude?.let { append("<ele>").append("%.1f".format(java.util.Locale.ROOT, it)).append("</ele>") }
                append("<time>").append(iso(p.timeMs)).append("</time>")
                p.heartRate?.let {
                    append("<extensions><gpxtpx:TrackPointExtension><gpxtpx:hr>").append(it)
                    append("</gpxtpx:hr></gpxtpx:TrackPointExtension></extensions>")
                }
                append("</trkpt>\n")
            }
            append("    </trkseg>\n")
        }
        append("  </trk>\n</gpx>\n")
    }

    private fun iso(ms: Long) = DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(ms).with(java.time.temporal.ChronoField.MILLI_OF_SECOND, 0))

    private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
