package com.fourat.masar.core.designsystem.component

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.fourat.masar.core.designsystem.theme.LocalReducedMotion
import com.fourat.masar.core.designsystem.theme.MasarMotion
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Squash to 0.94 while pressed, spring back with a little overshoot on release. */
fun Modifier.pressScale(interactionSource: InteractionSource, pressed: Float = MasarMotion.PRESS_SCALE): Modifier =
    this then PressScaleElement(interactionSource, pressed)

/** A node, not `composed`: every row, card and button has one, and a press only redraws its layer. */
private data class PressScaleElement(val source: InteractionSource, val pressed: Float) : ModifierNodeElement<PressScaleNode>() {
    override fun create() = PressScaleNode(source, pressed)
    override fun update(node: PressScaleNode) = node.update(source, pressed)
    override fun InspectorInfo.inspectableProperties() { name = "pressScale" }
}

private class PressScaleNode(private var source: InteractionSource, private var pressed: Float) : Modifier.Node(), LayoutModifierNode {
    private val scale = Animatable(1f)
    private var watching: Job? = null

    override fun onAttach() = watch()

    fun update(newSource: InteractionSource, newPressed: Float) {
        pressed = newPressed
        if (newSource != source) { source = newSource; watch() }
    }

    private fun watch() {
        watching?.cancel()
        watching = coroutineScope.launch {
            scale.snapTo(1f)
            val presses = mutableSetOf<PressInteraction.Press>()
            source.interactions.collect { interaction ->
                val wasDown = presses.isNotEmpty()
                when (interaction) {
                    is PressInteraction.Press -> presses += interaction
                    is PressInteraction.Release -> presses -= interaction.press
                    is PressInteraction.Cancel -> presses -= interaction.press
                }
                val isDown = presses.isNotEmpty()
                if (isDown != wasDown) launch { scale.animateTo(if (isDown) pressed else 1f, if (isDown) MasarMotion.press() else MasarMotion.bounce()) }
            }
        }
    }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(0, 0) { scaleX = scale.value; scaleY = scale.value }
        }
    }
}

/**
 * Entrance for items that appear together: each rises 16 dp, fades and scales from 0.96 with the
 * bounce spring, 50 ms after the previous one. Plays once per [key]: the "played" flag is saved,
 * so scrolling back, rotating or returning from another screen shows the item straight away.
 * Items past the first screenful never play it, or a quick scroll would run into blank rows.
 */
fun Modifier.staggeredAppear(index: Int, key: Any? = Unit): Modifier = composed {
    var played by rememberSaveable(key) { mutableStateOf(false) }
    val skip = remember(key) { played || index > MasarMotion.MAX_STAGGERED }
    if (skip) return@composed Modifier
    val reduced = LocalReducedMotion.current
    val progress = remember(key) { Animatable(if (reduced) 1f else 0f) }
    val alpha = remember(key) { Animatable(0f) }
    LaunchedEffect(key) {
        played = true
        if (!reduced) delay(index * MasarMotion.STAGGER_MS)
        launch { alpha.animateTo(1f, MasarMotion.gentle()) }
        if (!reduced) progress.animateTo(1f, MasarMotion.bounce())
    }
    Modifier.graphicsLayer {
        this.alpha = alpha.value
        translationY = (1f - progress.value) * 16.dp.toPx()
        val s = 0.96f + 0.04f * progress.value
        scaleX = s; scaleY = s
    }
}
