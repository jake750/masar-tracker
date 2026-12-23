package com.fourat.masar.feature.challenges

import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.fourat.masar.core.data.challenge.ChallengeRepository
import com.fourat.masar.core.data.repo.SettingsRepository
import com.fourat.masar.core.data.repo.Weeks
import com.fourat.masar.core.data.repo.WorkoutRepository
import com.fourat.masar.core.designsystem.R as DsR
import com.fourat.masar.core.designsystem.chart.Meter
import com.fourat.masar.core.designsystem.component.ButtonTone
import com.fourat.masar.core.designsystem.component.EmptyState
import com.fourat.masar.core.designsystem.component.MasarButton
import com.fourat.masar.core.designsystem.component.MasarCard
import com.fourat.masar.core.designsystem.component.sportIcon
import com.fourat.masar.core.designsystem.component.staggeredAppear
import com.fourat.masar.core.designsystem.format.Formatters
import com.fourat.masar.core.designsystem.format.distanceUnit
import com.fourat.masar.core.designsystem.format.elevationUnit
import com.fourat.masar.core.designsystem.format.numerals
import com.fourat.masar.core.designsystem.format.sportName
import com.fourat.masar.core.designsystem.theme.MasarTheme
import com.fourat.masar.core.model.Challenge
import com.fourat.masar.core.model.ChallengeMember
import com.fourat.masar.core.model.ChallengeMetric
import com.fourat.masar.core.model.Sport
import com.fourat.masar.core.model.UnitSystem
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ChallengesState(val challenges: List<Challenge> = emptyList(), val me: String = "", val loaded: Boolean = false, val nowMs: Long = 0)

sealed interface ChallengeEvent {
    data class Joined(val title: String) : ChallengeEvent
    data class Progress(val from: String) : ChallengeEvent
    data object Unknown : ChallengeEvent
    data object Invalid : ChallengeEvent
    data class Share(val invite: Boolean, val title: String, val link: String) : ChallengeEvent
}

@HiltViewModel
class ChallengesViewModel @Inject constructor(
    private val repo: ChallengeRepository,
    private val workouts: WorkoutRepository,
    private val settings: SettingsRepository,
) : ViewModel() {
    private val _events = Channel<ChallengeEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    /** "My" member is always recomputed from local workouts, so the board is live. */
    val state: StateFlow<ChallengesState> = combine(repo.observe(), workouts.observeWorkouts(), settings.settings, Weeks.hours()) { list, ws, s, hour ->
        val me = s.displayName
        val now = hour.toInstant().toEpochMilli()
        ChallengesState(
            list.map { c ->
                val mine = ChallengeMember(me, repo.myValue(c, ws), now, isMe = true)
                c.copy(members = (c.members.filterNot { it.isMe } + mine).sortedByDescending { it.value })
            },
            me, true, now,
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChallengesState())

    /** Runs [then] once the name is stored: whatever it sends must already carry it. */
    fun setName(name: String, then: () -> Unit) = viewModelScope.launch { settings.setDisplayName(name); then() }

    private suspend fun myName() = settings.current().displayName

    fun create(title: String, metric: ChallengeMetric, target: Double, sport: Sport?) = viewModelScope.launch {
        repo.create(title, metric, target, sport, myName(), System.currentTimeMillis())
    }

    fun delete(id: String) = viewModelScope.launch { repo.delete(id) }

    fun import(link: String) = viewModelScope.launch {
        val ev = when (val r = repo.import(link.trim(), myName(), System.currentTimeMillis())) {
            is ChallengeRepository.Imported.Joined -> ChallengeEvent.Joined(r.challenge.title)
            is ChallengeRepository.Imported.Progress -> ChallengeEvent.Progress(r.from)
            ChallengeRepository.Imported.UnknownChallenge -> ChallengeEvent.Unknown
            ChallengeRepository.Imported.Invalid -> ChallengeEvent.Invalid
        }
        _events.send(ev)
    }

    fun invite(c: Challenge) = share(c, invite = true)
    fun sendProgress(c: Challenge) = share(c, invite = false)

    private fun share(c: Challenge, invite: Boolean) = viewModelScope.launch {
        val saved = repo.updateMine(repo.get(c.id) ?: c, c.members.first { it.isMe }.value, myName(), System.currentTimeMillis())
        val link = if (invite) repo.inviteLink(saved) else repo.progressLink(saved, saved.members.first { it.isMe })
        _events.send(ChallengeEvent.Share(invite, c.title, link))
    }
}

@Composable
fun ChallengesScreen(contentPadding: PaddingValues, pendingLink: String? = null, onLinkConsumed: () -> Unit = {}, vm: ChallengesViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val c = MasarTheme.colors
    val context = LocalContext.current
    val resources = LocalResources.current
    val snackbar = remember { SnackbarHostState() }
    var creating by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Challenge?>(null) }
    var askName by remember { mutableStateOf<(() -> Unit)?>(null) }
    LaunchedEffect(pendingLink, s.loaded) {
        if (pendingLink != null && s.loaded) {
            if (s.me.isBlank()) askName = { vm.import(pendingLink) } else vm.import(pendingLink)
            onLinkConsumed()
        }
    }
    LaunchedEffect(resources) {
        vm.events.collect { e ->
            val message = when (e) {
                is ChallengeEvent.Joined -> resources.getString(R.string.joined, e.title)
                is ChallengeEvent.Progress -> resources.getString(R.string.progress_from, e.from)
                ChallengeEvent.Unknown -> resources.getString(R.string.unknown_challenge)
                ChallengeEvent.Invalid -> resources.getString(R.string.invalid_link)
                is ChallengeEvent.Share -> {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, shareText(resources, e))
                    context.startActivity(Intent.createChooser(send, null))
                    return@collect
                }
            }
            // Its own coroutine: showing waits until the message is gone, and an invite tapped
            // meanwhile would open the share sheet seconds late.
            launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(message) }
        }
    }
    fun withName(action: () -> Unit) { if (s.me.isBlank()) askName = action else action() }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding().testTag("challenges"),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Column(Modifier.padding(top = 24.dp)) {
                    Text(stringResource(R.string.challenges_title), style = MaterialTheme.typography.displaySmall, color = c.onBackground, modifier = Modifier.semantics { heading() })
                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(R.string.challenges_subtitle), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceMuted)
                    Spacer(Modifier.height(16.dp))
                    Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MasarButton(stringResource(R.string.new_challenge), { withName { creating = true } }, icon = Icons.Rounded.Add, modifier = Modifier.weight(1f).fillMaxHeight(), contentPadding = ButtonPadding)
                        MasarButton(stringResource(R.string.paste_link), {
                            val text = context.getSystemService<ClipboardManager>()?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                            val link = findLink(text)
                            if (link != null) withName { vm.import(link) } else vm.import(text)
                        }, tone = ButtonTone.Tonal, icon = Icons.Rounded.ContentPaste, modifier = Modifier.weight(1f).fillMaxHeight(), contentPadding = ButtonPadding)
                    }
                }
            }
            if (s.loaded && s.challenges.isEmpty()) {
                item {
                    EmptyState(
                        stringResource(R.string.ch_empty_title), stringResource(R.string.ch_empty_body), Modifier.fillMaxWidth().padding(top = 24.dp),
                        art = {
                            Box(Modifier.size(120.dp).clip(CircleShape).background(c.surfaceRaised), contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Groups, null, tint = c.accentInk, modifier = Modifier.size(56.dp))
                            }
                        },
                    )
                }
            }
            itemsIndexed(s.challenges, key = { _, ch -> ch.id }) { i, ch ->
                ChallengeCard(
                    ch, s.nowMs, Modifier.animateItem().staggeredAppear(i, ch.id),
                    onInvite = { withName { vm.invite(ch) } },
                    onProgress = { withName { vm.sendProgress(ch) } },
                    onDelete = { deleting = ch },
                )
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = contentPadding.calculateBottomPadding() + 8.dp))
    }
    if (creating) CreateDialog(onDismiss = { creating = false }) { t, m, target, sp -> vm.create(t, m, target, sp); creating = false }
    askName?.let { pending ->
        NameDialog(onDismiss = { askName = null }) { name -> askName = null; vm.setName(name, pending) }
    }
    deleting?.let { ch ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.delete_title, ch.title)) },
            text = { Text(stringResource(R.string.delete_body)) },
            confirmButton = { TextButton({ vm.delete(ch.id); deleting = null }) { Text(stringResource(R.string.delete), color = c.danger) } },
            dismissButton = { TextButton({ deleting = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private val ButtonPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)

@Composable
private fun ChallengeCard(ch: Challenge, now: Long, modifier: Modifier, onInvite: () -> Unit, onProgress: () -> Unit, onDelete: () -> Unit) {
    val c = MasarTheme.colors
    val units = MasarTheme.units
    val daysLeft = remember(ch.weekEndMs, now) { daysLeft(ch.weekEndMs, now) }
    MasarCard(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(ch.title, style = MaterialTheme.typography.titleLarge, color = c.onBackground, modifier = Modifier.semantics { heading() })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ch.sport?.let {
                        Icon(sportIcon(it), sportName(it), tint = c.onSurfaceMuted, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(
                        stringResource(R.string.target, metricValue(ch.metric, ch.target, units, round = true)) + " · " + when {
                            now >= ch.weekEndMs -> stringResource(R.string.ended)
                            daysLeft <= 0 -> stringResource(R.string.last_day)
                            else -> pluralStringResource(R.plurals.days_left, daysLeft, daysLeft)
                        },
                        style = MaterialTheme.typography.labelMedium, color = c.onSurfaceMuted,
                    )
                }
            }
            IconButton(onDelete) { Icon(Icons.Rounded.Delete, stringResource(R.string.delete), tint = c.onSurfaceFaint) }
        }
        Spacer(Modifier.height(14.dp))
        ch.members.forEachIndexed { rank, m ->
            if (rank > 0) Spacer(Modifier.height(12.dp))
            Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(28.dp).clip(CircleShape).background(if (rank == 0) c.accent else c.surfaceRaised),
                    contentAlignment = Alignment.Center,
                ) { Text("${rank + 1}", style = MasarTheme.type.metricS.copy(fontSize = MasarTheme.type.metricS.fontSize * 0.8f), color = if (rank == 0) c.onAccent else c.onBackground) }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Row {
                        Text(
                            if (m.isMe) stringResource(R.string.you) else m.name,
                            style = MaterialTheme.typography.labelLarge, color = c.onBackground, modifier = Modifier.weight(1f),
                        )
                        Text(numerals(metricValue(ch.metric, m.value, units)), style = MasarTheme.type.metricS, color = c.onBackground)
                    }
                    Spacer(Modifier.height(4.dp))
                    Meter((m.value / ch.target).toFloat(), if (m.isMe) c.accentInk else c.pace, thickness = 8.dp)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MasarButton(stringResource(R.string.invite), onInvite, tone = ButtonTone.Tonal, icon = Icons.Rounded.PersonAdd, modifier = Modifier.fillMaxHeight(), contentPadding = ButtonPadding)
            MasarButton(stringResource(R.string.send_progress), onProgress, tone = ButtonTone.Ink, icon = Icons.AutoMirrored.Rounded.Send, modifier = Modifier.weight(1f).fillMaxHeight(), contentPadding = ButtonPadding)
        }
    }
}

@Composable
private fun metricValue(metric: ChallengeMetric, value: Double, units: UnitSystem, round: Boolean = false): String = when (metric) {
    // Targets are round numbers in the unit they were set in ("20 km"); a friend who uses miles
    // sees the exact "12.43 mi", not a 12 that would never match the bar.
    ChallengeMetric.DISTANCE -> Formatters.distance(value, units).let { if (round) it.removeSuffix(".00").removeSuffix(".0") else it } + " " + distanceUnit(units)
    ChallengeMetric.MOVING_TIME ->
        if (round && value % 3_600_000 == 0.0) "${(value / 3_600_000).toInt()} ${stringResource(DsR.string.unit_h)}" else Formatters.duration(value.toLong())
    ChallengeMetric.ELEVATION -> Formatters.elevation(value, units) + " " + elevationUnit(units)
    ChallengeMetric.ACTIVITIES -> pluralStringResource(R.plurals.activities_count, value.toInt(), value.toInt())
}

@Composable
private fun Chip(text: String, on: Boolean, onClick: () -> Unit) {
    val c = MasarTheme.colors
    Text(
        text, style = MaterialTheme.typography.labelLarge, color = if (on) c.onAccent else c.onBackground,
        modifier = Modifier.clip(CircleShape).background(if (on) c.accent else c.surfaceRaised)
            .selectable(on, role = Role.RadioButton, onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
    )
}

@Composable
private fun CreateDialog(onDismiss: () -> Unit, onCreate: (String, ChallengeMetric, Double, Sport?) -> Unit) {
    val units = MasarTheme.units
    val defaultTitle = stringResource(R.string.default_title)
    var title by rememberSaveable { mutableStateOf("") }
    var metric by rememberSaveable { mutableStateOf(ChallengeMetric.DISTANCE) }
    var sport by rememberSaveable { mutableStateOf<Sport?>(null) }
    val targets = when (metric) {
        ChallengeMetric.DISTANCE -> (if (units == UnitSystem.METRIC) listOf(10, 20, 30, 50, 100).map { it * 1000.0 } else listOf(5, 10, 20, 30, 60).map { it * Formatters.METERS_PER_MILE })
        ChallengeMetric.MOVING_TIME -> listOf(1, 2, 3, 5, 8).map { it * 3_600_000.0 }
        ChallengeMetric.ELEVATION -> if (units == UnitSystem.METRIC) listOf(200, 500, 1000, 2000).map { it.toDouble() } else listOf(500, 1000, 2500, 5000).map { it / Formatters.FEET_PER_METER }
        ChallengeMetric.ACTIVITIES -> listOf(2, 3, 4, 5, 7).map { it.toDouble() }
    }
    var target by rememberSaveable(metric) { mutableDoubleStateOf(targets[1]) }
    val c = MasarTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.new_challenge)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    title, { title = it.take(40) }, placeholder = { Text(defaultTitle) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                )
                Text(stringResource(R.string.ch_measure), style = MasarTheme.type.overline, color = c.onSurfaceMuted)
                FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        ChallengeMetric.DISTANCE to R.string.ch_metric_distance, ChallengeMetric.MOVING_TIME to R.string.ch_metric_time,
                        ChallengeMetric.ELEVATION to R.string.ch_metric_climb, ChallengeMetric.ACTIVITIES to R.string.metric_count,
                    ).forEach { (m, label) -> Chip(stringResource(label), metric == m) { metric = m } }
                }
                Text(stringResource(R.string.goal), style = MasarTheme.type.overline, color = c.onSurfaceMuted)
                FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    targets.forEach { t -> Chip(metricValue(metric, t, units, round = true), kotlin.math.abs(t - target) < 1) { target = t } }
                }
                FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip(stringResource(R.string.any_sport), sport == null) { sport = null }
                    Sport.entries.forEach { sp -> Chip(sportName(sp), sport == sp) { sport = sp } }
                }
            }
        },
        confirmButton = { TextButton({ onCreate(title.ifBlank { defaultTitle }, metric, target, sport) }) { Text(stringResource(R.string.create)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun NameDialog(onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.your_name)) },
        text = {
            Column {
                Text(stringResource(R.string.your_name_body), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    name, { name = it.take(24) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions { if (name.isNotBlank()) onSave(name) },
                )
            }
        },
        confirmButton = { TextButton({ if (name.isNotBlank()) onSave(name) }, enabled = name.isNotBlank()) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
