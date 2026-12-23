package com.fourat.masar.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsBike
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhonelinkErase
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.fourat.masar.core.model.LiveSession
import com.fourat.masar.core.model.SessionStatus
import com.fourat.masar.core.model.Sport
import com.fourat.masar.core.model.WearCommand
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val Ink = Color(0xFF000000)
private val Volt = Color(0xFFD4FF3A)
private val Raised = Color(0xFF1E2326)
private val Muted = Color(0xFFA7AFB3)
private val Heart = Color(0xFFF25C7E)
private val Numerals = FontFamily(Font(R.font.barlowcondensed_semibold, FontWeight.SemiBold), Font(R.font.barlowcondensed_medium, FontWeight.Medium))

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        val link = PhoneLink.get(this)
        setContent {
            MaterialTheme {
                WearApp(link)
            }
        }
    }
}

@Composable
private fun WearApp(link: PhoneLink) {
    val context = LocalContext.current
    val live by link.live.collectAsStateWithLifecycle()
    val imperial by link.imperial.collectAsStateWithLifecycle()
    val phone by link.phone.collectAsStateWithLifecycle()
    val bpm by HeartRateService.bpm.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            link.attach()
            try { link.refresh(); kotlinx.coroutines.awaitCancellation() } finally { link.detach() }
        }
    }
    // The watch measures heart rate for as long as the phone is recording.
    LaunchedEffect(live.isActive) { if (live.isActive) HeartRateService.start(context) else HeartRateService.stop(context) }

    Box(Modifier.fillMaxSize().background(Ink), contentAlignment = Alignment.Center) {
        AnimatedContent(
            targetState = live.isActive, label = "screen",
            transitionSpec = { (fadeIn() + scaleIn(spring(0.6f, 400f), initialScale = 0.9f)) togetherWith fadeOut() },
        ) { active ->
            if (active) LiveScreen(live, imperial, bpm ?: live.heartRate, link)
            else StartScreen(phone, link)
        }
    }
}

@Composable
private fun StartScreen(phone: PhoneState, link: PhoneLink) {
    val scope = rememberCoroutineScope()
    var sport by remember { mutableStateOf(Sport.RUN) }
    var sending by remember { mutableStateOf(false) }
    val context = LocalContext.current
    fun start() {
        sending = true
        scope.launch {
            // The phone answers with a live session; if none comes the button is free again.
            link.send(WearCommand.Start(sport))
            delay(2500)
            sending = false
        }
    }
    // Starts once the question is answered, whatever the answer: heart rate is a bonus, and the
    // system dialog must not cover a run that has already begun.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { start() }
    ScrollingColumn(horizontal = 18.dp) {
        if (phone == PhoneState.MISSING) {
            Icon(Icons.Rounded.PhonelinkErase, null, tint = Muted, modifier = Modifier.size(22.dp))
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.no_phone), color = Muted, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
        } else {
            Text(stringResource(R.string.app_name), color = Muted, style = MaterialTheme.typography.labelSmall)
            Spacer(Modifier.height(8.dp))
        }
        Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            SportChip(Icons.AutoMirrored.Rounded.DirectionsRun, stringResource(R.string.run), sport == Sport.RUN) { sport = Sport.RUN }
            SportChip(Icons.AutoMirrored.Rounded.DirectionsBike, stringResource(R.string.ride), sport == Sport.RIDE) { sport = Sport.RIDE }
            SportChip(Icons.AutoMirrored.Rounded.DirectionsWalk, stringResource(R.string.walk), sport == Sport.WALK) { sport = Sport.WALK }
        }
        Spacer(Modifier.height(12.dp))
        RoundAction(Icons.Rounded.PlayArrow, stringResource(R.string.start), Volt, Ink, size = 72.dp, enabled = !sending) {
            val missing = HeartRateService.missingPermissions(context)
            if (missing.isEmpty()) start() else permission.launch(missing)
        }
        Spacer(Modifier.height(6.dp))
        Text(stringResource(if (sending) R.string.starting_on_phone else R.string.records_on_phone), color = Muted, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun LiveScreen(live: LiveSession, imperial: Boolean, bpm: Int?, link: PhoneLink) {
    val scope = rememberCoroutineScope()
    var confirmFinish by remember { mutableStateOf(false) }
    LaunchedEffect(confirmFinish) { if (confirmFinish) { delay(3000); confirmFinish = false } }
    var unreachable by remember { mutableStateOf(false) }
    // While it records, the phone writes every few seconds. Silence means the numbers are old.
    // Counted only while the screen is on: raising the wrist must not greet with a false alarm.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(live, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            unreachable = false
            if (live.status == SessionStatus.RECORDING) { delay(20_000); unreachable = true }
        }
    }
    fun send(command: WearCommand) { scope.launch { if (!link.send(command)) unreachable = true } }
    val paused = live.status == SessionStatus.PAUSED || live.status == SessionStatus.AUTO_PAUSED
    val unit = stringResource(if (imperial) R.string.mi else R.string.km)
    val small = TextStyle(fontFamily = Numerals, fontWeight = FontWeight.Medium, fontSize = 20.sp)
    ScrollingColumn(horizontal = 16.dp) {
        // The moving time stays while paused: it is what someone looks at when they stop.
        Text(WearFormat.duration(live.movingTimeMs), color = if (paused) Volt else Color.White, style = small)
        Text(
            WearFormat.distance(live.distanceMeters, imperial),
            color = Color.White, style = TextStyle(fontFamily = Numerals, fontWeight = FontWeight.SemiBold, fontSize = 52.sp, lineHeight = 52.sp),
        )
        Text(
            if (paused) unit + " · " + stringResource(R.string.paused) else unit,
            color = if (paused) Volt else Muted, style = MaterialTheme.typography.labelSmall,
        )
        // One line for the pace and for messages, so nothing below moves under the finger.
        val message = when {
            confirmFinish -> stringResource(R.string.tap_again) to Volt
            unreachable -> stringResource(R.string.no_phone) to Heart
            else -> null
        }
        Box(Modifier.padding(top = 6.dp, bottom = 8.dp).heightIn(min = 26.dp), contentAlignment = Alignment.Center) {
            if (message != null) {
                Text(message.first, color = message.second, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(WearFormat.pace(live.currentSpeed, imperial, live.sport.showsPace), color = Color.White, style = small)
                    Spacer(Modifier.width(2.dp))
                    val paceUnit = when {
                        live.sport.showsPace -> if (imperial) R.string.per_mi else R.string.per_km
                        else -> if (imperial) R.string.mph else R.string.kmh
                    }
                    Text(stringResource(paceUnit), color = Muted, style = MaterialTheme.typography.labelSmall)
                    Spacer(Modifier.width(10.dp))
                    Icon(Icons.Rounded.Favorite, stringResource(R.string.heart_rate), tint = Heart, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(3.dp))
                    Text(bpm?.toString() ?: "--", color = Color.White, style = small)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            RoundAction(
                if (live.status == SessionStatus.PAUSED) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                stringResource(if (live.status == SessionStatus.PAUSED) R.string.resume else R.string.pause),
                Raised, Color.White,
            ) { send(if (live.status == SessionStatus.PAUSED) WearCommand.Resume else WearCommand.Pause) }
            RoundAction(Icons.Rounded.Flag, stringResource(if (confirmFinish) R.string.tap_again else R.string.finish), if (confirmFinish) Volt else Raised, if (confirmFinish) Ink else Color.White) {
                if (confirmFinish) { confirmFinish = false; send(WearCommand.Finish) } else confirmFinish = true
            }
        }
    }
}

/** Centred when it fits; a small round watch or large text scrolls instead of losing the buttons. */
@Composable
private fun ScrollingColumn(horizontal: Dp, content: @Composable ColumnScope.() -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(horizontal = horizontal),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center, content = content,
    )
}

@Composable
private fun SportChip(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).padding(2.dp).clip(CircleShape).background(if (selected) Color.White else Raised)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = if (selected) Ink else Color.White, modifier = Modifier.size(22.dp)) }
}

@Composable
private fun RoundAction(icon: ImageVector, label: String, bg: Color, fg: Color, size: Dp = 52.dp, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.size(size).clip(CircleShape).background(if (enabled) bg else bg.copy(alpha = 0.5f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = fg, modifier = Modifier.size(size * 0.46f)) }
}
