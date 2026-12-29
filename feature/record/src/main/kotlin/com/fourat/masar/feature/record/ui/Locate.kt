package com.fourat.masar.feature.record.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.LocationManager
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocationDisabled
import androidx.compose.material.icons.rounded.LocationSearching
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import androidx.core.location.LocationManagerCompat
import com.fourat.masar.core.designsystem.R as DsR
import com.fourat.masar.core.designsystem.component.CircleIconButton
import com.fourat.masar.core.designsystem.theme.LocalReducedMotion
import com.fourat.masar.core.designsystem.theme.MasarTheme
import com.fourat.masar.feature.record.R

/** What stands between the user and their position on the map. */
internal enum class LocateState { NO_PERMISSION, LOCATION_OFF, SEARCHING, READY }

/** Named in the order in which the user can do something about it. */
internal fun locateState(permission: Boolean, locationOn: Boolean, ready: Boolean): LocateState = when {
    !permission -> LocateState.NO_PERMISSION
    !locationOn -> LocateState.LOCATION_OFF
    !ready -> LocateState.SEARCHING
    else -> LocateState.READY
}

/** "Where am I": looks different in each state and always does the one thing that helps. */
@Composable
internal fun LocateButton(state: LocateState, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = MasarTheme.colors
    val icon = when (state) {
        LocateState.READY -> Icons.Rounded.MyLocation
        LocateState.SEARCHING -> Icons.Rounded.LocationSearching
        LocateState.NO_PERMISSION, LocateState.LOCATION_OFF -> Icons.Rounded.LocationDisabled
    }
    val label = when (state) {
        LocateState.READY -> DsR.string.map_recenter
        LocateState.SEARCHING -> R.string.locate_searching
        LocateState.NO_PERMISSION -> R.string.locate_no_permission
        LocateState.LOCATION_OFF -> R.string.locate_location_off
    }
    Box(modifier.size(56.dp), contentAlignment = Alignment.Center) {
        CircleIconButton(
            icon, stringResource(label), onClick, modifier = Modifier.testTag("locate"), size = 52.dp,
            tint = when (state) {
                LocateState.READY -> c.onBackground
                LocateState.SEARCHING -> c.onSurfaceMuted
                LocateState.NO_PERMISSION, LocateState.LOCATION_OFF -> c.danger
            },
        )
        if (state == LocateState.SEARCHING && !LocalReducedMotion.current) {
            CircularProgressIndicator(Modifier.size(54.dp).clearAndSetSemantics {}, color = c.accentInk, trackColor = Color.Transparent, strokeWidth = 2.5.dp)
        }
    }
}

/** The phone's location switch, followed live: it is usually turned on from the quick settings, without leaving the screen. */
@Composable
internal fun rememberLocationOn(): Boolean {
    val context = LocalContext.current
    var on by remember { mutableStateOf(context.isLocationOn()) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) { on = context.isLocationOn() }
        }
        val filter = IntentFilter(LocationManager.MODE_CHANGED_ACTION).apply { addAction(LocationManager.PROVIDERS_CHANGED_ACTION) }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        on = context.isLocationOn()
        onDispose { context.unregisterReceiver(receiver) }
    }
    return on
}

private fun Context.isLocationOn() = getSystemService<LocationManager>()?.let(LocationManagerCompat::isLocationEnabled) ?: true

internal fun Context.openLocationSettings() { runCatching { startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) } }
