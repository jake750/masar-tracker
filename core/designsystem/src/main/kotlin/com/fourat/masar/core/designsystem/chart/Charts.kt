package com.fourat.masar.core.designsystem.chart

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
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
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fourat.masar.core.designsystem.format.numerals
import com.fourat.masar.core.designsystem.theme.LocalReducedMotion
import com.fourat.masar.core.designsystem.theme.MasarMotion
import com.fourat.masar.core.designsystem.theme.MasarTheme
import com.fourat.masar.core.designsystem.theme.NumeralFamily
import com.fourat.masar.core.designsystem.theme.PlexFamily
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
    // Room for every label in both styles, so a month of bars is not measured again on each frame.
    val measurer = rememberTextMeasurer(cacheSize = labels.size * 2 + 2)
    val bar = remember { Path() }
    val reduced = LocalReducedMotion.current
    val grow = remember(values.size) { List(values.size) { Animatable(if (reduced) 1f else 0f) } }
    LaunchedEffect(values) {
        grow.forEachIndexed { i, a ->
            launch {
                if (!reduced) delay(i.coerceAtMost(MasarMotion.MAX_STAGGERED) * 40L)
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
            drawRoundTopBar(bar, barColor, cx - barW / 2, baseline, barW, max(h, minH), 4.dp.toPx())
            val label = labels.getOrNull(i) ?: ""
            val lr = measurer.measure(label, if (isSel) lStyleStrong else lStyle)
            drawText(lr, topLeft = Offset(cx - lr.size.width / 2, baseline + 4.dp.toPx()))
            if (isSel && v > 0) {
                val vr = measurer.measure(numerals(valueText(v)), vStyle)
                val x = (cx - vr.size.width / 2).coerceIn(0f, max(0f, size.width - vr.size.width))
                drawText(vr, topLeft = Offset(x, baseline - max(h, minH) - vr.size.height - 4.dp.toPx()))
            }
        }
    }
}

private fun Float?.orZero() = this ?: 0f

private fun DrawScope.drawRoundTopBar(path: Path, color: Color, left: Float, baseline: Float, width: Float, height: Float, radius: Float) {
    val r = radius.coerceAtMost(height / 2).coerceAtMost(width / 2)
    path.apply {
        rewind()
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
 * Line + soft area (elevation profile, pace over distance, trends). Tap to read a point, or drag
 * to scrub: a crosshair and a value bubble follow the finger. The highest and lowest values are
 * labelled on the axis; nothing else is. [invertY] draws smaller values higher (pace: lower is
 * faster). The paths are built once per size, so scrubbing only draws.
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
    axisText: (Double) -> String = yText,
) {
    val c = MasarTheme.colors
    val measurer = rememberTextMeasurer()
    val reduced = LocalReducedMotion.current
    val reveal = remember(xs.size) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(xs.size) { reveal.animateTo(1f, MasarMotion.gentle()) }
    var scrubX by remember(xs) { mutableStateOf<Float?>(null) }
    val lStyle = labelStyle(c.onSurfaceMuted)
    val vStyle = valueStyle(c.onBackground)
    val haptics = LocalHapticFeedback.current
    Spacer(
        modifier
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
            // A tap, not a press: a press also starts every scroll of the page.
            .pointerInput(xs) { detectTapGestures { scrubX = if (scrubX == null) it.x else null } }
            .drawWithCache {
                if (xs.size < 2 || ys.size != xs.size) return@drawWithCache onDrawBehind {}
                val axisH = 18.dp.toPx()
                val top = 8.dp.toPx()
                val plotH = size.height - axisH - top
                val bottom = top + plotH
                val minX = xs.first(); val maxX = xs.last()
                val minY = ys.min(); val maxY = ys.max()
                val flat = maxY - minY < 1e-9
                val padY = if (flat) 1.0 else (maxY - minY) * 0.12
                val highest = measurer.measure(axisText(if (invertY) minY else maxY), lStyle)
                val lowest = measurer.measure(axisText(if (invertY) maxY else minY), lStyle)
                val left = (max(highest.size.width, lowest.size.width) + 8.dp.toPx()).coerceAtMost(size.width / 2)
                val plotW = size.width - left
                fun px(x: Double) = left + ((x - minX) / (maxX - minX).coerceAtLeast(1e-9) * plotW).toFloat()
                fun py(y: Double): Float {
                    val f = ((y - (minY - padY)) / (maxY - minY + 2 * padY)).toFloat()
                    return top + plotH * (if (invertY) f else 1 - f)
                }
                val line = Path()
                xs.indices.forEach { i -> if (i == 0) line.moveTo(px(xs[i]), py(ys[i])) else line.lineTo(px(xs[i]), py(ys[i])) }
                val area = Path().apply {
                    addPath(line)
                    lineTo(px(maxX), bottom)
                    lineTo(px(minX), bottom)
                    close()
                }
                val areaFill = Brush.verticalGradient(listOf(color.copy(alpha = 0.32f), color.copy(alpha = 0.02f)), startY = top, endY = bottom)
                val stroke = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                val hair = 1.dp.toPx()
                val highY = py(if (invertY) minY else maxY)
                val lowY = py(if (invertY) maxY else minY)
                val from = measurer.measure(xText(minX), lStyle)
                val to = measurer.measure(xText(maxX), lStyle)
                onDrawBehind {
                    drawLine(c.outline, Offset(left, highY), Offset(size.width, highY), hair)
                    drawText(highest, topLeft = Offset(0f, highY - highest.size.height / 2))
                    if (!flat) {
                        drawLine(c.outline, Offset(left, lowY), Offset(size.width, lowY), hair)
                        drawText(lowest, topLeft = Offset(0f, lowY - lowest.size.height / 2))
                    }
                    clipRect(right = left + plotW * reveal.value) {
                        if (fill) drawPath(area, areaFill)
                        drawPath(line, color, style = stroke)
                    }
                    drawLine(c.outline, Offset(left, bottom), Offset(size.width, bottom), hair)
                    drawText(from, topLeft = Offset(left, bottom + 3.dp.toPx()))
                    drawText(to, topLeft = Offset(size.width - to.size.width, bottom + 3.dp.toPx()))
                    scrubX?.let { sx ->
                        val target = minX + ((sx - left) / plotW).coerceIn(0f, 1f) * (maxX - minX)
                        val i = xs.indices.minBy { abs(xs[it] - target) }
                        val p = Offset(px(xs[i]), py(ys[i]))
                        drawLine(c.onSurfaceMuted, Offset(p.x, top), Offset(p.x, bottom), hair)
                        drawCircle(c.surface, 7.dp.toPx(), p)
                        drawCircle(color, 5.dp.toPx(), p)
                        drawBubble(measurer.measure(numerals("${yText(ys[i])}  ·  ${xText(xs[i])}"), vStyle), p.x, c.surfaceRaised, c.outline)
                    }
                }
            },
    )
}

private fun DrawScope.drawBubble(text: TextLayoutResult, atX: Float, background: Color, border: Color) {
    val padH = 8.dp.toPx()
    val w = text.size.width + padH * 2
    val h = text.size.height + 4.dp.toPx()
    val left = (atX - w / 2).coerceIn(0f, max(0f, size.width - w))
    drawRoundRect(background, Offset(left, 0f), Size(w, h), CornerRadius(h / 2))
    drawRoundRect(border, Offset(left, 0f), Size(w, h), CornerRadius(h / 2), style = Stroke(1.dp.toPx()))
    drawText(text, topLeft = Offset(left + padH, 2.dp.toPx()))
}

/** Horizontal meter used in split rows and challenge leaderboards. */
@Composable
fun Meter(fraction: Float, color: Color, modifier: Modifier = Modifier, track: Color = MasarTheme.colors.surfaceSunken, thickness: Dp = 10.dp) {
    val reduced = LocalReducedMotion.current
    val target = fraction.coerceIn(0f, 1f)
    // Fills once; a row that scrolls back into view is already full.
    var filled by rememberSaveable { mutableStateOf(false) }
    val anim = remember { Animatable(if (reduced || filled) target else 0f) }
    LaunchedEffect(target) { filled = true; anim.animateTo(target, MasarMotion.soft()) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(modifier.fillMaxWidth().height(thickness)) {
        val r = CornerRadius(size.height / 2)
        drawRoundRect(track, cornerRadius = r)
        val w = (size.width * anim.value).coerceAtLeast(if (fraction > 0) size.height else 0f)
        drawRoundRect(color, topLeft = Offset(if (rtl) size.width - w else 0f, 0f), size = Size(w, size.height), cornerRadius = r)
    }
}

/** Downsample long series for drawing: at most [maxPoints], evenly spaced, both ends kept. */
fun <T> List<T>.thin(maxPoints: Int): List<T> {
    if (size <= maxPoints || maxPoints < 2) return this
    val step = lastIndex / (maxPoints - 1).toDouble()
    return List(maxPoints) { this[(it * step).roundToInt()] }
}
