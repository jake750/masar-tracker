package com.fourat.masar.feature.progress

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.fourat.masar.core.data.repo.SettingsRepository
import com.fourat.masar.core.data.repo.UserSettings
import com.fourat.masar.core.data.repo.Weeks
import com.fourat.masar.core.data.repo.WorkoutRepository
import com.fourat.masar.core.designsystem.chart.BarChart
import com.fourat.masar.core.designsystem.component.CircleIconButton
import com.fourat.masar.core.designsystem.component.EmptyState
import com.fourat.masar.core.designsystem.component.GoalRing
import com.fourat.masar.core.designsystem.component.MasarCard
import com.fourat.masar.core.designsystem.component.MasarIndication
import com.fourat.masar.core.designsystem.component.RollingNumber
import com.fourat.masar.core.designsystem.component.SectionHeader
import com.fourat.masar.core.designsystem.component.pressScale
import com.fourat.masar.core.designsystem.component.sportIcon
import com.fourat.masar.core.designsystem.component.staggeredAppear
import com.fourat.masar.core.designsystem.format.Formatters
import com.fourat.masar.core.designsystem.format.distanceUnit
import com.fourat.masar.core.designsystem.format.numerals
import com.fourat.masar.core.designsystem.theme.MasarTheme
import com.fourat.masar.core.model.Sport
import com.fourat.masar.core.model.UnitSystem
import com.fourat.masar.core.model.Workout
import com.fourat.masar.feature.activities.EmptyRouteArt
import com.fourat.masar.feature.activities.WorkoutRow
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HomeState(
    val loading: Boolean = true,
    val settings: UserSettings = UserSettings(),
    val hour: Int = LocalTime.now().hour,
    val weekDistance: Double = 0.0,
    val weekMovingMs: Long = 0,
    val weekCount: Int = 0,
    val perDay: List<Double> = List(7) { 0.0 },
    val todayIndex: Int = 0,
    val latest: Workout? = null,
    val streakWeeks: Int = 0,
    val total: Int = 0,
)

@HiltViewModel
class HomeViewModel @Inject constructor(repo: WorkoutRepository, private val settingsRepo: SettingsRepository) : ViewModel() {
    val state: StateFlow<HomeState> = combine(repo.observeWorkouts(), settingsRepo.settings, Weeks.hours(), ::homeState)
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeState())

    fun setGoal(meters: Double) = viewModelScope.launch { settingsRepo.setWeeklyGoal(meters) }
}

internal fun homeState(all: List<Workout>, settings: UserSettings, now: ZonedDateTime): HomeState {
    val nowMs = now.toInstant().toEpochMilli()
    val week = Weeks.weekRangeMs(nowMs, now.zone)
    val inWeek = all.filter { it.startTimeMs in week }
    val perDay = MutableList(7) { 0.0 }
    inWeek.forEach { perDay[Weeks.dayIndexInWeek(it.startTimeMs, now.zone)] += it.distanceMeters }
    return HomeState(
        loading = false, settings = settings, hour = now.hour,
        weekDistance = inWeek.sumOf { it.distanceMeters }, weekMovingMs = inWeek.sumOf { it.movingTimeMs }, weekCount = inWeek.size,
        perDay = perDay, todayIndex = Weeks.dayIndexInWeek(nowMs, now.zone), latest = all.firstOrNull(),
        streakWeeks = Weeks.streak(all.map { it.startTimeMs }, nowMs, now.zone), total = all.size,
    )
}

@Composable
fun HomeScreen(
    onStart: (Sport) -> Unit,
    onOpenWorkout: (Long) -> Unit,
    onSeeAll: () -> Unit,
    onSettings: () -> Unit,
    contentPadding: PaddingValues,
    vm: HomeViewModel = hiltViewModel(),
) {
    val s by vm.state.collectAsStateWithLifecycle()
    val c = MasarTheme.colors
    val units = MasarTheme.units
    var editGoal by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp)
            .testTag("home"),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                val greeting = stringResource(
                    when (s.hour) { in 5..11 -> R.string.greeting_morning; in 12..17 -> R.string.greeting_afternoon; else -> R.string.greeting_evening },
                )
                Text(
                    if (s.settings.displayName.isBlank()) greeting else stringResource(R.string.greeting_named, greeting, s.settings.displayName),
                    style = MaterialTheme.typography.titleMedium, color = c.onSurfaceMuted,
                )
                Text(stringResource(R.string.this_week), style = MaterialTheme.typography.displaySmall, color = c.onBackground, modifier = Modifier.semantics { heading() })
            }
            CircleIconButton(Icons.Rounded.Settings, stringResource(R.string.settings), onSettings)
        }

        // Nothing until the first read: a week of zeros for an instant looks like lost workouts.
        if (s.loading) return@Column
        GoalCard(s, units, Modifier.staggeredAppear(0)) { editGoal = true }
        StartCard(s.settings.lastSport, Modifier.staggeredAppear(1)) { onStart(s.settings.lastSport) }

        if (s.total == 0) {
            EmptyState(stringResource(R.string.empty_home_title), stringResource(R.string.empty_home_body), Modifier.fillMaxWidth(), art = { EmptyRouteArt() })
        } else {
            MasarCard(Modifier.fillMaxWidth().staggeredAppear(2)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.distance_per_day), style = MaterialTheme.typography.titleSmall, color = c.onBackground, modifier = Modifier.weight(1f))
                    if (s.streakWeeks >= 2) StreakChip(s.streakWeeks)
                }
                Spacer(Modifier.height(12.dp))
                val first = Weeks.firstDay()
                val labels = (0 until 7).map { first.plus(it.toLong()).getDisplayName(TextStyle.NARROW, Locale.getDefault()) }
                val dUnit = distanceUnit()
                val dailyShare = Formatters.distanceValue(s.settings.weeklyGoalMeters / 7, units)
                BarChart(
                    values = s.perDay.map { Formatters.distanceValue(it, units) },
                    labels = labels,
                    color = c.distance,
                    valueText = { String.format(Locale.ROOT, "%.1f %s", it, dUnit) },
                    description = stringResource(R.string.chart_bars_desc, Formatters.distance(s.weekDistance, units), dUnit),
                    highlight = s.todayIndex,
                    reference = dailyShare,
                )
                if (dailyShare > 0) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.chart_goal_line, String.format(Locale.ROOT, "%.1f", dailyShare), dUnit),
                        style = MaterialTheme.typography.bodySmall, color = c.onSurfaceMuted,
                    )
                }
            }
            s.latest?.let { w ->
                Column(Modifier.staggeredAppear(3)) {
                    SectionHeader(stringResource(R.string.last_activity)) {
                        TextButtonLink(stringResource(R.string.see_all), onSeeAll)
                    }
                    WorkoutRow(w) { onOpenWorkout(w.id) }
                }
            }
        }
    }
    if (editGoal) GoalDialog(s.settings.weeklyGoalMeters, units, onDismiss = { editGoal = false }) { vm.setGoal(it); editGoal = false }
}

@Composable
private fun GoalCard(s: HomeState, units: UnitSystem, modifier: Modifier, onEdit: () -> Unit) {
    val c = MasarTheme.colors
    val goal = s.settings.weeklyGoalMeters
    val progress = if (goal > 0) (s.weekDistance / goal).toFloat() else 0f
    val dUnit = distanceUnit()
    MasarCard(modifier.fillMaxWidth(), onClick = onEdit, onClickLabel = stringResource(R.string.goal_edit)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GoalRing(progress, Modifier.size(132.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    RollingNumber(Formatters.distance(s.weekDistance, units), MasarTheme.type.metricL, c.onBackground)
                    Text(dUnit, style = MaterialTheme.typography.labelMedium, color = c.onSurfaceMuted)
                }
            }
            Spacer(Modifier.width(20.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.weekly_goal), style = MasarTheme.type.overline, color = c.onSurfaceMuted)
                Text(
                    stringResource(R.string.goal_of, Formatters.distance(goal, units).removeSuffix(".00"), dUnit),
                    style = MaterialTheme.typography.titleLarge, color = c.onBackground,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    if (progress >= 1f) stringResource(R.string.goal_done)
                    else stringResource(R.string.goal_left, Formatters.distance(goal - s.weekDistance, units), dUnit),
                    style = MaterialTheme.typography.bodyMedium, color = if (progress >= 1f) c.accentInk else c.onSurfaceMuted,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    MiniStat(Formatters.durationShort(s.weekMovingMs, stringResource(com.fourat.masar.core.designsystem.R.string.unit_h), stringResource(com.fourat.masar.core.designsystem.R.string.unit_min)), stringResource(R.string.moving_time))
                    MiniStat(s.weekCount.toString(), stringResource(R.string.activities_label))
                }
            }
        }
    }
}

@Composable
private fun MiniStat(value: String, label: String) {
    Column {
        Text(numerals(value), style = MasarTheme.type.metricS, color = MasarTheme.colors.onBackground)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MasarTheme.colors.onSurfaceMuted)
    }
}

@Composable
private fun StartCard(sport: Sport, modifier: Modifier, onClick: () -> Unit) {
    val c = MasarTheme.colors
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier.pressScale(interaction, 0.97f).fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(c.accent)
            .clickable(interaction, MasarIndication, role = Role.Button, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 20.dp)
            .testTag("home-start"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(c.onAccent), contentAlignment = Alignment.Center) {
            Icon(sportIcon(sport), null, tint = c.accent)
        }
        Spacer(Modifier.width(16.dp))
        val start = when (sport) { Sport.RUN -> R.string.start_run; Sport.RIDE -> R.string.start_ride; Sport.WALK -> R.string.start_walk }
        Text(stringResource(start), style = MaterialTheme.typography.titleLarge, color = c.onAccent, modifier = Modifier.weight(1f))
        Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = c.onAccent)
    }
}

@Composable
private fun StreakChip(weeks: Int) {
    val c = MasarTheme.colors
    Row(Modifier.clip(CircleShape).background(c.surfaceRaised).padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.LocalFireDepartment, null, tint = c.elevation, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text(pluralStringResource(R.plurals.streak_weeks, weeks, weeks), style = MaterialTheme.typography.labelSmall, color = c.onBackground)
    }
}

@Composable
internal fun TextButtonLink(text: String, onClick: () -> Unit) {
    Text(
        text, style = MaterialTheme.typography.labelLarge, color = MasarTheme.colors.accentInk,
        modifier = Modifier.minimumInteractiveComponentSize().clip(CircleShape).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 8.dp, vertical = 6.dp),
    )
}

@Composable
private fun GoalDialog(current: Double, units: UnitSystem, onDismiss: () -> Unit, onSave: (Double) -> Unit) {
    val c = MasarTheme.colors
    val options = remember(current, units) { goalOptions(current, units) }
    var pick by rememberSaveable { mutableDoubleStateOf(current) }
    val dUnit = distanceUnit()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.goal_dialog_title)) },
        text = {
            FlowRow(
                Modifier.verticalScroll(rememberScrollState()).selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                options.forEach { o ->
                    val on = abs(o - pick) < 1
                    Text(
                        "${Formatters.distance(o, units).removeSuffix(".00")} $dUnit",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (on) c.onAccent else c.onBackground,
                        modifier = Modifier.clip(CircleShape).background(if (on) c.accent else c.surfaceRaised)
                            .selectable(on, role = Role.RadioButton) { pick = o }.padding(horizontal = 16.dp, vertical = 14.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton({ onSave(pick) }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Round goals in the chosen unit, plus the current one when it was set in the other unit. */
internal fun goalOptions(current: Double, units: UnitSystem): List<Double> {
    val round = if (units == UnitSystem.METRIC) listOf(5, 10, 15, 20, 30, 40, 50, 75, 100).map { it * 1000.0 }
    else listOf(3, 5, 10, 15, 20, 25, 30, 50, 60).map { it * Formatters.METERS_PER_MILE }
    return if (round.any { abs(it - current) < 1 }) round else (round + current).sorted()
}
