package com.fourat.masar.core.designsystem.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fourat.masar.core.designsystem.theme.MasarMotion
import com.fourat.masar.core.designsystem.theme.MasarTheme
import kotlinx.coroutines.launch

enum class ButtonTone { Accent, Ink, Tonal, Outline, Danger }

@Composable
fun MasarButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: ButtonTone = ButtonTone.Accent,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
) {
    val c = MasarTheme.colors
    val (bg, fg) = when (tone) {
        ButtonTone.Accent -> c.accent to c.onAccent
        ButtonTone.Ink -> c.onBackground to c.background
        // A tint of the ink, so it reads on the page background and on white cards alike.
        ButtonTone.Tonal -> c.onBackground.copy(alpha = 0.07f).compositeOver(c.surface) to c.onBackground
        ButtonTone.Outline -> Color.Transparent to c.onBackground
        ButtonTone.Danger -> c.danger.copy(alpha = 0.14f) to c.danger
    }
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .pressScale(interaction)
            .defaultMinSize(minHeight = 52.dp)
            .clip(CircleShape)
            .background(if (enabled) bg else c.surfaceSunken)
            .then(if (tone == ButtonTone.Outline) Modifier.border(1.dp, c.outline, CircleShape) else Modifier)
            .clickable(interactionSource = interaction, indication = MasarIndication, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(contentPadding),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val tint = if (enabled) fg else c.onSurfaceFaint
        if (icon != null) Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = tint, textAlign = TextAlign.Center)
    }
}

/** Round icon button with a 48 dp target and press squash. */
@Composable
fun CircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    container: Color = MasarTheme.colors.surfaceRaised,
    tint: Color = MasarTheme.colors.onBackground,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .pressScale(interaction)
            .size(size)
            .clip(CircleShape)
            .background(container)
            .clickable(interactionSource = interaction, indication = MasarIndication, role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.46f))
    }
}

/**
 * Finishing a run is irreversible, and a pocket can press buttons, so it takes a deliberate hold:
 * a ring fills around the button over 1.1 s; letting go early springs it back. A haptic tick
 * confirms. Every press starts from an empty ring, so neither a few quick knocks nor a tap after
 * a confirmed hold can add up to one. Accessibility services get a plain click action instead.
 */
@Composable
fun HoldToConfirmButton(
    icon: ImageVector,
    label: String,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 84.dp,
    container: Color = MasarTheme.colors.onBackground,
    tint: Color = MasarTheme.colors.background,
    ring: Color = MasarTheme.colors.danger,
    holdMillis: Int = 1_100,
) {
    val progress = remember { Animatable(0f) }
    val press = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val confirm by rememberUpdatedState(onConfirm)
    Box(
        modifier
            .size(size + 16.dp)
            .semantics {
                role = Role.Button
                contentDescription = label
                onClick(label) { confirm(); true }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    val fill = scope.launch {
                        launch { press.animateTo(MasarMotion.PRESS_SCALE, MasarMotion.press()) }
                        progress.snapTo(0f)
                        progress.animateTo(1f, tween(holdMillis, easing = LinearEasing))
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        confirm()
                    }
                    waitForUpOrCancellation()
                    fill.cancel()
                    scope.launch { press.animateTo(1f, MasarMotion.bounce()) }
                    scope.launch { progress.animateTo(0f, MasarMotion.soft()) }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(size + 14.dp)) {
            val stroke = 5.dp.toPx()
            drawArc(ring.copy(alpha = 0.18f), 0f, 360f, false, style = Stroke(stroke))
            drawArc(ring, -90f, 360f * progress.value, false, style = Stroke(stroke, cap = StrokeCap.Round))
        }
        Box(
            Modifier.scale(press.value).size(size).clip(CircleShape).background(container),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.4f)) }
    }
}
