package com.fourat.masar.core.map

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.fourat.masar.core.tracking.LocalProjection
import com.fourat.masar.core.tracking.Polyline
import kotlin.math.max

/**
 * The route's shape without a map: cheap enough for every row of a long list (no tiles, no GL
 * context), and it is what people recognise their runs by anyway.
 */
@Composable
fun RouteThumbnail(polyline: String, color: Color, modifier: Modifier = Modifier, casing: Color = Color.Transparent) {
    val pts = remember(polyline) {
        val ll = Polyline.decode(polyline)
        if (ll.size < 2) emptyList() else {
            val proj = LocalProjection(ll[0].latitude, ll[0].longitude)
            ll.map { Offset(proj.toEast(it.longitude).toFloat(), -proj.toNorth(it.latitude).toFloat()) }
        }
    }
    Canvas(modifier) {
        if (pts.size < 2) return@Canvas
        val minX = pts.minOf { it.x }; val maxX = pts.maxOf { it.x }
        val minY = pts.minOf { it.y }; val maxY = pts.maxOf { it.y }
        val pad = 6.dp.toPx()
        val scale = minOf((size.width - 2 * pad) / max(maxX - minX, 1f), (size.height - 2 * pad) / max(maxY - minY, 1f))
        val ox = (size.width - (maxX - minX) * scale) / 2
        val oy = (size.height - (maxY - minY) * scale) / 2
        val path = Path()
        pts.forEachIndexed { i, p ->
            val x = ox + (p.x - minX) * scale
            val y = oy + (p.y - minY) * scale
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        if (casing != Color.Transparent) drawPath(path, casing, style = Stroke(5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(path, color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        val start = pts.first()
        drawCircle(color, 3.dp.toPx(), Offset(ox + (start.x - minX) * scale, oy + (start.y - minY) * scale))
    }
}
