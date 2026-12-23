package com.fourat.masar.core.designsystem.component

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import com.fourat.masar.core.designsystem.R
import com.fourat.masar.core.designsystem.format.numerals
import com.fourat.masar.core.designsystem.format.sportName
import com.fourat.masar.core.designsystem.theme.LocalReducedMotion
import com.fourat.masar.core.designsystem.theme.MasarMotion
import com.fourat.masar.core.designsystem.theme.MasarTheme
import com.fourat.masar.core.model.GpsSignal
import com.fourat.masar.core.model.Sport

val CardShape = RoundedCornerShape(28.dp)

@Composable
fun MasarCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    color: Color = MasarTheme.colors.surface,
    contentPadding: Dp = 20.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val c = MasarTheme.colors
    Column(
        modifier
            .then(if (onClick != null) Modifier.pressScale(interaction, 0.97f) else Modifier)
            .clip(CardShape)
            .background(color)
            .then(if (!c.isDark && color == c.surface) Modifier.border(1.dp, c.outline, CardShape) else Modifier)
            .then(if (onClick != null) Modifier.clickable(interaction, MasarIndication, onClickLabel = onClickLabel, role = Role.Button, onClick = onClick) else Modifier)
            .padding(contentPadding),
        content = content,
    )
}

/**
 * A number that rolls: each character that changes slides up and out while the new one slides
 * in, like a split-flap board. Characters that stay the same do not move, so a ticking clock only
 * animates its seconds. Reduced motion turns this into a plain swap.
 */
@Composable
fun RollingNumber(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier, description: String = text) {
    val reduced = LocalReducedMotion.current
    // Numbers read left to right in Arabic too: lay the digit slots out LTR so "5.05" never flips.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(modifier.clearAndSetSemantics { contentDescription = description }) {
            text.forEachIndexed { i, ch ->
                AnimatedContent(
                    targetState = ch,
                    // Each digit rolls inside its own slot: clipped, short and without overshoot,
                    // because a number you read at a glance must never show two values at once.
                    modifier = Modifier.clipToBounds(),
                    transitionSpec = {
                        if (reduced || !initialState.isDigit() || !targetState.isDigit()) {
                            ContentTransform(fadeIn(tween(120)), fadeOut(tween(90)), sizeTransform = SizeTransform(clip = true))
                        } else {
                            (slideInVertically(tween(220, easing = MasarMotion.EmphasizedDecel)) { it } + fadeIn(tween(160)))
                                .togetherWith(slideOutVertically(tween(180, easing = MasarMotion.EmphasizedDecel)) { -it } + fadeOut(tween(120)))
                                .using(SizeTransform(clip = true))
                        }
                    },
                    label = "digit$i",
                ) { c -> Text(c.toString(), style = style, color = color) }
            }
        }
    }
}

/** A labelled metric: small label on top, big tabular number, unit trailing. */
@Composable
fun MetricBlock(
    label: String,
    value: String,
    unit: String?,
    modifier: Modifier = Modifier,
    valueStyle: TextStyle = MasarTheme.type.metricL,
    accent: Color? = null,
    rolling: Boolean = false,
    alignment: Alignment.Horizontal = Alignment.Start,
    valueDescription: String? = null,
) {
    val c = MasarTheme.colors
    Column(modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = alignment) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (accent != null) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(accent))
                Spacer(Modifier.width(6.dp))
            }
            Text(label, style = MasarTheme.type.overline, color = c.onSurfaceMuted)
        }
        Row(verticalAlignment = Alignment.Bottom) {
            val spoken = valueDescription ?: value
            if (rolling) {
                RollingNumber(value, valueStyle, c.onBackground, description = spoken)
            } else {
                Text(numerals(value), style = valueStyle, color = c.onBackground, modifier = Modifier.semantics { contentDescription = spoken })
            }
            if (unit != null) {
                Spacer(Modifier.width(4.dp))
                Text(unit, style = MaterialTheme.typography.labelMedium, color = c.onSurfaceMuted, modifier = Modifier.padding(bottom = 6.dp))
            }
        }
    }
}

/** Progress ring for the weekly goal; the sweep springs to its value and the cap is rounded. */
@Composable
fun GoalRing(
    progress: Float,
    modifier: Modifier = Modifier,
    stroke: Dp = 14.dp,
    color: Color = MasarTheme.colors.accent,
    track: Color = MasarTheme.colors.surfaceSunken,
    content: @Composable () -> Unit = {},
) {
    val target = progress.coerceIn(0f, 1.5f)
    // Sweeps up from empty once; coming back to the screen shows it where it was.
    var swept by rememberSaveable { mutableStateOf(false) }
    val sweep = remember { Animatable(if (swept) target else 0f) }
    LaunchedEffect(target) { swept = true; sweep.animateTo(target, MasarMotion.soft()) }
    val range = ProgressBarRangeInfo(progress.coerceIn(0f, 1f), 0f..1f)
    Box(modifier.semantics { progressBarRangeInfo = range }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val animated = sweep.value
            val s = stroke.toPx()
            val inset = s / 2
            val arcSize = androidx.compose.ui.geometry.Size(size.width - s, size.height - s)
            val topLeft = androidx.compose.ui.geometry.Offset(inset, inset)
            drawArc(track, 0f, 360f, false, topLeft, arcSize, style = Stroke(s))
            drawArc(color, -90f, 360f * animated.coerceAtMost(1f), false, topLeft, arcSize, style = Stroke(s, cap = StrokeCap.Round))
            if (animated > 1f) {
                // Past the goal: a second, darker lap shows the overshoot.
                drawArc(color.copy(alpha = 0.55f), -90f, 360f * (animated - 1f), false, topLeft, arcSize, style = Stroke(s * 0.55f, cap = StrokeCap.Round))
            }
        }
        content()
    }
}

fun sportIcon(sport: Sport): ImageVector = when (sport) {
    Sport.RUN -> Icons.AutoMirrored.Filled.DirectionsRun
    Sport.RIDE -> Icons.AutoMirrored.Filled.DirectionsBike
    Sport.WALK -> Icons.AutoMirrored.Filled.DirectionsWalk
}

/** Segmented sport picker; the selected pill fills with Volt and springs. */
@Composable
fun SportSelector(selected: Sport, onSelect: (Sport) -> Unit, modifier: Modifier = Modifier) {
    val c = MasarTheme.colors
    Row(
        modifier.selectableGroup().clip(CircleShape).background(c.surfaceRaised).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Sport.entries.forEach { sport ->
            val isSelected = sport == selected
            val interaction = remember { MutableInteractionSource() }
            val bgAlpha by animateFloatAsState(if (isSelected) 1f else 0f, MasarMotion.soft(), label = "seg")
            Row(
                Modifier
                    .weight(1f)
                    .pressScale(interaction)
                    .clip(CircleShape)
                    .background(c.accent.copy(alpha = bgAlpha))
                    .selectable(isSelected, interaction, MasarIndication, role = Role.RadioButton) { onSelect(sport) }
                    .defaultMinSize(minHeight = 48.dp)
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val tint = if (isSelected) c.onAccent else c.onSurfaceMuted
                Icon(sportIcon(sport), null, tint = tint, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(sportName(sport), style = MaterialTheme.typography.labelLarge, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun GpsPill(signal: GpsSignal, modifier: Modifier = Modifier) {
    val c = MasarTheme.colors
    val (color, label) = when (signal) {
        GpsSignal.NONE -> c.onSurfaceMuted to stringResource(R.string.gps_none)
        GpsSignal.WEAK -> c.danger to stringResource(R.string.gps_weak)
        GpsSignal.FAIR -> c.warning to stringResource(R.string.gps_fair)
        GpsSignal.STRONG -> c.success to stringResource(R.string.gps_strong)
    }
    val bars = when (signal) { GpsSignal.NONE -> 0; GpsSignal.WEAK -> 1; GpsSignal.FAIR -> 2; GpsSignal.STRONG -> 3 }
    Row(
        // Announced when it changes: "GPS ready" is what a runner is standing there waiting for.
        modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            .clip(CircleShape).background(c.surfaceRaised).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            for (i in 1..3) {
                Box(Modifier.width(4.dp).height((4 + i * 4).dp).clip(RoundedCornerShape(2.dp)).background(if (i <= bars) color else c.outline))
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = c.onBackground)
    }
}

/** Empty / error / permission state: an illustration slot, a title, one line of why, one action. */
@Composable
fun EmptyState(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    art: @Composable () -> Unit = {},
    action: (@Composable () -> Unit)? = null,
) {
    val c = MasarTheme.colors
    Column(modifier.padding(horizontal = 32.dp, vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.staggeredAppear(0)) { art() }
        Spacer(Modifier.height(20.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, color = c.onBackground, textAlign = TextAlign.Center, modifier = Modifier.staggeredAppear(1).semantics { heading() })
        Spacer(Modifier.height(8.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceMuted, textAlign = TextAlign.Center, modifier = Modifier.staggeredAppear(2))
        if (action != null) {
            Spacer(Modifier.height(20.dp))
            Box(Modifier.staggeredAppear(3)) { action() }
        }
    }
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = MasarTheme.colors.onBackground, modifier = Modifier.weight(1f).semantics { heading() })
        trailing?.invoke()
    }
}

/**
 * Lets display numerals grow with the user's font size up to [max]×, then holds them: at 200 %
 * a 112 sp hero would no longer fit the screen, and the labels around it still scale fully.
 */
@Composable
fun TextStyle.cappedFontScale(max: Float = 1.3f): TextStyle {
    val scale = LocalDensity.current.fontScale
    if (scale <= max) return this
    val k = max / scale
    return copy(fontSize = fontSize * k, lineHeight = if (lineHeight.isSpecified) lineHeight * k else lineHeight)
}
