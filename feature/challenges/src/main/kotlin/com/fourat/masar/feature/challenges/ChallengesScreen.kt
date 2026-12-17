package com.fourat.masar.feature.challenges

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Send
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.fourat.masar.core.data.challenge.ChallengeRepository
import com.fourat.masar.core.data.repo.SettingsRepository
import com.fourat.masar.core.data.repo.WorkoutRepository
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
import com.fourat.masar.core.designsystem.format.sportName
import com.fourat.masar.core.designsystem.theme.MasarTheme
import com.fourat.masar.core.model.Challenge
import com.fourat.masar.core.model.ChallengeMember
import com.fourat.masar.core.model.ChallengeMetric
import com.fourat.masar.core.model.Sport
import com.fourat.masar.core.model.UnitSystem
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ChallengesState(val challenges: List<Challenge> = emptyList(), val me: String = "", val loaded: Boolean = false)

sealed interface ChallengeEvent {
    data class Joined(val title: String) : ChallengeEvent
    data class Progress(val from: String) : ChallengeEvent
    data object Unknown : ChallengeEvent
    data object Invalid : ChallengeEvent
    data class Share(val text: String) : ChallengeEvent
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
    val state: StateFlow<ChallengesState> = combine(repo.observe(), workouts.observeWorkouts(), settings.settings) { list, ws, s ->
        val me = s.displayName
        ChallengesState(
            list.map { c ->
                val mine = ChallengeMember(me.ifBlank { "You" }, repo.myValue(c, ws), System.currentTimeMillis(), isMe = true)
                c.copy(members = (c.members.filterNot { it.isMe } + mine).sortedByDescending { it.value })
            },
            me, true,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChallengesState())

    fun setName(name: String) = viewModelScope.launch { settings.setDisplayName(name) }

    fun create(title: String, metric: ChallengeMetric, target: Double, sport: Sport?) = viewModelScope.launch {
        repo.create(title, metric, target, sport, state.value.me, System.currentTimeMillis())
    }

    fun delete(id: String) = viewModelScope.launch { repo.delete(id) }

    fun import(link: String) = viewModelScope.launch {
        val ev = when (val r = repo.import(link.trim(), state.value.me, System.currentTimeMillis())) {
            is ChallengeRepository.Imported.Joined -> ChallengeEvent.Joined(r.challenge.title)
            is ChallengeRepository.Imported.Progress -> ChallengeEvent.Progress(r.from)
            ChallengeRepository.Imported.UnknownChallenge -> ChallengeEvent.Unknown
            ChallengeRepository.Imported.Invalid -> ChallengeEvent.Invalid
        }
        _events.send(ev)
    }

    fun invite(c: Challenge, message: (String) -> String) = viewModelScope.launch {
        val saved = repo.updateMine(repo.get(c.id) ?: c, c.members.first { it.isMe }.value, state.value.me, System.currentTimeMillis())
        _events.send(ChallengeEvent.Share(message(repo.inviteLink(saved))))
    }

    fun sendProgress(c: Challenge, message: (String) -> String) = viewModelScope.launch {
        val mine = c.members.first { it.isMe }
        repo.updateMine(repo.get(c.id) ?: c, mine.value, state.value.me, System.currentTimeMillis())
        _events.send(ChallengeEvent.Share(message(repo.progressLink(c, mine))))
    }
}

@Composable
fun ChallengesScreen(contentPadding: PaddingValues, pendingLink: String? = null, onLinkConsumed: () -> Unit = {}, vm: ChallengesViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val c = MasarTheme.colors
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    var creating by remember { mutableStateOf(false) }
    var askName by remember { mutableStateOf<(() -> Unit)?>(null) }
    LaunchedEffect(pendingLink, s.loaded) {
        if (pendingLink != null && s.loaded) {
            if (s.me.isBlank()) askName = { vm.import(pendingLink) } else vm.import(pendingLink)
            onLinkConsumed()
        }
    }
    val joined = stringResource(R.string.joined, "%s")
    val progressFrom = stringResource(R.string.progress_from, "%s")
    val unknown = stringResource(R.string.unknown_challenge)
    val invalid = stringResource(R.string.invalid_link)
    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            when (e) {
                is ChallengeEvent.Joined -> snackbar.showSnackbar(joined.format(e.title))
                is ChallengeEvent.Progress -> snackbar.showSnackbar(progressFrom.format(e.from))
                ChallengeEvent.Unknown -> snackbar.showSnackbar(unknown)
                ChallengeEvent.Invalid -> snackbar.showSnackbar(invalid)
                is ChallengeEvent.Share -> context.startActivity(
                    Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, e.text), null),
                )
            }
        }
    }
    fun withName(action: () -> Unit) { if (s.me.isBlank()) askName = action else action() }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize().testTag("challenges"),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Column(Modifier.statusBarsPadding().padding(top = 24.dp)) {
                    Text(stringResource(R.string.challenges_title), style = MaterialTheme.typography.displaySmall, color = c.onBackground)
                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(R.string.challenges_subtitle), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceMuted)
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MasarButton(stringResource(R.string.new_challenge), { withName { creating = true } }, icon = Icons.Rounded.Add, modifier = Modifier.weight(1f))
                        MasarButton(stringResource(R.string.paste_link), {
                            val text = context.getSystemService<ClipboardManager>()?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                            val link = Regex("masar://\\S+").find(text)?.value ?: text
                            withName { vm.import(link) }
                        }, tone = ButtonTone.Tonal, icon = Icons.Rounded.ContentPaste, modifier = Modifier.weight(1f))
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
                val inviteMsg = stringResource(R.string.invite_message, ch.title, "%s")
                val progressMsg = stringResource(R.string.progress_message, ch.title, "%s")
                ChallengeCard(
                    ch, Modifier.animateItem().staggeredAppear(i, ch.id),
                    onInvite = { vm.invite(ch) { inviteMsg.format(it) } },
                    onProgress = { vm.sendProgress(ch) { progressMsg.format(it) } },
                    onDelete = { vm.delete(ch.id) },
                )
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = contentPadding.calculateBottomPadding() + 8.dp))
    }
    if (creating) CreateDialog(onDismiss = { creating = false }) { t, m, target, sp -> vm.create(t, m, target, sp); creating = false }
    askName?.let { pending ->
        NameDialog(onDismiss = { askName = null }) { name -> vm.setName(name); askName = null; pending() }
    }
}

@Composable
private fun ChallengeCard(ch: Challenge, modifier: Modifier, onInvite: () -> Unit, onProgress: () -> Unit, onDelete: () -> Unit) {
    val c = MasarTheme.colors
    val units = MasarTheme.units
    val now = System.currentTimeMillis()
    val daysLeft = ((ch.weekEndMs - now) / 86_400_000L).toInt()
    MasarCard(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(ch.title, style = MaterialTheme.typography.titleLarge, color = c.onBackground)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ch.sport?.let {
                        Icon(sportIcon(it), null, tint = c.onSurfaceMuted, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(
                        stringResource(R.string.target, metricValue(ch.metric, ch.target, units, round = true)) + " · " + when {
                            now >= ch.weekEndMs -> stringResource(R.string.ended)
                            daysLeft <= 0 -> stringResource(R.string.last_day)
                            else -> stringResource(R.string.days_left, daysLeft)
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
            Row(verticalAlignment = Alignment.CenterVertically) {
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
                        Text(metricValue(ch.metric, m.value, units), style = MasarTheme.type.metricS, color = c.onBackground)
                    }
                    Spacer(Modifier.height(4.dp))
                    Meter((m.value / ch.target).toFloat(), if (m.isMe) c.accentInk else c.pace, thickness = 8.dp)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MasarButton(stringResource(R.string.invite), onInvite, tone = ButtonTone.Tonal, icon = Icons.Rounded.PersonAdd, modifier = Modifier.weight(1f))
            MasarButton(stringResource(R.string.send_progress), onProgress, tone = ButtonTone.Ink, icon = Icons.Rounded.Send, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun metricValue(metric: ChallengeMetric, value: Double, units: UnitSystem, round: Boolean = false): String = when (metric) {
    // Targets are round numbers ("20 km"); progress keeps two decimals ("5.61 km").
    ChallengeMetric.DISTANCE -> (if (round) Math.round(Formatters.distanceValue(value, units)).toString() else Formatters.distance(value, units)) +
        " " + distanceUnit(units)
    ChallengeMetric.MOVING_TIME -> Formatters.duration(value.toLong())
    ChallengeMetric.ELEVATION -> Formatters.elevation(value, units) + " " + elevationUnit(units)
    ChallengeMetric.ACTIVITIES -> value.toInt().toString() + " " + stringResource(R.string.count_unit)
}

@Composable
private fun Chip(text: String, on: Boolean, onClick: () -> Unit) {
    val c = MasarTheme.colors
    Text(
        text, style = MaterialTheme.typography.labelLarge, color = if (on) c.onAccent else c.onBackground,
        modifier = Modifier.clip(CircleShape).background(if (on) c.accent else c.surfaceRaised)
            .clickable(role = Role.RadioButton, onClick = onClick).padding(horizontal = 14.dp, vertical = 9.dp),
    )
}

@Composable
private fun CreateDialog(onDismiss: () -> Unit, onCreate: (String, ChallengeMetric, Double, Sport?) -> Unit) {
    val units = MasarTheme.units
    val defaultTitle = stringResource(R.string.default_title)
    var title by remember { mutableStateOf("") }
    var metric by remember { mutableStateOf(ChallengeMetric.DISTANCE) }
    var sport by remember { mutableStateOf<Sport?>(null) }
    val targets = when (metric) {
        ChallengeMetric.DISTANCE -> (if (units == UnitSystem.METRIC) listOf(10, 20, 30, 50, 100).map { it * 1000.0 } else listOf(5, 10, 20, 30, 60).map { it * Formatters.METERS_PER_MILE })
        ChallengeMetric.MOVING_TIME -> listOf(1, 2, 3, 5, 8).map { it * 3_600_000.0 }
        ChallengeMetric.ELEVATION -> listOf(200, 500, 1000, 2000).map { it.toDouble() }
        ChallengeMetric.ACTIVITIES -> listOf(2, 3, 4, 5, 7).map { it.toDouble() }
    }
    var target by remember(metric) { mutableDoubleStateOf(targets[1]) }
    val c = MasarTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.new_challenge)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(title, { title = it.take(40) }, placeholder = { Text(defaultTitle) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text(stringResource(R.string.ch_measure), style = MasarTheme.type.overline, color = c.onSurfaceMuted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        ChallengeMetric.DISTANCE to R.string.ch_metric_distance, ChallengeMetric.MOVING_TIME to R.string.ch_metric_time,
                        ChallengeMetric.ELEVATION to R.string.ch_metric_climb, ChallengeMetric.ACTIVITIES to R.string.metric_count,
                    ).forEach { (m, label) -> Chip(stringResource(label), metric == m) { metric = m } }
                }
                Text(stringResource(R.string.goal), style = MasarTheme.type.overline, color = c.onSurfaceMuted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    targets.forEach { t -> Chip(metricValue(metric, t, units, round = true), kotlin.math.abs(t - target) < 1) { target = t } }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.your_name)) },
        text = {
            Column {
                Text(stringResource(R.string.your_name_body), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(name, { name = it.take(24) }, singleLine = true)
            }
        },
        confirmButton = { TextButton({ if (name.isNotBlank()) onSave(name) }, enabled = name.isNotBlank()) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Suppress("unused") private fun Context.unused() = Unit
