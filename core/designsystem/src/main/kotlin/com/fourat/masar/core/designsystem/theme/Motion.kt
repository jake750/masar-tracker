package com.fourat.masar.core.designsystem.theme

import android.provider.Settings
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset

/**
 * The single source of truth for motion. Four characters, used everywhere:
 * - bounce: things arriving or opening (overshoots, then settles)
 * - soft: things moving or resizing
 * - exit: things leaving (anticipates, about 30% faster than the entrance)
 * - press: tap feedback (squash to 0.94, spring back)
 */
object MasarMotion {
    const val STAGGER_MS = 50L
    const val MAX_STAGGERED = 8
    const val PRESS_SCALE = 0.94f
    val AnticipateEasing = CubicBezierEasing(0.36f, 0f, 0.66f, -0.56f)
    val EmphasizedDecel = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

    fun <T> bounce(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.55f, stiffness = 400f)
    fun <T> soft(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.82f, stiffness = 300f)
    fun <T> gentle(): FiniteAnimationSpec<T> = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessLow)
    fun <T> exit(): FiniteAnimationSpec<T> = tween(durationMillis = 200, easing = AnticipateEasing)
    fun <T> press(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.5f, stiffness = 900f)
    val bounceOffset: FiniteAnimationSpec<IntOffset> = spring(dampingRatio = 0.7f, stiffness = 400f)
}

/** True when the user turned animations off in system settings; motion becomes short fades. */
val LocalReducedMotion = staticCompositionLocalOf { false }

@Composable
internal fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

@Composable
@ReadOnlyComposable
fun <T> motionOr(spec: AnimationSpec<T>): AnimationSpec<T> = if (LocalReducedMotion.current) snap() else spec
