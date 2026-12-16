package com.fourat.masar.core.designsystem.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.fourat.masar.core.designsystem.theme.LocalReducedMotion
import com.fourat.masar.core.designsystem.theme.MasarMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Squash to 0.94 while pressed, spring back with a little overshoot on release. */
fun Modifier.pressScale(interactionSource: InteractionSource, pressed: Float = MasarMotion.PRESS_SCALE): Modifier = composed {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(if (isPressed) pressed else 1f, if (isPressed) MasarMotion.press() else MasarMotion.bounce(), label = "press")
    graphicsLayer { scaleX = scale; scaleY = scale }
}

/**
 * Entrance for items that appear together: each rises 16 dp, fades and scales from 0.96 with the
 * bounce spring, 50 ms after the previous one; after 8 items the rest arrive together so the whole
 * sequence stays under half a second. Plays once per [key].
 */
fun Modifier.staggeredAppear(index: Int, key: Any? = Unit): Modifier = composed {
    val reduced = LocalReducedMotion.current
    val density = LocalDensity.current
    val progress = remember(key) { Animatable(if (reduced) 1f else 0f) }
    val alpha = remember(key) { Animatable(if (reduced) 0f else 0f) }
    LaunchedEffect(key) {
        delay(index.coerceAtMost(MasarMotion.MAX_STAGGERED) * MasarMotion.STAGGER_MS)
        launch { alpha.animateTo(1f, MasarMotion.gentle()) }
        if (!reduced) progress.animateTo(1f, MasarMotion.bounce())
    }
    val rise = with(density) { 16.dp.toPx() }
    graphicsLayer {
        this.alpha = alpha.value
        translationY = (1f - progress.value) * rise
        val s = 0.96f + 0.04f * progress.value
        scaleX = s; scaleY = s
    }
}
