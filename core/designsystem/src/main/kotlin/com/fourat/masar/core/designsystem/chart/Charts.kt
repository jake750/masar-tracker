package com.fourat.masar.core.designsystem.chart

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fourat.masar.core.designsystem.theme.LocalReducedMotion
import com.fourat.masar.core.designsystem.theme.MasarMotion
import com.fourat.masar.core.designsystem.theme.MasarTheme
import com.fourat.masar.core.designsystem.theme.NumeralFamily
import com.fourat.masar.core.designsystem.theme.PlexFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

/*
 * Charts follow one set of rules: thin marks, 4 dp rounded data-ends anchored to the baseline,
 * 2 dp gaps between bars, 2 dp lines, recessive grid, text in text inks (never the series colour),
 * a single y-axis, and tap or drag to inspect a value. Every chart has a text description for
 * TalkBack, so the numbers are reachable without sight.
 */

@Composable
private fun labelStyle(color: Color) = TextStyle(fontFamily = PlexFamily, fontSize = 11.sp, color = color)

@Composable
private fun valueStyle(color: Color) = TextStyle(fontFamily = NumeralFamily, fontSize = 15.sp, color = color, fontFeatureSettings = "tnum")

/**
 * Vertical bars (e.g. distance per day of the week). Bars grow from the baseline one after
 * another. [highlight] gets full colour; others are tinted so "today" stands out. A dashed
 * [reference] line can mark a target (e.g. daily share of the weekly goal).
 */
@Composable
fun BarChart(
    values: List<Double>,
    labels: List<String>,
    color: Color,
    valueText: (Double) -> String,
    description: String,
    modifier: Modifier = Modifier,
    highlight: Int? = null,
    reference: Double? = null,
    height: Dp = 160.dp,
) {
    val c = MasarTheme.colors
    val measurer = rememberTextMeasurer()
    val reduced = LocalReducedMotion.current
    val grow = remember(values.size) { List(values.size) { Animatable(if (reduced) 1f else 0f) } }
    LaunchedEffect(values) {
        grow.forEachIndexed { i, a ->
            launch {
                delay(i.coerceAtMost(MasarMotion.MAX_STAGGERED) * 40L)
                a.animateTo(1f, MasarMotion.soft())
            }
        }
    }
    var selected by remember(values) { mutableStateOf(highlight) }
    val haptics = LocalHapticFeedback.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val lStyle = labelStyle(c.onSurfaceMuted)
    val lStyleStrong = labelStyle(c.onBackground)
    val vStyle = valueStyle(c.onBackground)
    Canvas(
        modifier
            .fillMaxWidth()
            .height(height)
            .semantics { contentDescription = description }
            .pointerInput(values) {
                detectTapGestures { o ->
                    if (values.isEmpty()) return@detectTapGestures
                    val slot = size.width / values.size.toFloat()
                    var i = (o.x / slot).toInt().coerceIn(0, values.lastIndex)
                    if (rtl) i = values.lastIndex - i
                    selected = if (selected == i) highlight else i
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            },
    ) {
        if (values.isEmpty()) return@Canvas
        val labelH = 18.dp.toPx()
        val topPad = 26.dp.toPx()
        val plotH = size.height - labelH - topPad
        val maxV = max(values.max(), reference ?: 0.0).takeIf { it > 0 } ?: 1.0
        val slot = size.width / values.size
        val barW = (slot - 2.dp.toPx()).coerceAtMost(28.dp.toPx())
        val baseline = topPad + plotH
        // Recessive baseline only.
        drawLine(c.outline, Offset(0f, baseline), Offset(size.width, baseline), 1.dp.toPx())
        if (reference != null && reference > 0) {
            val y = baseline - (reference / maxV * plotH).toFloat()
            drawLine(c.onSurfaceFaint, Offset(0f, y), Offset(size.width, y), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
        }
        values.forEachIndexed { i, v ->
            val slotIndex = if (rtl) values.lastIndex - i else i
            val cx = slot * slotIndex + slot / 2
            val h = (v / maxV * plotH).toFloat() * grow.getOrNull(i)?.value.orZero()
            val isSel = i == selected
            val barColor = when {
                v <= 0 -> c.outline
                isSel || selected == null -> color
                else -> color.copy(alpha = 0.45f)
            }
            val minH = if (v > 0) 4.dp.toPx() else 3.dp.toPx()
            drawRoundTopBar(barColor, cx - barW / 2, baseline, barW, max(h, minH), 4.dp.toPx())
            val label = labels.getOrNull(i) ?: ""
            val lr = measurer.measure(label, if (isSel) lStyleStrong else lStyle)
            drawText(lr, topLeft = Offset(cx - lr.size.width / 2, baseline + 4.dp.toPx()))
            if (isSel && v > 0) {
                val vr = measurer.measure(valueText(v), vStyle)
                val x = (cx - vr.size.width / 2).coerceIn(0f, size.width - vr.size.width)
                drawText(vr, topLeft = Offset(x, baseline - max(h, minH) - vr.size.height - 4.dp.toPx()))
            }
        }
    }
}

private fun Float?.orZero() = this ?: 0f

private fun DrawScope.drawRoundTopBar(color: Color, left: Float, baseline: Float, width: Float, height: Float, radius: Float) {
    val r = radius.coerceAtMost(height / 2).coerceAtMost(width / 2)
    val path = Path().apply {
        moveTo(left, baseline)
        lineTo(left, baseline - height + r)
        quadraticTo(left, baseline - height, left + r, baseline - height)
        lineTo(left + width - r, baseline - height)
        quadraticTo(left + width, baseline - height, left + width, baseline - height + r)
        lineTo(left + width, baseline)
        close()
    }
    drawPath(path, color)
}

/**
 * Line + soft area (elevation profile, pace over distance, trends). Drag to scrub: a crosshair
 * and a value bubble follow the finger. Min and max are labelled on the axis; nothing else is.
 * [invertY] draws smaller values higher (pace: lower is faster).
 */
@Composable
fun AreaChart(
    xs: List<Double>,
    ys: List<Double>,
    color: Color,
    xText: (Double) -> String,
    yText: (Double) -> String,
    description: String,
    modifier: Modifier = Modifier,
    height: Dp = 140.dp,
    invertY: Boolean = false,
    fill: Boolean = true,
) {
    val c = MasarTheme.colors
    val measurer = rememberTextMeasurer()
    val reduced = LocalReducedMotion.current
    val reveal = remember(xs.size) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(xs.size) { reveal.animateTo(1f, MasarMotion.gentle()) }
    var scrubX by remember { mutableStateOf<Float?>(null) }
    val lStyle = labelStyle(c.onSurfaceMuted)
    val vStyle = valueStyle(c.onBackground)
    val haptics = LocalHapticFeedback.current
    Box(modifier.fillMaxWidth().height(height)) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(height)
                .semantics { contentDescription = description }
                .pointerInput(xs) {
                    detectHorizontalDragGestures(
                        onDragStart = { scrubX = it.x; haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
                        onDragEnd = { scrubX = null },
                        onDragCancel = { scrubX = null },
                    ) { change, _ -> scrubX = change.position.x }
                }
                .pointerInput(xs) { detectTapGestures(onPress = { scrubX = it.x; tryAwaitRelease(); scrubX = null }) },
        ) {
            if (xs.size < 2) return@Canvas
            val axisH = 18.dp.toPx()
            val top = 8.dp.toPx()
            val plotH = size.height - axisH - top
            val minX = xs.first(); val maxX = xs.last()
            val minY = ys.min(); val maxY = ys.max()
            val spanY = (maxY - minY).takeIf { it > 1e-9 } ?: 1.0
            val padY = spanY * 0.12
            fun px(x: Double) = ((x - minX) / (maxX - minX).coerceAtLeast(1e-9) * size.width).toFloat()
            fun py(y: Double): Float {
                val f = ((y - (minY - padY)) / (spanY + 2 * padY)).toFloat()
                return top + plotH * (if (invertY) f else 1 - f)
            }
            val line = Path()
            xs.indices.forEach { i -> if (i == 0) line.moveTo(px(xs[i]), py(ys[i])) else line.lineTo(px(xs[i]), py(ys[i])) }
            val clipW = size.width * reveal.value
            drawContext.canvas.save()
            drawContext.canvas.clipRect(0f, 0f, clipW, size.height)
            if (fill) {
                val area = Path().apply {
                    addPath(line)
                    lineTo(px(xs.last()), top + plotH)
                    lineTo(px(xs.first()), top + plotH)
                    close()
                }
                drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.32f), color.copy(alpha = 0.02f)), startY = top, endY = top + plotH))
            }
            drawPath(line, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawContext.canvas.restore()
            drawLine(c.outline, Offset(0f, top + plotH), Offset(size.width, top + plotH), 1.dp.toPx())
            // Axis: start and end x labels; max y label top-left.
            val a = measurer.measure(xText(minX), lStyle)
            drawText(a, topLeft = Offset(0f, top + plotH + 3.dp.toPx()))
            val b = measurer.measure(xText(maxX), lStyle)
            drawText(b, topLeft = Offset(size.width - b.size.width, top + plotH + 3.dp.toPx()))
            scrubX?.let { sx ->
                val x = sx.coerceIn(0f, size.width)
                val target = minX + (x / size.width) * (maxX - minX)
                val i = xs.indices.minByOrNull { kotlin.math.abs(xs[it] - target) } ?: return@let
                val p = Offset(px(xs[i]), py(ys[i]))
                drawLine(c.onSurfaceMuted, Offset(p.x, top), Offset(p.x, top + plotH), 1.dp.toPx())
                drawCircle(c.surface, 7.dp.toPx(), p)
                drawCircle(color, 5.dp.toPx(), p)
                val label = measurer.measure("${yText(ys[i])}  ·  ${xText(xs[i])}", vStyle)
                drawBubble(measurer, label.size, p, this@Canvas.size.width, c.surfaceRaised, c.outline)
                val bx = (p.x - label.size.width / 2).coerceIn(4.dp.toPx(), size.width - label.size.width - 4.dp.toPx())
                drawText(label, topLeft = Offset(bx, 2.dp.toPx()))
            }
        }
    }
}

private fun DrawScope.drawBubble(@Suppress("UNUSED_PARAMETER") m: TextMeasurer, textSize: androidx.compose.ui.unit.IntSize, p: Offset, width: Float, bg: Color, border: Color) {
    val padH = 8.dp.toPx()
    val w = textSize.width + padH * 2
    val h = textSize.height + 4.dp.toPx()
    val left = (p.x - w / 2).coerceIn(0f, width - w)
    drawRoundRect(bg, Offset(left, 0f), Size(w, h), CornerRadius(h / 2))
    drawRoundRect(border, Offset(left, 0f), Size(w, h), CornerRadius(h / 2), style = Stroke(1.dp.toPx()))
}

/** Tiny trend line for cards, no axes. */
@Composable
fun Sparkline(values: List<Double>, color: Color, modifier: Modifier = Modifier, strokeWidth: Dp = 2.dp) {
    Canvas(modifier) {
        if (values.size < 2) return@Canvas
        val minV = values.min(); val maxV = values.max()
        val span = (maxV - minV).takeIf { it > 1e-9 } ?: 1.0
        val stepX = size.width / (values.size - 1)
        val path = Path()
        values.forEachIndexed { i, v ->
            val x = i * stepX
            val y = size.height - ((v - minV) / span * size.height).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color, style = Stroke(strokeWidth.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        val lastY = size.height - ((values.last() - minV) / span * size.height).toFloat()
        drawCircle(color, strokeWidth.toPx() * 2, Offset(size.width, lastY))
    }
}

/** Horizontal meter used in split rows and challenge leaderboards. */
@Composable
fun Meter(fraction: Float, color: Color, modifier: Modifier = Modifier, track: Color = MasarTheme.colors.surfaceSunken, thickness: Dp = 10.dp) {
    val reduced = LocalReducedMotion.current
    val anim = remember { Animatable(if (reduced) fraction else 0f) }
    LaunchedEffect(fraction) { anim.animateTo(fraction.coerceIn(0f, 1f), MasarMotion.soft()) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(modifier.fillMaxWidth().height(thickness)) {
        val r = CornerRadius(size.height / 2)
        drawRoundRect(track, cornerRadius = r)
        val w = (size.width * anim.value).coerceAtLeast(if (fraction > 0) size.height else 0f)
        drawRoundRect(color, topLeft = Offset(if (rtl) size.width - w else 0f, 0f), size = Size(w, size.height), cornerRadius = r)
    }
}

/** Downsample long series for drawing (keeps first/last, even spacing). */
fun <T> List<T>.thin(maxPoints: Int): List<T> {
    if (size <= maxPoints) return this
    val step = size / maxPoints.toFloat()
    return List(maxPoints) { this[(it * step).roundToInt().coerceAtMost(lastIndex)] }.let { if (it.last() != last()) it + last() else it }
}
