package com.fourat.masar.feature.record.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.fourat.masar.core.data.session.SavedSession
import com.fourat.masar.core.designsystem.R as DsR
import com.fourat.masar.core.designsystem.component.ButtonTone
import com.fourat.masar.core.designsystem.component.CircleIconButton
import com.fourat.masar.core.designsystem.component.GpsPill
import com.fourat.masar.core.designsystem.component.HoldToConfirmButton
import com.fourat.masar.core.designsystem.component.MasarButton
import com.fourat.masar.core.designsystem.component.MasarIndication
import com.fourat.masar.core.designsystem.component.MetricBlock
import com.fourat.masar.core.designsystem.component.RollingNumber
import com.fourat.masar.core.designsystem.component.SportSelector
import com.fourat.masar.core.designsystem.component.cappedFontScale
import com.fourat.masar.core.designsystem.component.pressScale
import com.fourat.masar.core.designsystem.component.sportIcon
import com.fourat.masar.core.designsystem.format.Formatters
import com.fourat.masar.core.designsystem.format.Spoken
import com.fourat.masar.core.designsystem.format.distanceUnit
import com.fourat.masar.core.designsystem.format.elevationUnit
import com.fourat.masar.core.designsystem.format.speedLabel
import com.fourat.masar.core.designsystem.format.speedUnit
import com.fourat.masar.core.designsystem.format.sportName
import com.fourat.masar.core.designsystem.theme.LocalReducedMotion
import com.fourat.masar.core.designsystem.theme.MasarMotion
import com.fourat.masar.core.designsystem.theme.MasarTheme
import com.fourat.masar.core.designsystem.theme.motionOr
import com.fourat.masar.core.map.CameraMode
import com.fourat.masar.core.map.RouteMap
import com.fourat.masar.core.map.rememberRouteMapState
import com.fourat.masar.core.model.GpsSignal
import com.fourat.masar.core.model.LiveSession
import com.fourat.masar.core.model.SessionStatus
import com.fourat.masar.core.model.Split
import com.fourat.masar.core.model.Sport
import com.fourat.masar.core.model.UnitSystem
import com.fourat.masar.feature.record.R
import com.fourat.masar.feature.record.permission.PermissionFlow
import com.fourat.masar.feature.record.permission.RecordPermissions
import kotlinx.coroutines.delay

@Composable
fun RecordScreen(
    onClose: () -> Unit,
    onSaved: (Long) -> Unit,
    autoStart: Boolean = false,
    autoStartSport: Sport? = null,
    vm: RecordViewModel = hiltViewModel(),
) {
    val live by vm.live.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    RecorderStage(
        live, saved,
        onSaved = { onSaved(it.workoutId); vm.consumeSaved() },
        preStart = { PreStart(vm, settings.lastSport, settings.simulateGps, settings.autoPause, autoStart, autoStartSport, onClose) },
        recording = { LiveRecording(vm, it, settings.units, onClose) },
    )
}

/**
 * The start screen, or the activity being recorded. The session is emptied the moment it ends, but
 * its screen is still there: until the finished activity has opened (or the start screen has come
 * back, after a discard) it goes on showing the last numbers, not zeros.
 */
@Composable
internal fun RecorderStage(
    live: LiveSession,
    saved: SavedSession?,
    onSaved: (SavedSession) -> Unit,
    preStart: @Composable () -> Unit,
    recording: @Composable (LiveSession) -> Unit,
) {
    val last = remember { LastSession() }
    if (live.isActive) last.session = live
    val shown = last.session ?: live
    // Set once and kept: [saved] is cleared as soon as it is read, while this screen is still leaving.
    var finished by remember { mutableStateOf(false) }
    LaunchedEffect(saved) {
        saved?.let { finished = true; onSaved(it) }
    }
    val leaving = (finished || saved != null) && last.session != null
    Box(Modifier.fillMaxSize().background(MasarTheme.colors.background)) {
        AnimatedContent(
            targetState = !live.isActive && !leaving,
            transitionSpec = { fadeIn(MasarMotion.gentle()) togetherWith fadeOut(MasarMotion.exit()) },
            label = "record-mode",
        ) { isIdle ->
            if (isIdle) preStart() else recording(shown)
        }
    }
}

private class LastSession { var session: LiveSession? = null }

// ---------------------------------------------------------------- Pre-start

@Composable
private fun PreStart(vm: RecordViewModel, sport: Sport, simulate: Boolean, autoPause: Boolean, autoStart: Boolean, autoStartSport: Sport?, onClose: () -> Unit) {
    val context = LocalContext.current
    val c = MasarTheme.colors
    var permissionsDone by remember { mutableStateOf(RecordPermissions.hasPreciseLocation(context)) }
    // Location is granted a few questions before the others are answered: start searching then.
    var mayLocate by remember { mutableStateOf(permissionsDone) }
    var askAgain by remember { mutableIntStateOf(0) }
    val preview by vm.preview.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { mayLocate = RecordPermissions.hasPreciseLocation(context) } }
    LaunchedEffect(mayLocate, simulate) {
        if (mayLocate && !simulate) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            vm.startPreview()
            try { kotlinx.coroutines.awaitCancellation() } finally { vm.stopPreview() }
        }
    }
    LaunchedEffect(autoStart, permissionsDone) { if (autoStart && permissionsDone) vm.autoStartOnce(autoStartSport) }
    val locationOn = rememberLocationOn()
    val ready = simulate || (preview.ready && locationOn)
    val locate = locateState(mayLocate, locationOn, ready)
    val mapState = rememberRouteMapState()
    val density = LocalDensity.current
    var sheetHeight by remember { mutableStateOf(0.dp) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        RouteMap(
            points = emptyList(),
            fallbackCenter = if (simulate) vm.demoStart else preview.location,
            position = if (simulate) vm.demoStart else preview.location.takeIf { ready },
            modifier = Modifier.fillMaxSize(),
            bottomInset = sheetHeight,
            state = mapState,
        )
        TopScrim()
        Row(
            Modifier.statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircleIconButton(Icons.Rounded.Close, stringResource(R.string.record_close), onClose)
            Spacer(Modifier.weight(1f))
            if (simulate) SimulatedPill() else if (mayLocate && locationOn) GpsPill(GpsSignal.from(preview.accuracy))
        }
        LocateButton(
            locate,
            onClick = {
                when (locate) {
                    LocateState.NO_PERMISSION -> askAgain++
                    LocateState.LOCATION_OFF -> context.openLocationSettings()
                    // While searching the map goes to the last known place, and to the fix once it comes.
                    LocateState.SEARCHING, LocateState.READY -> mapState.recenter()
                }
            },
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = sheetHeight + 16.dp),
        )
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                // Large text makes the sheet scroll instead of covering the map and the buttons above it.
                .heightIn(max = maxHeight * 0.75f)
                .onSizeChanged { sheetHeight = with(density) { it.height.toDp() } }
                .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                .background(c.background)
                .navigationBarsPadding()
                .padding(top = 24.dp, bottom = 16.dp),
        ) {
            AnimatedContent(permissionsDone, label = "gate", transitionSpec = { fadeIn() togetherWith fadeOut(MasarMotion.exit()) }) { ok ->
                if (!ok) {
                    PermissionFlow(onComplete = { permissionsDone = true }, includeOptional = true, askLocation = askAgain)
                } else {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.record_ready_title), style = MaterialTheme.typography.titleLarge, color = c.onBackground, modifier = Modifier.fillMaxWidth().semantics { heading() })
                        when {
                            simulate -> Notice(
                                stringResource(R.string.record_simulated_on), Modifier.padding(top = 12.dp),
                                stringResource(R.string.record_use_real_gps), onAction = { vm.useRealGps() },
                            )
                            !locationOn -> SignalNotice(SignalHint.LOCATION_OFF, Modifier.padding(top = 12.dp))
                            else -> Text(
                                stringResource(startHint(ready, preview.accuracy, rememberSearchTime(ready)).text),
                                // Always two lines, or the sheet and the map would jump when the signal comes.
                                style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceMuted, minLines = 2,
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp).testTag("start-hint"),
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        SportSelector(sport, vm::setSport, Modifier.fillMaxWidth())
                        Spacer(Modifier.height(16.dp))
                        StartButton(sport, ready = ready) { vm.start(sport) }
                        Spacer(Modifier.height(12.dp))
                        AutoPauseChip(autoPause, vm::toggleAutoPause)
                    }
                }
            }
        }
    }
}

/** How long this screen has been searching, as far as [startHint] cares; starts again when a signal is lost. */
@Composable
private fun rememberSearchTime(ready: Boolean): Long {
    var searchedMs by remember(ready) { mutableLongStateOf(0L) }
    LaunchedEffect(ready) {
        delay(LONG_SEARCH_MS)
        searchedMs = LONG_SEARCH_MS
    }
    return searchedMs
}

@Composable
private fun BoxScope.TopScrim() {
    val bg = MasarTheme.colors.background
    Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(140.dp).background(Brush.verticalGradient(listOf(bg.copy(alpha = 0.85f), Color.Transparent))))
}

/** Keeps the words among the controls readable over street names. */
@Composable
private fun BoxScope.BottomScrim(height: Dp) {
    val bg = MasarTheme.colors.background
    Box(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth()
            .background(Brush.verticalGradient(0f to Color.Transparent, 0.35f to bg.copy(alpha = 0.88f), 1f to bg.copy(alpha = 0.92f)))
            .navigationBarsPadding().height(height),
    )
}

@Composable
private fun SimulatedPill() {
    val c = MasarTheme.colors
    Row(
        // Loud on purpose: nobody may take a made-up route for their own.
        Modifier.clip(CircleShape).background(c.danger).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Route, null, tint = c.background, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.record_simulated), style = MaterialTheme.typography.labelMedium, color = c.background)
    }
}

/** The one big button. It breathes once the GPS is ready, so "you can go now" needs no words. */
@Composable
private fun StartButton(sport: Sport, ready: Boolean, onClick: () -> Unit) {
    val c = MasarTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val desc = stringResource(R.string.record_start_cd, sportName(sport))
    Box(Modifier.size(132.dp), contentAlignment = Alignment.Center) {
        if (ready && !LocalReducedMotion.current) StartPulse()
        Column(
            Modifier
                .pressScale(interaction)
                .size(104.dp)
                .clip(CircleShape)
                .background(c.accent)
                .clickable(interaction, MasarIndication, role = Role.Button, onClick = onClick)
                .semantics { contentDescription = desc }
                .testTag("start"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(sportIcon(sport), null, tint = c.onAccent, modifier = Modifier.size(28.dp))
            Text(stringResource(R.string.record_start), style = MaterialTheme.typography.titleMedium, color = c.onAccent)
        }
    }
}

/** Its own composable, so the endless animation runs only while the ring is on screen. */
@Composable
private fun StartPulse() {
    val pulse = rememberInfiniteTransition(label = "pulse")
    val t by pulse.animateFloat(0f, 1f, infiniteRepeatable(tween(1_600), RepeatMode.Restart), label = "t")
    Box(
        Modifier.size(96.dp).graphicsLayer {
            val s = 1f + 0.35f * t
            scaleX = s; scaleY = s; alpha = 0.45f * (1f - t)
        }.clip(CircleShape).background(MasarTheme.colors.accent),
    )
}

@Composable
private fun AutoPauseChip(on: Boolean, onToggle: () -> Unit) {
    val c = MasarTheme.colors
    val interaction = remember { MutableInteractionSource() }
    Row(
        Modifier.pressScale(interaction).clip(CircleShape).background(c.surfaceRaised)
            .toggleable(on, interaction, MasarIndication, role = Role.Switch, onValueChange = { onToggle() })
            .defaultMinSize(minHeight = 48.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val dot by animateColorAsState(if (on) c.success else c.onSurfaceFaint, label = "dot")
        Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(if (on) R.string.record_auto_pause_on else R.string.record_auto_pause_off), style = MaterialTheme.typography.labelMedium, color = c.onBackground)
    }
}

// ---------------------------------------------------------------- Live

private enum class Controls { RUNNING, PAUSED, LOCKED }

private val CONTROLS_BOTTOM = 20.dp

@Composable
private fun LiveRecording(vm: RecordViewModel, live: LiveSession, units: UnitSystem, onClose: () -> Unit) {
    val c = MasarTheme.colors
    var showMap by rememberSaveable { mutableStateOf(false) }
    var locked by rememberSaveable { mutableStateOf(false) }
    var confirmShort by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    val paused = live.status == SessionStatus.PAUSED
    val bg by animateColorAsState(if (paused) c.surfaceSunken else c.background, MasarMotion.gentle(), label = "bg")
    val controls = when {
        locked -> Controls.LOCKED
        paused -> Controls.PAUSED
        else -> Controls.RUNNING
    }
    val hint = liveHint(live, rememberLocationOn())
    // Locked means locked: the system back gesture must not leave the recorder either.
    BackHandler(locked) {}
    // The paused controls are about twice as tall as the running ones, and taller still with large
    // fonts, so the map card sits on their measured height instead of a fixed offset.
    val density = LocalDensity.current
    val controlHeights = remember { mutableStateMapOf<Controls, Dp>() }
    val cardBottom by animateDpAsState(
        CONTROLS_BOTTOM + (controlHeights[controls] ?: 92.dp) + 20.dp,
        motionOr(MasarMotion.soft()),
        label = "card-bottom",
    )

    Box(Modifier.fillMaxSize().background(bg)) {
        AnimatedContent(showMap, label = "view", transitionSpec = {
            (fadeIn(MasarMotion.gentle()) + scaleIn(MasarMotion.soft(), initialScale = 0.98f)) togetherWith fadeOut(MasarMotion.exit())
        }) { map ->
            if (map) {
                // Collected here: the numbers view has no use for a growing list of points.
                val route by vm.route.collectAsStateWithLifecycle()
                val preview by vm.preview.collectAsStateWithLifecycle()
                Box(Modifier.fillMaxSize()) {
                    RouteMap(
                        route.points, Modifier.fillMaxSize(), cameraMode = CameraMode.FOLLOW, segments = route.runs,
                        fallbackCenter = live.lastPoint ?: preview.location, bottomInset = cardBottom + 118.dp,
                    )
                    BottomScrim(cardBottom + 40.dp)
                    if (hint != null) SignalNotice(hint, Modifier.statusBarsPadding().padding(start = 16.dp, end = 16.dp, top = 72.dp))
                    MapStatsCard(live, units, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = cardBottom))
                }
            } else {
                StatsView(live, units, hint, bottom = cardBottom)
            }
        }
        if (showMap) TopScrim()
        Row(
            Modifier.statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!locked) {
                CircleIconButton(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.record_minimize), onClose)
                Spacer(Modifier.width(12.dp))
            }
            Box(Modifier.weight(1f)) { StatusChip(live) }
            if (live.simulated) { Spacer(Modifier.width(8.dp)); SimulatedPill() }
        }
        // Everything under this sheet of glass ignores touches while locked, the map included.
        if (locked) Box(Modifier.fillMaxSize().pointerInput(Unit) {})
        SplitToast(live.splits, live.sport, units, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 64.dp))

        Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = CONTROLS_BOTTOM).fillMaxWidth()) {
            AnimatedContent(
                controls,
                label = "controls",
                transitionSpec = {
                    (scaleIn(MasarMotion.bounce(), initialScale = 0.85f) + fadeIn(MasarMotion.gentle()))
                        .togetherWith(scaleOut(MasarMotion.exit(), targetScale = 0.9f) + fadeOut(MasarMotion.exit()))
                },
                modifier = Modifier.fillMaxWidth(),
            ) { mode ->
                val measured = Modifier.fillMaxWidth().onSizeChanged { controlHeights[mode] = with(density) { it.height.toDp() } }
                when (mode) {
                    Controls.RUNNING -> Row(measured, horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        CircleIconButton(Icons.Rounded.Lock, stringResource(R.string.record_lock), { locked = true }, size = 60.dp)
                        CircleIconButton(
                            Icons.Rounded.Pause, stringResource(R.string.record_pause), vm::pause,
                            size = 92.dp, container = c.onBackground, tint = c.background,
                            modifier = Modifier.testTag("pause"),
                        )
                        CircleIconButton(
                            if (showMap) Icons.Rounded.BarChart else Icons.Rounded.Map,
                            stringResource(if (showMap) R.string.record_show_stats else R.string.record_show_map),
                            { showMap = !showMap }, size = 60.dp,
                        )
                    }
                    Controls.PAUSED -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = measured) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                            CircleIconButton(
                                Icons.Rounded.PlayArrow, stringResource(R.string.record_resume), vm::resume,
                                size = 92.dp, container = c.accent, tint = c.onAccent, modifier = Modifier.testTag("resume"),
                            )
                            HoldToConfirmButton(
                                Icons.Rounded.Flag, stringResource(R.string.record_finish),
                                onConfirm = { if (live.distanceMeters < 50) confirmShort = true else vm.finish() },
                                size = 92.dp, modifier = Modifier.testTag("finish"),
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(stringResource(DsR.string.hold_to_finish), style = MaterialTheme.typography.labelMedium, color = c.onSurfaceMuted)
                        TextButton(onClick = { confirmDiscard = true }) {
                            Text(stringResource(R.string.record_discard), color = c.danger, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    Controls.LOCKED -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = measured) {
                        HoldToConfirmButton(
                            Icons.Rounded.LockOpen, stringResource(R.string.record_unlock),
                            onConfirm = { locked = false }, size = 80.dp,
                            container = c.surfaceRaised, tint = c.onBackground, ring = c.accentInk, holdMillis = 800,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(stringResource(R.string.record_unlock), style = MaterialTheme.typography.labelMedium, color = c.onSurfaceMuted, modifier = Modifier.clearAndSetSemantics {})
                    }
                }
            }
        }
    }
    if (confirmShort) {
        AlertDialog(
            onDismissRequest = { confirmShort = false },
            title = { Text(stringResource(R.string.record_too_short_title)) },
            text = { Text(stringResource(R.string.record_too_short_body)) },
            confirmButton = { TextButton({ confirmShort = false; vm.finish() }) { Text(stringResource(R.string.record_save_anyway)) } },
            dismissButton = {
                Row {
                    TextButton({ confirmShort = false; vm.discard() }) { Text(stringResource(R.string.record_discard), color = c.danger) }
                    TextButton({ confirmShort = false }) { Text(stringResource(R.string.record_keep_going)) }
                }
            },
        )
    }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.record_discard_title)) },
            text = { Text(stringResource(R.string.record_discard_body)) },
            confirmButton = { TextButton({ confirmDiscard = false; vm.discard() }) { Text(stringResource(R.string.record_discard), color = c.danger) } },
            dismissButton = { TextButton({ confirmDiscard = false }) { Text(stringResource(R.string.record_keep_going)) } },
        )
    }
}

@Composable
private fun StatusChip(live: LiveSession) {
    val c = MasarTheme.colors
    val (color, label) = if (live.signalLost) c.warning to stringResource(R.string.record_status_signal_lost) else when (live.status) {
        SessionStatus.RECORDING -> c.danger to stringResource(R.string.record_status_recording)
        SessionStatus.AUTO_PAUSED -> c.warning to stringResource(R.string.record_status_auto_paused)
        SessionStatus.PAUSED -> c.warning to stringResource(R.string.record_status_paused)
        else -> c.onSurfaceMuted to stringResource(R.string.record_status_acquiring)
    }
    Row(
        Modifier.clip(CircleShape).background(c.surfaceRaised)
            // Announced when it changes, so a runner hears "Auto-paused" without looking.
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The clock runs in both states, and the dot says so.
        if ((live.status == SessionStatus.RECORDING || live.status == SessionStatus.ACQUIRING) && !LocalReducedMotion.current) BlinkingDot(color) else Dot(color)
        Spacer(Modifier.width(8.dp))
        AnimatedContent(label, label = "status") {
            Text(it, style = MaterialTheme.typography.labelMedium, color = c.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Dot(color: Color, modifier: Modifier = Modifier) = Box(modifier.size(8.dp).clip(CircleShape).background(color))

@Composable
private fun BlinkingDot(color: Color) {
    val blink = rememberInfiniteTransition(label = "blink")
    val a by blink.animateFloat(1f, 0.25f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "a")
    Dot(color, Modifier.graphicsLayer { alpha = a })
}

private class Stat(val label: String, val value: String, val unit: String?, val accent: Color? = null, val spoken: String? = null)

@Composable
private fun StatsView(live: LiveSession, units: UnitSystem, hint: SignalHint?, bottom: Dp) = BoxWithConstraints(
    // Ends above the controls at their real height, and scrolls when large text needs more room.
    Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(top = 72.dp, bottom = bottom),
) {
    val c = MasarTheme.colors
    val t = MasarTheme.type
    val roomy = maxHeight > 480.dp
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly,
    ) {
        // Its place is kept while there is nothing to say, so the numbers don't jump when it comes and
        // goes in the middle of a run. A short screen has no room to spare for that.
        Box(Modifier.fillMaxWidth().heightIn(min = if (roomy) 64.dp else 0.dp), contentAlignment = Alignment.Center) {
            if (hint != null) SignalNotice(hint)
        }
        val distanceText = Formatters.distance(live.distanceMeters, units)
        val distanceLabel = stringResource(DsR.string.metric_distance)
        BoxWithConstraints(Modifier.fillMaxWidth().testTag("hero-distance"), contentAlignment = Alignment.Center) {
            // Large font sizes grow the hero up to 1.3×, and a long ride's "123.45" shrinks to
            // fit the width instead of being clipped.
            val capped = t.hero.cappedFontScale()
            val fit = with(LocalDensity.current) { (maxWidth / (distanceText.length * 0.62f)).toSp() }
            val heroStyle = if (capped.fontSize > fit) capped.copy(fontSize = fit, lineHeight = capped.lineHeight * (fit.value / capped.fontSize.value)) else capped
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.semantics(mergeDescendants = true) {}) {
                RollingNumber(distanceText, heroStyle, c.onBackground, description = "$distanceLabel $distanceText")
                Text(distanceUnit(units), style = MaterialTheme.typography.titleMedium, color = c.onSurfaceMuted)
            }
        }
        val grid = buildList {
            add(Stat(stringResource(DsR.string.metric_moving_time), Formatters.duration(live.movingTimeMs), null, spoken = Spoken.duration(live.movingTimeMs)))
            add(Stat(speedLabel(live.sport), Formatters.primarySpeed(live.sport, live.currentSpeed, units), speedUnit(live.sport, units), c.pace))
            add(Stat(speedLabel(live.sport, average = true), Formatters.primarySpeed(live.sport, live.averageSpeed, units), speedUnit(live.sport, units), c.pace))
            add(Stat(stringResource(DsR.string.metric_elevation), Formatters.signed(Formatters.elevation(live.elevationGain, units)), elevationUnit(units), c.elevation))
            live.heartRate?.let { add(Stat(stringResource(DsR.string.metric_heart_rate), it.toString(), stringResource(DsR.string.unit_bpm), c.heart)) }
            live.cadence?.takeIf { it > 0 }?.let { add(Stat(stringResource(R.string.record_cadence), it.toString(), stringResource(R.string.record_spm))) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
            grid.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { s ->
                        MetricBlock(
                            s.label, s.value, s.unit, Modifier.weight(1f),
                            valueStyle = t.metricXL.copy(fontSize = t.metricXL.fontSize * 0.75f).cappedFontScale(),
                            accent = s.accent, rolling = true,
                            valueDescription = s.spoken,
                        )
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun MapStatsCard(live: LiveSession, units: UnitSystem, modifier: Modifier) {
    val c = MasarTheme.colors
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(c.background.copy(alpha = 0.92f)).padding(20.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        MetricBlock(stringResource(DsR.string.metric_distance), Formatters.distance(live.distanceMeters, units), distanceUnit(units), rolling = true, accent = c.distance)
        MetricBlock(stringResource(DsR.string.metric_time), Formatters.duration(live.movingTimeMs), null, rolling = true, valueDescription = Spoken.duration(live.movingTimeMs))
        MetricBlock(speedLabel(live.sport), Formatters.primarySpeed(live.sport, live.currentSpeed, units), null, rolling = true, accent = c.pace)
    }
}

/** A card drops in for each completed split, then leaves on its own after four seconds. */
@Composable
private fun SplitToast(splits: List<Split>, sport: Sport, units: UnitSystem, modifier: Modifier) {
    var shownFor by remember { mutableIntStateOf(splits.size) }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(splits.size) {
        if (splits.size > shownFor) {
            shownFor = splits.size
            visible = true
            delay(4_000)
            visible = false
        }
    }
    val c = MasarTheme.colors
    AnimatedVisibility(
        visible && splits.isNotEmpty(),
        modifier = modifier,
        enter = slideInVertically(MasarMotion.bounceOffset) { -it } + fadeIn(),
        exit = slideOutVertically(MasarMotion.exit()) { -it } + fadeOut(MasarMotion.exit()),
    ) {
        val s = splits.last()
        Row(
            Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
                .clip(CircleShape).background(c.accent).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.record_split_title, stringResource(if (units == UnitSystem.METRIC) R.string.record_split_unit_km else R.string.record_split_unit_mi), s.index),
                style = MaterialTheme.typography.labelLarge, color = c.onAccent,
            )
            Spacer(Modifier.width(12.dp))
            Text(
                Formatters.primarySpeed(sport, s.speed, units) + " " + speedUnit(sport, units),
                style = MasarTheme.type.metricS, color = c.onAccent, textAlign = TextAlign.Center,
            )
        }
    }
}

/** Shown above the bottom bar on every other screen while recording; tap to go back. */
@Composable
fun LiveSessionBar(live: LiveSession, units: UnitSystem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = MasarTheme.colors
    val interaction = remember { MutableInteractionSource() }
    // The clock ticks every second, so the spoken text says how far and how long when asked.
    val desc = stringResource(R.string.record_live_bar_cd) + ", " + Formatters.distance(live.distanceMeters, units) + " " + distanceUnit(units) +
        ", " + Spoken.duration(live.movingTimeMs)
    Row(
        modifier
            .pressScale(interaction, 0.97f)
            .fillMaxWidth()
            .clip(CircleShape)
            .background(c.accent)
            .clickable(interaction, MasarIndication, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = desc }
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(sportIcon(live.sport), null, tint = c.onAccent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            Formatters.distance(live.distanceMeters, units) + " " + distanceUnit(units),
            style = MasarTheme.type.metricS, color = c.onAccent,
        )
        Spacer(Modifier.width(14.dp))
        Text(Formatters.duration(live.movingTimeMs), style = MasarTheme.type.metricS, color = c.onAccent.copy(alpha = 0.75f))
        Spacer(Modifier.width(10.dp))
        // The bar opens the recorder; it shows the state in words and a chevron, never a
        // pause/play glyph that looks like a button doing the opposite.
        val state = if (live.signalLost) R.string.record_status_signal_lost else when (live.status) {
            SessionStatus.PAUSED -> R.string.record_status_paused
            SessionStatus.AUTO_PAUSED -> R.string.record_auto_paused_short
            SessionStatus.ACQUIRING -> R.string.record_status_acquiring
            else -> null
        }
        Text(
            state?.let { stringResource(it) }.orEmpty(), style = MaterialTheme.typography.labelMedium, color = c.onAccent,
            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End, modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(4.dp))
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = c.onAccent)
    }
}
