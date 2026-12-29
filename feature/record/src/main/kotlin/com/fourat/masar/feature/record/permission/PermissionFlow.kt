package com.fourat.masar.feature.record.permission

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.fourat.masar.core.designsystem.component.ButtonTone
import com.fourat.masar.core.designsystem.component.MasarButton
import com.fourat.masar.core.designsystem.theme.MasarMotion
import com.fourat.masar.core.designsystem.theme.MasarTheme
import com.fourat.masar.feature.record.R

enum class PermissionStep { LOCATION, NOTIFICATIONS, ACTIVITY, BATTERY }

/** What the location card offers. */
enum class LocationPrompt { ASK, ASK_PRECISE, PRECISE_IN_SETTINGS, SETTINGS }

/**
 * Android 12+ lets people pick "Approximate". That is a grant, not a refusal: asking again shows
 * the system's "change to precise" dialog, so the card asks once more for precise location before
 * it sends anyone to settings.
 */
fun locationPrompt(approximate: Boolean, preciseAsked: Boolean, permanentlyDenied: Boolean): LocationPrompt = when {
    approximate && !preciseAsked -> LocationPrompt.ASK_PRECISE
    approximate -> LocationPrompt.PRECISE_IN_SETTINGS
    permanentlyDenied -> LocationPrompt.SETTINGS
    else -> LocationPrompt.ASK
}

object RecordPermissions {
    fun granted(context: Context, permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun hasLocation(context: Context) =
        granted(context, Manifest.permission.ACCESS_FINE_LOCATION) || granted(context, Manifest.permission.ACCESS_COARSE_LOCATION)

    fun hasPreciseLocation(context: Context) = granted(context, Manifest.permission.ACCESS_FINE_LOCATION)

    fun hasNotifications(context: Context) = Build.VERSION.SDK_INT < 33 || granted(context, Manifest.permission.POST_NOTIFICATIONS)

    fun hasActivity(context: Context) = Build.VERSION.SDK_INT < 29 || granted(context, Manifest.permission.ACTIVITY_RECOGNITION)

    fun ignoresBatteryOptimizations(context: Context) =
        context.getSystemService<PowerManager>()?.isIgnoringBatteryOptimizations(context.packageName) == true

    /** The next step to show, skipping granted ones and the optional ones the user postponed. */
    fun next(context: Context, skipped: Set<PermissionStep>, includeOptional: Boolean): PermissionStep? = when {
        !hasPreciseLocation(context) -> PermissionStep.LOCATION
        !hasNotifications(context) && PermissionStep.NOTIFICATIONS !in skipped -> PermissionStep.NOTIFICATIONS
        includeOptional && !hasActivity(context) && PermissionStep.ACTIVITY !in skipped -> PermissionStep.ACTIVITY
        includeOptional && !ignoresBatteryOptimizations(context) && PermissionStep.BATTERY !in skipped -> PermissionStep.BATTERY
        else -> null
    }

    fun appSettings(context: Context) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))

    @SuppressLint("BatteryLife") // a fitness tracker is an accepted use case for this exemption
    fun batteryExemption(context: Context) = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, "package:${context.packageName}".toUri())
}

private fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * One permission at a time, each with a plain reason before the system dialog (Android only lets
 * an app ask twice, so the first ask must count). Location is required; the rest can wait.
 * Permanently denied → a direct path to settings instead of a dead button.
 *
 * @param askLocation raising it presses the location card's button, for a screen that has a second one.
 */
@Composable
fun PermissionFlow(
    onComplete: () -> Unit,
    modifier: Modifier = Modifier,
    includeOptional: Boolean = true,
    askLocation: Int = 0,
) {
    val context = LocalContext.current
    var skipped by rememberSaveable { mutableStateOf(setOf<PermissionStep>()) }
    var refresh by remember { mutableIntStateOf(0) }
    var deniedOnce by rememberSaveable { mutableStateOf(setOf<PermissionStep>()) }
    var preciseAsked by rememberSaveable { mutableStateOf(false) }
    var askingPrecise by remember { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { refresh++ } }
    val step = remember(skipped, refresh) { RecordPermissions.next(context, skipped, includeOptional) }
    LaunchedEffect(step) { if (step == null) onComplete() }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val approximate = step == PermissionStep.LOCATION && RecordPermissions.hasLocation(context)
        when {
            askingPrecise -> preciseAsked = true
            // "Approximate" is not a refusal: the card asks for precise next.
            approximate -> Unit
            result.values.any { !it } -> step?.let { deniedOnce = deniedOnce + it }
        }
        askingPrecise = false
        refresh++
    }
    val activityLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { refresh++ }
    fun permanentlyDenied(s: PermissionStep): Boolean {
        val activity = context.findActivity()
        return s in deniedOnce && activity != null && when (s) {
            PermissionStep.LOCATION -> !activity.shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION)
            PermissionStep.NOTIFICATIONS -> Build.VERSION.SDK_INT >= 33 && !activity.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
            PermissionStep.ACTIVITY -> Build.VERSION.SDK_INT >= 29 && !activity.shouldShowRequestPermissionRationale(Manifest.permission.ACTIVITY_RECOGNITION)
            PermissionStep.BATTERY -> false
        }
    }

    // Android 12+ lets people grant only approximate location; Masar cannot measure a run
    // with it, so say why before asking again (the system then offers "Precise").
    fun approximateOnly(s: PermissionStep) = s == PermissionStep.LOCATION && RecordPermissions.hasLocation(context)
    fun prompt(s: PermissionStep) = locationPrompt(approximateOnly(s), preciseAsked, permanentlyDenied(s))
    fun toSettings(s: PermissionStep) = if (s == PermissionStep.LOCATION) {
        prompt(s) == LocationPrompt.SETTINGS || prompt(s) == LocationPrompt.PRECISE_IN_SETTINGS
    } else {
        permanentlyDenied(s)
    }
    fun ask(s: PermissionStep) {
        when {
            toSettings(s) -> activityLauncher.launch(RecordPermissions.appSettings(context))
            s == PermissionStep.LOCATION -> {
                askingPrecise = approximateOnly(s)
                launcher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }
            s == PermissionStep.NOTIFICATIONS && Build.VERSION.SDK_INT >= 33 -> launcher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
            s == PermissionStep.ACTIVITY && Build.VERSION.SDK_INT >= 29 -> launcher.launch(arrayOf(Manifest.permission.ACTIVITY_RECOGNITION))
            s == PermissionStep.BATTERY -> runCatching { activityLauncher.launch(RecordPermissions.batteryExemption(context)) }.onFailure { skipped = skipped + s }
        }
    }
    LaunchedEffect(askLocation) { if (askLocation > 0 && step == PermissionStep.LOCATION) ask(PermissionStep.LOCATION) }
    val forward = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1

    AnimatedContent(
        targetState = step,
        transitionSpec = {
            (slideInHorizontally(MasarMotion.bounceOffset) { it / 3 * forward } + fadeIn() + scaleIn(initialScale = 0.96f))
                .togetherWith(slideOutHorizontally(MasarMotion.exit()) { -it / 4 * forward } + fadeOut(MasarMotion.exit()))
        },
        modifier = modifier,
        label = "perm",
    ) { s ->
        if (s == null) return@AnimatedContent
        val (icon, title, body) = when (s) {
            PermissionStep.LOCATION -> Triple(Icons.Rounded.LocationOn, R.string.perm_title_location, R.string.perm_body_location)
            PermissionStep.NOTIFICATIONS -> Triple(Icons.Rounded.NotificationsActive, R.string.perm_title_notifications, R.string.perm_body_notifications)
            PermissionStep.ACTIVITY -> Triple(Icons.AutoMirrored.Rounded.DirectionsWalk, R.string.perm_title_activity, R.string.perm_body_activity)
            PermissionStep.BATTERY -> Triple(Icons.Rounded.BatteryChargingFull, R.string.perm_title_battery, R.string.perm_body_battery)
        }
        val approximateOnly = approximateOnly(s)
        val prompt = prompt(s)
        PermissionCard(
            icon = icon,
            title = stringResource(if (approximateOnly) R.string.perm_title_precise else title),
            body = when {
                s != PermissionStep.LOCATION -> stringResource(body)
                prompt == LocationPrompt.SETTINGS -> stringResource(R.string.perm_denied_location)
                prompt == LocationPrompt.ASK_PRECISE -> stringResource(R.string.perm_body_precise)
                prompt == LocationPrompt.PRECISE_IN_SETTINGS -> stringResource(R.string.perm_body_precise_settings)
                else -> stringResource(body)
            },
            footnote = if (s == PermissionStep.LOCATION) stringResource(R.string.perm_no_background) else null,
            primary = stringResource(if (toSettings(s)) R.string.perm_open_settings else R.string.perm_allow),
            onPrimary = { ask(s) },
            secondary = if (s != PermissionStep.LOCATION) stringResource(R.string.perm_not_now) else null,
            onSecondary = { skipped = skipped + s },
        )
    }
}

@Composable
private fun PermissionCard(
    icon: ImageVector,
    title: String,
    body: String,
    footnote: String?,
    primary: String,
    onPrimary: () -> Unit,
    secondary: String?,
    onSecondary: () -> Unit,
) {
    val c = MasarTheme.colors
    // Scrolls when large text makes the card taller than the screen, or "Allow" is out of reach.
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp)) {
        Box(Modifier.size(64.dp).clip(CircleShape).background(c.accent), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = c.onAccent, modifier = Modifier.size(32.dp))
        }
        Spacer(Modifier.height(20.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, color = c.onBackground, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(8.dp))
        Text(body, style = MaterialTheme.typography.bodyLarge, color = c.onSurfaceMuted)
        if (footnote != null) {
            Spacer(Modifier.height(12.dp))
            Text(footnote, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceMuted)
        }
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            if (secondary != null) MasarButton(secondary, onSecondary, tone = ButtonTone.Tonal, modifier = Modifier.weight(1f))
            MasarButton(primary, onPrimary, modifier = Modifier.weight(1f))
        }
    }
}
