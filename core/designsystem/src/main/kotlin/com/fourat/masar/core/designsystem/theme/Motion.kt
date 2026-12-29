package com.fourat.masar.core.designsystem.theme

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset

/**
 * The single source of truth for motion. Five characters, used everywhere:
 * - bounce: things arriving or opening (overshoots, then settles)
 * - soft: things moving or resizing
 * - exit: things leaving (anticipates, about 30% faster than the entrance)
 * - press: tap feedback (squash to 0.94, spring back)
 * - appear: a new screen fading in (short, so it can be read at once)
 *
 * Whole screens never cross-fade: the old one is gone ([leaveScreen]) before the new one comes in
 * ([enterScreen]), or for a moment both are drawn on top of each other.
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
    fun <T> appear(): FiniteAnimationSpec<T> = tween(durationMillis = 220, easing = EmphasizedDecel)

    /** The old screen, and the bars that do not belong to the new one. */
    fun <T> leaveScreen(): FiniteAnimationSpec<T> = tween(durationMillis = LEAVE_SCREEN_MS, easing = LinearEasing)
    fun <T> enterScreen(): FiniteAnimationSpec<T> = tween(durationMillis = 200, delayMillis = LEAVE_SCREEN_MS, easing = EmphasizedDecel)
    private const val LEAVE_SCREEN_MS = 80
    val bounceOffset: FiniteAnimationSpec<IntOffset> = spring(dampingRatio = 0.7f, stiffness = 400f)
}

/** True when the user turned animations off in system settings; motion becomes short fades. */
val LocalReducedMotion = staticCompositionLocalOf { false }

/** Follows the system setting, so turning animations off works without restarting the app. */
@Composable
internal fun rememberReducedMotion(): Boolean {
    val resolver = LocalContext.current.contentResolver
    fun read() = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    var reduced by remember(resolver) { mutableStateOf(read()) }
    DisposableEffect(resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { reduced = read() }
        }
        resolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return reduced
}

@Composable
@ReadOnlyComposable
fun <T> motionOr(spec: AnimationSpec<T>): AnimationSpec<T> = if (LocalReducedMotion.current) snap() else spec
