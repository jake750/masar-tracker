package com.fourat.masar.feature.progress

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.fourat.masar.core.data.repo.Weeks
import com.fourat.masar.core.data.repo.WorkoutRepository
import com.fourat.masar.core.designsystem.chart.BarChart
import com.fourat.masar.core.designsystem.component.MasarCard
import com.fourat.masar.core.designsystem.component.MetricBlock
import com.fourat.masar.core.designsystem.component.SectionHeader
import com.fourat.masar.core.designsystem.component.pressScale
import com.fourat.masar.core.designsystem.component.sportIcon
import com.fourat.masar.core.designsystem.component.staggeredAppear
import com.fourat.masar.core.designsystem.format.Formatters
import com.fourat.masar.core.designsystem.format.distanceUnit
import com.fourat.masar.core.designsystem.format.elevationUnit
import com.fourat.masar.core.designsystem.theme.MasarMotion
import com.fourat.masar.core.designsystem.theme.MasarTheme
import com.fourat.masar.core.model.PersonalRecord
import com.fourat.masar.core.model.Workout
import com.fourat.masar.feature.activities.recordName
import com.fourat.masar.feature.activities.recordValue
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject
import com.fourat.masar.core.designsystem.R as DsR

enum class Period { WEEK, MONTH, YEAR }

data class Bucket(val label: String, val meters: Double)

data class ProgressState(
    val period: Period = Period.WEEK,
    val buckets: List<Bucket> = emptyList(),
    val current: List<Workout> = emptyList(),
    val previousDistance: Double = 0.0,
    val records: List<Pair<PersonalRecord, Workout?>> = emptyList(),
    val highlight: Int? = null,
)

@HiltViewModel
class ProgressViewModel @Inject constructor(repo: WorkoutRepository) : ViewModel() {
    private val period = MutableStateFlow(Period.WEEK)
    val state: StateFlow<ProgressState> = combine(repo.observeWorkouts(), repo.observeRecords(), period) { all, recs, p ->
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val locale = Locale.getDefault()
        fun ms(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()
        fun date(w: Workout) = Instant.ofEpochMilli(w.startTimeMs).atZone(zone).toLocalDate()
        val (from, to, prevFrom) = when (p) {
            Period.WEEK -> Weeks.startOfWeek(today).let { Triple(it, it.plusWeeks(1), it.minusWeeks(1)) }
            Period.MONTH -> today.withDayOfMonth(1).let { Triple(it, it.plusMonths(1), it.minusMonths(1)) }
            Period.YEAR -> today.withDayOfYear(1).let { Triple(it, it.plusYears(1), it.minusYears(1)) }
        }
        val current = all.filter { it.startTimeMs in ms(from) until ms(to) }
        val prev = all.filter { it.startTimeMs in ms(prevFrom) until ms(from) }
        val buckets = when (p) {
            Period.WEEK -> (0 until 7).map { i ->
                val d = from.plusDays(i.toLong())
                Bucket(d.dayOfWeek.getDisplayName(TextStyle.NARROW, locale), current.filter { date(it) == d }.sumOf { it.distanceMeters })
            }
            Period.MONTH -> {
                // Weeks touching this month, labelled by their first day.
                var start = Weeks.startOfWeek(from)
                buildList {
                    while (start < to) {
                        val end = start.plusWeeks(1)
                        add(Bucket(start.dayOfMonth.toString(), current.filter { date(it) >= start && date(it) < end }.sumOf { it.distanceMeters }))
                        start = end
                    }
                }
            }
            Period.YEAR -> (1..12).map { m ->
                Bucket(YearMonth.of(from.year, m).month.getDisplayName(TextStyle.NARROW, locale), current.filter { date(it).monthValue == m }.sumOf { it.distanceMeters })
            }
        }
        val highlight = when (p) {
            Period.WEEK -> Weeks.dayIndexInWeek(System.currentTimeMillis())
            Period.MONTH -> buckets.lastIndex.coerceAtMost(((today.dayOfMonth - 1 + (from.dayOfWeek.value - Weeks.firstDay().value + 7) % 7) / 7))
            Period.YEAR -> today.monthValue - 1
        }
        val byId = all.associateBy { it.id }
        ProgressState(p, buckets, current, prev.sumOf { it.distanceMeters }, recs.sortedBy { it.kind.ordinal }.map { it to byId[it.workoutId] }, highlight)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProgressState())

    fun setPeriod(p: Period) { period.value = p }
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
        Text(stringResource(R.string.progress_title), style = MaterialTheme.typography.displaySmall, color = c.onBackground)
        PeriodSelector(s.period, vm::setPeriod)
        AnimatedContent(s.period, label = "period", transitionSpec = { fadeIn(MasarMotion.gentle()) togetherWith fadeOut(MasarMotion.exit()) }) { _ ->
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
    Row(Modifier.fillMaxWidth().clip(CircleShape).background(c.surfaceRaised).padding(4.dp)) {
        Period.entries.forEach { p ->
            val on = p == selected
            val alpha by animateFloatAsState(if (on) 1f else 0f, MasarMotion.soft(), label = "p")
            val interaction = remember { MutableInteractionSource() }
            Box(
                Modifier.weight(1f).pressScale(interaction).clip(CircleShape).background(c.onBackground.copy(alpha = alpha))
                    .clickable(interaction, null, role = Role.Tab) { onSelect(p) }.padding(vertical = 10.dp),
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
        Row(verticalAlignment = Alignment.Bottom) {
            MetricBlock(stringResource(DsR.string.metric_distance), Formatters.distance(distance, units), distanceUnit(), Modifier.weight(1f), valueStyle = MasarTheme.type.metricXL, accent = c.distance, rolling = true)
            if (s.previousDistance > 0) {
                val delta = (distance - s.previousDistance) / s.previousDistance
                val up = delta >= 0
                val periodName = stringResource(when (s.period) { Period.WEEK -> R.string.period_week; Period.MONTH -> R.string.period_month; Period.YEAR -> R.string.period_year }).lowercase()
                Row(
                    Modifier.clip(CircleShape).background(c.surfaceRaised).padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(if (up) Icons.Rounded.NorthEast else Icons.Rounded.SouthEast, null, tint = if (up) c.success else c.onSurfaceMuted, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.vs_last, String.format(Locale.ROOT, "%+d%%", (delta * 100).toInt()), periodName), style = MaterialTheme.typography.labelSmall, color = c.onBackground)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth()) {
            MetricBlock(stringResource(DsR.string.metric_moving_time), Formatters.durationShort(s.current.sumOf { it.movingTimeMs }, stringResource(DsR.string.unit_h), stringResource(DsR.string.unit_min)), null, Modifier.weight(1f), valueStyle = MasarTheme.type.metricM)
            MetricBlock(stringResource(DsR.string.metric_elevation), "+" + Formatters.elevation(s.current.sumOf { it.elevationGain }, units), elevationUnit(), Modifier.weight(1f), valueStyle = MasarTheme.type.metricM, accent = c.elevation)
            MetricBlock(stringResource(R.string.activities_count, s.current.size).substringAfter(' '), s.current.size.toString(), null, Modifier.weight(1f), valueStyle = MasarTheme.type.metricM)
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
            .clickable(interaction, null, enabled = w != null, role = Role.Button, onClick = onClick).padding(12.dp),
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
        Text(recordValue(r.kind, r.value, units, distanceUnit(), elevationUnit()), style = MasarTheme.type.metricS, color = c.onBackground)
    }
}

@Suppress("unused") private val keep = Color.Unspecified
