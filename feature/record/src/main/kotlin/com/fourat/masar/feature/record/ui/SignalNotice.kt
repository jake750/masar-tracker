package com.fourat.masar.feature.record.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.fourat.masar.core.designsystem.theme.MasarTheme
import com.fourat.masar.core.model.LiveSession
import com.fourat.masar.core.model.SessionStatus
import com.fourat.masar.feature.record.R

/** After this long, "searching" alone stops being an answer and the reason for the wait is given. */
internal const val LONG_SEARCH_MS = 30_000L

/** What the user is told about a missing or weak signal, before the start and during the recording. */
internal enum class SignalHint(@param:StringRes val text: Int) {
    READY(R.string.signal_ready),

    /** Before the start: nothing to wait for. */
    START_NOW(R.string.signal_start_now),

    /** Recording without a fix: the clock runs, the distance does not. */
    TIME_RUNS(R.string.signal_time_runs),
    COLD_START(R.string.signal_cold_start),
    WEAK(R.string.signal_weak),
    LOST(R.string.signal_lost),
    LOCATION_OFF(R.string.record_location_off),
}

/** @param accuracy of the newest fix, in metres; null when none came in lately. */
internal fun startHint(ready: Boolean, accuracy: Float?, searchedMs: Long): SignalHint = when {
    ready -> SignalHint.READY
    searchedMs < LONG_SEARCH_MS -> SignalHint.START_NOW
    accuracy != null -> SignalHint.WEAK
    else -> SignalHint.COLD_START
}

/** Null when there is nothing to say: recording normally, or paused by the user. */
internal fun liveHint(live: LiveSession, locationOn: Boolean): SignalHint? = when {
    live.simulated || live.status == SessionStatus.PAUSED -> null
    !locationOn -> SignalHint.LOCATION_OFF
    live.status == SessionStatus.ACQUIRING -> when {
        live.movingTimeMs < LONG_SEARCH_MS -> SignalHint.TIME_RUNS
        live.gpsAccuracy != null -> SignalHint.WEAK
        else -> SignalHint.COLD_START
    }
    live.signalLost -> SignalHint.LOST
    else -> null
}

@Composable
internal fun SignalNotice(hint: SignalHint, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    if (hint == SignalHint.LOCATION_OFF) {
        Notice(stringResource(hint.text), modifier, stringResource(R.string.record_location_turn_on)) { context.openLocationSettings() }
    } else {
        Notice(stringResource(hint.text), modifier)
    }
}

@Composable
internal fun Notice(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    val c = MasarTheme.colors
    Row(
        modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(c.surfaceRaised)
            .heightIn(min = 48.dp).padding(start = 16.dp, end = if (action == null) 16.dp else 8.dp, top = 8.dp, bottom = 8.dp)
            .testTag("notice"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text, style = MaterialTheme.typography.bodyMedium, color = c.onBackground,
            modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (action != null) {
            TextButton(onAction) { Text(action, color = c.accentInk, style = MaterialTheme.typography.labelLarge) }
        }
    }
}
