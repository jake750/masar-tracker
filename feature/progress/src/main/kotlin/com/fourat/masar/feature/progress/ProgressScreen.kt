package com.fourat.masar.feature.progress

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.SouthEast
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.fourat.masar.core.data.repo.Weeks
import com.fourat.masar.core.data.repo.WorkoutRepository
import com.fourat.masar.core.designsystem.R as DsR
import com.fourat.masar.core.designsystem.chart.BarChart
import com.fourat.masar.core.designsystem.component.MasarCard
import com.fourat.masar.core.designsystem.component.MasarIndication
import com.fourat.masar.core.designsystem.component.MetricBlock
import com.fourat.masar.core.designsystem.component.SectionHeader
import com.fourat.masar.core.designsystem.component.pressScale
import com.fourat.masar.core.designsystem.component.sportIcon
import com.fourat.masar.core.designsystem.component.staggeredAppear
import com.fourat.masar.core.designsystem.format.Formatters
import com.fourat.masar.core.designsystem.format.distanceUnit
import com.fourat.masar.core.designsystem.format.elevationUnit
import com.fourat.masar.core.designsystem.format.numerals
import com.fourat.masar.core.designsystem.theme.MasarMotion
import com.fourat.masar.core.designsystem.theme.MasarTheme
import com.fourat.masar.core.model.PersonalRecord
import com.fourat.masar.core.model.Workout
import com.fourat.masar.feature.activities.recordName
import com.fourat.masar.feature.activities.recordValue
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

enum class Period { WEEK, MONTH, YEAR }

data class Bucket(val label: String, val meters: Double)

data class ProgressState(
    val loading: Boolean = true,
    val period: Period = Period.WEEK,
    val buckets: List<Bucket> = emptyList(),
    val current: List<Workout> = emptyList(),
    /** The previous period up to the same day, so a Tuesday is not compared with a whole week. */
    val previousDistance: Double = 0.0,
    val records: List<Pair<PersonalRecord, Workout?>> = emptyList(),
    val highlight: Int? = null,
)

@HiltViewModel
class ProgressViewModel @Inject constructor(repo: WorkoutRepository) : ViewModel() {
    private val period = MutableStateFlow(Period.WEEK)
    val state: StateFlow<ProgressState> = combine(repo.observeWorkouts(), repo.observeRecords(), period, Weeks.hours(), ::progressState)
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProgressState())

    fun setPeriod(p: Period) { period.value = p }
}

internal fun progressState(all: List<Workout>, recs: List<PersonalRecord>, p: Period, now: ZonedDateTime): ProgressState {
    val zone = now.zone
    val today = now.toLocalDate()
    val locale = Locale.getDefault()
    fun ms(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()
    fun date(w: Workout) = Instant.ofEpochMilli(w.startTimeMs).atZone(zone).toLocalDate()
    val (from, to, prevFrom) = when (p) {
        Period.WEEK -> Weeks.startOfWeek(today).let { Triple(it, it.plusWeeks(1), it.minusWeeks(1)) }
        Period.MONTH -> today.withDayOfMonth(1).let { Triple(it, it.plusMonths(1), it.minusMonths(1)) }
        Period.YEAR -> today.withDayOfYear(1).let { Triple(it, it.plusYears(1), it.minusYears(1)) }
    }
    val current = all.filter { it.startTimeMs in ms(from) until ms(to) }
    val prevTo = minOf(from, prevFrom.plusDays(ChronoUnit.DAYS.between(from, today) + 1))
    val prev = all.filter { it.startTimeMs in ms(prevFrom) until ms(prevTo) }
    val perDay = current.groupBy(::date).mapValues { (_, day) -> day.sumOf { it.distanceMeters } }
    fun total(keep: (LocalDate) -> Boolean) = perDay.entries.sumOf { (day, meters) -> if (keep(day)) meters else 0.0 }
    val buckets = when (p) {
        Period.WEEK -> (0L until 7).map { i ->
            val d = from.plusDays(i)
            Bucket(d.dayOfWeek.getDisplayName(TextStyle.NARROW, locale), perDay[d] ?: 0.0)
        }
        // Weeks touching this month, labelled by their first day.
        Period.MONTH -> generateSequence(Weeks.startOfWeek(from)) { it.plusWeeks(1) }.takeWhile { it < to }.map { start ->
            Bucket(start.dayOfMonth.toString(), total { it >= start && it < start.plusWeeks(1) })
        }.toList()
        Period.YEAR -> (1..12).map { m ->
            Bucket(YearMonth.of(from.year, m).month.getDisplayName(TextStyle.NARROW, locale), total { it.monthValue == m })
        }
    }
    val highlight = when (p) {
        Period.WEEK -> ChronoUnit.DAYS.between(from, today).toInt()
        Period.MONTH -> ChronoUnit.WEEKS.between(Weeks.startOfWeek(from), today).toInt()
        Period.YEAR -> today.monthValue - 1
    }
    val byId = all.associateBy { it.id }
    return ProgressState(false, p, buckets, current, prev.sumOf { it.distanceMeters }, recs.sortedBy { it.kind.ordinal }.map { it to byId[it.workoutId] }, highlight)
}

@Composable
fun ProgressScreen(onOpenWorkout: (Long) -> Unit, contentPadding: PaddingValues, vm: ProgressViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val c = MasarTheme.colors
    val units = MasarTheme.units
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp)
            .testTag("progress"),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(R.string.progress_title), style = MaterialTheme.typography.displaySmall, color = c.onBackground, modifier = Modifier.semantics { heading() })
        PeriodSelector(s.period, vm::setPeriod)
        if (s.loading) return@Column
        // A new period is new content: its cards make their entrance instead of a cross-fade.
        key(s.period) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                TotalsCard(s)
                MasarCard(Modifier.fillMaxWidth().staggeredAppear(1, s.period)) {
                    Text(
                        stringResource(when (s.period) { Period.WEEK -> R.string.distance_per_day; Period.MONTH -> R.string.distance_per_week; Period.YEAR -> R.string.distance_per_month }),
                        style = MaterialTheme.typography.titleSmall, color = c.onBackground,
                    )
                    Spacer(Modifier.height(12.dp))
                    val dUnit = distanceUnit()
                    BarChart(
                        values = s.buckets.map { Formatters.distanceValue(it.meters, units) },
                        labels = s.buckets.map { it.label },
                        color = c.distance,
                        valueText = { String.format(Locale.ROOT, "%.1f %s", it, dUnit) },
                        description = stringResource(R.string.chart_bars_desc, Formatters.distance(s.current.sumOf { it.distanceMeters }, units), dUnit),
                        highlight = s.highlight,
                        height = 180.dp,
                    )
                }
            }
        }
        SectionHeader(stringResource(R.string.records))
        if (s.records.isEmpty()) {
            MasarCard(Modifier.fillMaxWidth()) { Text(stringResource(R.string.no_records), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceMuted) }
        } else {
            MasarCard(Modifier.fillMaxWidth(), contentPadding = 8.dp) {
                s.records.forEachIndexed { i, (r, w) -> RecordRow(r, w, i) { w?.let { onOpenWorkout(it.id) } } }
            }
        }
    }
}

@Composable
private fun PeriodSelector(selected: Period, onSelect: (Period) -> Unit) {
    val c = MasarTheme.colors
    Row(Modifier.fillMaxWidth().selectableGroup().clip(CircleShape).background(c.surfaceRaised).padding(4.dp)) {
        Period.entries.forEach { p ->
            val on = p == selected
            val alpha by animateFloatAsState(if (on) 1f else 0f, MasarMotion.soft(), label = "p")
            val interaction = remember { MutableInteractionSource() }
            Box(
                Modifier.weight(1f).pressScale(interaction).clip(CircleShape).background(c.onBackground.copy(alpha = alpha))
                    .selectable(on, interaction, MasarIndication, role = Role.RadioButton) { onSelect(p) }.defaultMinSize(minHeight = 48.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(when (p) { Period.WEEK -> R.string.period_week; Period.MONTH -> R.string.period_month; Period.YEAR -> R.string.period_year }),
                    style = MaterialTheme.typography.labelLarge, color = if (on) c.background else c.onSurfaceMuted,
                )
            }
        }
    }
}

@Composable
private fun TotalsCard(s: ProgressState) {
    val c = MasarTheme.colors
    val units = MasarTheme.units
    val distance = s.current.sumOf { it.distanceMeters }
    MasarCard(Modifier.fillMaxWidth().staggeredAppear(0, s.period)) {
        MetricBlock(stringResource(DsR.string.metric_distance), Formatters.distance(distance, units), distanceUnit(), valueStyle = MasarTheme.type.metricXL, accent = c.distance, rolling = true)
        if (s.previousDistance > 0) {
            val delta = (distance - s.previousDistance) / s.previousDistance
            val up = delta >= 0
            val text = when (s.period) { Period.WEEK -> R.string.vs_last_week; Period.MONTH -> R.string.vs_last_month; Period.YEAR -> R.string.vs_last_year }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.clip(CircleShape).background(c.surfaceRaised).padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (up) Icons.Rounded.NorthEast else Icons.Rounded.SouthEast, null, tint = if (up) c.success else c.onSurfaceMuted, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(text, Formatters.change(delta)), style = MaterialTheme.typography.labelSmall, color = c.onBackground)
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth()) {
            MetricBlock(stringResource(DsR.string.metric_moving_time), Formatters.durationShort(s.current.sumOf { it.movingTimeMs }, stringResource(DsR.string.unit_h), stringResource(DsR.string.unit_min)), null, Modifier.weight(1f), valueStyle = MasarTheme.type.metricM)
            MetricBlock(stringResource(DsR.string.metric_elevation), Formatters.signed(Formatters.elevation(s.current.sumOf { it.elevationGain }, units)), elevationUnit(), Modifier.weight(1f), valueStyle = MasarTheme.type.metricM, accent = c.elevation)
            MetricBlock(stringResource(R.string.activities_label), s.current.size.toString(), null, Modifier.weight(1f), valueStyle = MasarTheme.type.metricM)
        }
    }
}

@Composable
private fun RecordRow(r: PersonalRecord, w: Workout?, index: Int, onClick: () -> Unit) {
    val c = MasarTheme.colors
    val units = MasarTheme.units
    val date = remember(r.achievedAtMs) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.getDefault()).format(Instant.ofEpochMilli(r.achievedAtMs).atZone(ZoneId.systemDefault()))
    }
    val interaction = remember { MutableInteractionSource() }
    Row(
        Modifier.fillMaxWidth().staggeredAppear(index + 2).pressScale(interaction, 0.98f).clip(MaterialTheme.shapes.medium)
            .clickable(interaction, MasarIndication, enabled = w != null, role = Role.Button, onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(if (index == 0) c.accent else c.surfaceRaised), contentAlignment = Alignment.Center) {
            Icon(if (r.kind.isBestEffort) Icons.Rounded.EmojiEvents else sportIcon(r.kind.sport), null, tint = if (index == 0) c.onAccent else c.onBackground, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(recordName(r.kind), style = MaterialTheme.typography.titleSmall, color = c.onBackground)
            Text(date, style = MaterialTheme.typography.labelSmall, color = c.onSurfaceMuted)
        }
        Text(numerals(recordValue(r.kind, r.value, units, distanceUnit(), elevationUnit())), style = MasarTheme.type.metricS, color = c.onBackground)
    }
}
