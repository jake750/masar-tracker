package com.fourat.masar.feature.record.ui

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.fourat.masar.core.designsystem.R as DsR
import com.fourat.masar.core.designsystem.component.ButtonTone
import com.fourat.masar.core.designsystem.component.CircleIconButton
import com.fourat.masar.core.designsystem.component.GpsPill
import com.fourat.masar.core.designsystem.component.HoldToConfirmButton
import com.fourat.masar.core.designsystem.component.MasarButton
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
    vm: RecordViewModel = hiltViewModel(),
) {
    val live by vm.live.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    LaunchedEffect(saved) {
        saved?.let { onSaved(it.workoutId); vm.consumeSaved() }
    }
    val idle = !live.isActive
    Box(Modifier.fillMaxSize().background(MasarTheme.colors.background)) {
        AnimatedContent(
            targetState = idle,
            transitionSpec = { fadeIn(MasarMotion.gentle()) togetherWith fadeOut(MasarMotion.exit()) },
            label = "record-mode",
        ) { isIdle ->
            if (isIdle) PreStart(vm, settings.lastSport, settings.simulateGps, settings.autoPause, autoStart, onClose)
            else LiveRecording(vm, live, settings.units, onClose)
        }
    }
}

// ---------------------------------------------------------------- Pre-start

@Composable
private fun PreStart(vm: RecordViewModel, sport: Sport, simulate: Boolean, autoPause: Boolean, autoStart: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    val c = MasarTheme.colors
    var permissionsDone by remember { mutableStateOf(RecordPermissions.hasPreciseLocation(context)) }
    val preview by vm.preview.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(permissionsDone, simulate) {
        if (permissionsDone && !simulate) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            vm.startPreview()
            try { kotlinx.coroutines.awaitCancellation() } finally { vm.stopPreview() }
        }
    }
    LaunchedEffect(autoStart, permissionsDone) { if (autoStart && permissionsDone) vm.autoStartOnce() }
    val signal = if (simulate) GpsSignal.STRONG else GpsSignal.from(preview.accuracy)

    Box(Modifier.fillMaxSize()) {
        RouteMap(
            points = emptyList(),
            fallbackCenter = if (simulate) vm.demoStart else preview.location ?: vm.demoStart,
            modifier = Modifier.fillMaxSize(),
            interactive = true,
        )
        TopScrim()
        Row(
            Modifier.statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircleIconButton(Icons.Rounded.Close, stringResource(R.string.record_minimize), onClose)
            Spacer(Modifier.weight(1f))
            if (simulate) SimulatedPill() else GpsPill(signal)
        }
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                .background(c.background)
                .navigationBarsPadding()
                .padding(top = 24.dp, bottom = 16.dp),
        ) {
            AnimatedContent(permissionsDone, label = "gate", transitionSpec = { fadeIn() togetherWith fadeOut(MasarMotion.exit()) }) { ok ->
                if (!ok) {
                    PermissionFlow(onComplete = { permissionsDone = true }, includeOptional = true)
                } else {
                    Column(Modifier.padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.record_ready_title), style = MaterialTheme.typography.titleLarge, color = c.onBackground, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(16.dp))
                        SportSelector(sport, vm::setSport, Modifier.fillMaxWidth())
                        Spacer(Modifier.height(24.dp))
                        StartButton(sport, ready = signal != GpsSignal.NONE) { vm.start(sport) }
                        Spacer(Modifier.height(16.dp))
                        AutoPauseChip(autoPause, vm::toggleAutoPause)
                    }
                }
            }
        }
    }
}

@Composable
private fun BoxScope.TopScrim() {
    val bg = MasarTheme.colors.background
    Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(140.dp).background(Brush.verticalGradient(listOf(bg.copy(alpha = 0.85f), Color.Transparent))))
}

@Composable
private fun SimulatedPill() {
    val c = MasarTheme.colors
    Row(
        Modifier.clip(CircleShape).background(c.surfaceRaised).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Route, null, tint = c.accentInk, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.record_simulated), style = MaterialTheme.typography.labelMedium, color = c.onBackground)
    }
}

/** The one big button. It breathes once the GPS is ready, so "you can go now" needs no words. */
@Composable
private fun StartButton(sport: Sport, ready: Boolean, onClick: () -> Unit) {
    val c = MasarTheme.colors
    val reduced = LocalReducedMotion.current
    val pulse = rememberInfiniteTransition(label = "pulse")
    val t by pulse.animateFloat(0f, 1f, infiniteRepeatable(tween(1_600), RepeatMode.Restart), label = "t")
    val interaction = remember { MutableInteractionSource() }
    val desc = stringResource(R.string.record_start_cd, sportName(sport))
    Box(Modifier.size(132.dp), contentAlignment = Alignment.Center) {
        if (ready && !reduced) {
            Box(
                Modifier.size(96.dp).graphicsLayer {
                    val s = 1f + 0.35f * t
                    scaleX = s; scaleY = s; alpha = 0.45f * (1f - t)
                }.clip(CircleShape).background(c.accent),
            )
        }
        Column(
            Modifier
                .pressScale(interaction)
                .size(104.dp)
                .clip(CircleShape)
                .background(c.accent)
                .clickable(interaction, null, role = Role.Button, onClick = onClick)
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

@Composable
private fun AutoPauseChip(on: Boolean, onToggle: () -> Unit) {
    val c = MasarTheme.colors
    val interaction = remember { MutableInteractionSource() }
    Row(
        Modifier.pressScale(interaction).clip(CircleShape).background(c.surfaceRaised)
            .clickable(interaction, null, role = Role.Switch, onClick = onToggle)
            .padding(horizontal = 14.dp, vertical = 10.dp),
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
    val route by vm.route.collectAsStateWithLifecycle()
    val paused = live.status == SessionStatus.PAUSED
    val bg by animateColorAsState(if (paused) c.surfaceSunken else c.background, MasarMotion.gentle(), label = "bg")
    val controls = when {
        locked -> Controls.LOCKED
        paused -> Controls.PAUSED
        else -> Controls.RUNNING
    }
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
                Box(Modifier.fillMaxSize()) {
                    RouteMap(route, Modifier.fillMaxSize(), cameraMode = CameraMode.FOLLOW, fallbackCenter = live.lastPoint, bottomInset = cardBottom + 118.dp)
                    MapStatsCard(live, units, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = cardBottom))
                }
            } else {
                StatsView(live, units)
            }
        }
        if (showMap) TopScrim()
        Row(
            Modifier.statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircleIconButton(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.record_minimize), onClose)
            Spacer(Modifier.width(12.dp))
            StatusChip(live)
            Spacer(Modifier.weight(1f))
            if (live.simulated) SimulatedPill()
        }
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
                        Text(stringResource(R.string.record_unlock), style = MaterialTheme.typography.labelMedium, color = c.onSurfaceMuted)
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
    val (color, label) = when (live.status) {
        SessionStatus.RECORDING -> c.danger to stringResource(R.string.record_status_recording)
        SessionStatus.AUTO_PAUSED -> c.warning to stringResource(R.string.record_status_auto_paused)
        SessionStatus.PAUSED -> c.warning to stringResource(R.string.record_status_paused)
        else -> c.onSurfaceMuted to stringResource(R.string.record_status_acquiring)
    }
    val reduced = LocalReducedMotion.current
    val blink = rememberInfiniteTransition(label = "blink")
    val a by blink.animateFloat(1f, 0.25f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "a")
    Row(
        Modifier.clip(CircleShape).background(c.surfaceRaised)
            // Announced when it changes, so a runner hears "Auto-paused" without looking.
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).graphicsLayer { alpha = if (reduced || live.status != SessionStatus.RECORDING) 1f else a }.clip(CircleShape).background(color))
        Spacer(Modifier.width(8.dp))
        AnimatedContent(label, label = "status") { Text(it, style = MaterialTheme.typography.labelMedium, color = c.onBackground, maxLines = 1) }
    }
}

@Composable
private fun StatsView(live: LiveSession, units: UnitSystem) {
    val c = MasarTheme.colors
    val t = MasarTheme.type
    Column(
        Modifier.fillMaxSize().statusBarsPadding().padding(top = 72.dp, start = 24.dp, end = 24.dp, bottom = 170.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly,
    ) {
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
        val movingSpoken = Spoken.duration(live.movingTimeMs)
        val grid = buildList {
            add(Triple(stringResource(DsR.string.metric_moving_time), Formatters.duration(live.movingTimeMs), null as String?) to null as Color?)
            add(Triple(speedLabel(live.sport), Formatters.primarySpeed(live.sport, live.currentSpeed, units), speedUnit(live.sport, units)) to c.pace)
            add(Triple(speedLabel(live.sport, average = true), Formatters.primarySpeed(live.sport, live.averageSpeed, units), speedUnit(live.sport, units)) to c.pace)
            add(Triple(stringResource(DsR.string.metric_elevation), "+" + Formatters.elevation(live.elevationGain, units), elevationUnit(units)) to c.elevation)
            live.heartRate?.let { add(Triple(stringResource(DsR.string.metric_heart_rate), it.toString(), stringResource(DsR.string.unit_bpm)) to c.heart) }
            live.cadence?.takeIf { it > 0 }?.let { add(Triple(stringResource(R.string.record_cadence), it.toString(), stringResource(R.string.record_spm)) to null) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
            grid.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { (m, accent) ->
                        MetricBlock(
                            m.first, m.second, m.third, Modifier.weight(1f),
                            valueStyle = t.metricXL.copy(fontSize = t.metricXL.fontSize * 0.75f).cappedFontScale(),
                            accent = accent, rolling = true,
                            valueDescription = if (m.third == null && m.second == Formatters.duration(live.movingTimeMs)) movingSpoken else null,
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
            Modifier.clip(CircleShape).background(c.accent).padding(horizontal = 20.dp, vertical = 12.dp),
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
    val desc = stringResource(R.string.record_live_bar_cd)
    Row(
        modifier
            .pressScale(interaction, 0.97f)
            .fillMaxWidth()
            .clip(CircleShape)
            .background(c.accent)
            .clickable(interaction, null, role = Role.Button, onClick = onClick)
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
        Spacer(Modifier.weight(1f))
        // The bar opens the recorder; it shows the state in words and a chevron, never a
        // pause/play glyph that looks like a button doing the opposite.
        if (live.status == SessionStatus.PAUSED || live.status == SessionStatus.AUTO_PAUSED) {
            Text(
                stringResource(if (live.status == SessionStatus.PAUSED) R.string.record_status_paused else R.string.record_status_auto_paused),
                style = MaterialTheme.typography.labelMedium, color = c.onAccent, maxLines = 1,
            )
            Spacer(Modifier.width(4.dp))
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = c.onAccent)
    }
}
