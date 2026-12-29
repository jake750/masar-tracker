package com.fourat.masar.feature.activities

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.fourat.masar.core.data.repo.WorkoutRepository
import com.fourat.masar.core.designsystem.component.EmptyState
import com.fourat.masar.core.designsystem.component.MasarButton
import com.fourat.masar.core.designsystem.component.MasarCard
import com.fourat.masar.core.designsystem.component.MasarIndication
import com.fourat.masar.core.designsystem.component.pressScale
import com.fourat.masar.core.designsystem.component.sportIcon
import com.fourat.masar.core.designsystem.component.staggeredAppear
import com.fourat.masar.core.designsystem.format.Formatters
import com.fourat.masar.core.designsystem.format.Spoken
import com.fourat.masar.core.designsystem.format.distanceUnit
import com.fourat.masar.core.designsystem.format.speedUnit
import com.fourat.masar.core.designsystem.format.sportName
import com.fourat.masar.core.designsystem.theme.MasarTheme
import com.fourat.masar.core.map.RouteThumbnail
import com.fourat.masar.core.model.Sport
import com.fourat.masar.core.model.Workout
import com.fourat.masar.core.model.WorkoutSource
import com.fourat.masar.core.tracking.Polyline
import com.fourat.masar.core.tracking.RouteSimulator
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

data class MonthGroup(val month: YearMonth, val workouts: List<Workout>) {
    val distance = workouts.sumOf { it.distanceMeters }
}

data class ActivitiesState(val loading: Boolean = true, val filter: Sport? = null, val groups: List<MonthGroup> = emptyList(), val totalCount: Int = 0)

@HiltViewModel
class ActivitiesViewModel @Inject constructor(repo: WorkoutRepository) : ViewModel() {
    private val filter = MutableStateFlow<Sport?>(null)
    val state: StateFlow<ActivitiesState> = combine(repo.observeWorkouts(), filter) { all, f ->
        val zone = ZoneId.systemDefault()
        val shown = all.filter { f == null || it.sport == f }
        ActivitiesState(
            loading = false,
            filter = f,
            totalCount = all.size,
            groups = shown.groupBy { YearMonth.from(Instant.ofEpochMilli(it.startTimeMs).atZone(zone)) }
                .map { (m, list) -> MonthGroup(m, list) }
                .sortedByDescending { it.month },
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ActivitiesState())

    fun setFilter(s: Sport?) { filter.value = s }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ActivitiesScreen(onOpen: (Long) -> Unit, onStart: () -> Unit, contentPadding: PaddingValues, vm: ActivitiesViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val c = MasarTheme.colors
    val units = MasarTheme.units
    // The month headers stick below the status bar, not under it.
    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding().testTag("activities"),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                stringResource(R.string.activities_title), style = MaterialTheme.typography.displaySmall, color = c.onBackground,
                modifier = Modifier.padding(top = 24.dp, bottom = 8.dp).semantics { heading() },
            )
        }
        if (state.totalCount > 0) item { FilterRow(state.filter, vm::setFilter) }
        when {
            state.loading -> Unit
            state.totalCount == 0 -> item {
                EmptyState(
                    stringResource(R.string.empty_title), stringResource(R.string.empty_body),
                    Modifier.fillMaxWidth().padding(top = 48.dp),
                    art = { EmptyRouteArt() },
                    action = { MasarButton(stringResource(R.string.start_activity), onStart, icon = Icons.Rounded.PlayArrow) },
                )
            }
            state.groups.isEmpty() -> item {
                EmptyState(stringResource(R.string.empty_filtered_title), stringResource(R.string.empty_filtered_body), Modifier.fillMaxWidth().padding(top = 32.dp))
            }
        }
        state.groups.forEachIndexed { groupIndex, group ->
            stickyHeader(key = "h-${group.month}", contentType = "month") {
                Row(
                    Modifier.fillMaxWidth().background(c.background).padding(vertical = 10.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Text(
                        group.month.format(DateTimeFormatter.ofPattern("LLLL yyyy", Locale.getDefault())),
                        style = MaterialTheme.typography.titleMedium, color = c.onBackground, modifier = Modifier.weight(1f).semantics { heading() },
                    )
                    Text(
                        pluralStringResource(R.plurals.month_summary, group.workouts.size, group.workouts.size, Formatters.distance(group.distance, units), distanceUnit()),
                        style = MaterialTheme.typography.labelMedium, color = c.onSurfaceMuted,
                    )
                }
            }
            itemsIndexed(group.workouts, key = { _, w -> w.id }, contentType = { _, _ -> "workout" }) { i, w ->
                // Later months start below the first screenful: no entrance there.
                val order = if (groupIndex == 0) i else i + state.groups.take(groupIndex).sumOf { it.workouts.size }
                WorkoutRow(w, Modifier.animateItem().staggeredAppear(order, w.id)) { onOpen(w.id) }
            }
        }
    }
}

@Composable
private fun FilterRow(selected: Sport?, onSelect: (Sport?) -> Unit) {
    val c = MasarTheme.colors
    LazyRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(listOf<Sport?>(null) + Sport.entries) { s ->
            val on = s == selected
            val interaction = remember { MutableInteractionSource() }
            Row(
                Modifier.pressScale(interaction).clip(CircleShape)
                    .background(if (on) c.onBackground else c.surfaceRaised)
                    .selectable(on, interaction, MasarIndication, role = Role.RadioButton) { onSelect(s) }
                    .defaultMinSize(minHeight = 48.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val tint = if (on) c.background else c.onBackground
                if (s != null) {
                    Icon(sportIcon(s), null, tint = tint, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                }
                Text(if (s == null) stringResource(R.string.filter_all) else sportName(s), style = MaterialTheme.typography.labelLarge, color = tint)
            }
        }
    }
}

@Composable
fun WorkoutRow(w: Workout, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = MasarTheme.colors
    val units = MasarTheme.units
    val date = remember(w.startTimeMs) {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(Locale.getDefault())
            .format(Instant.ofEpochMilli(w.startTimeMs).atZone(ZoneId.systemDefault()))
    }
    MasarCard(modifier.fillMaxWidth(), onClick = onClick, contentPadding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(76.dp).clip(RoundedCornerShape(20.dp)).background(c.surfaceSunken), contentAlignment = Alignment.Center) {
                if (w.polyline.isNotEmpty()) RouteThumbnail(w.polyline, c.accentInk, Modifier.fillMaxSize().padding(6.dp))
                else Icon(sportIcon(w.sport), null, tint = c.onSurfaceMuted)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(sportIcon(w.sport), sportName(w.sport), tint = c.onSurfaceMuted, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(date, style = MaterialTheme.typography.labelSmall, color = c.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(w.title, style = MaterialTheme.typography.titleMedium, color = c.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    // Versions up to 1.2 could record a made-up route by mistake: it must not pass for a real one.
                    if (w.source == WorkoutSource.SIMULATED) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(R.string.simulated_badge), style = MaterialTheme.typography.labelSmall, color = c.background, maxLines = 1,
                            modifier = Modifier.clip(CircleShape).background(c.danger).padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                // Wraps instead of cutting the pace off when the phone's text is set large.
                FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    StatInline(Formatters.distance(w.distanceMeters, units), distanceUnit())
                    StatInline(Formatters.duration(w.movingTimeMs), null, spoken = remember(w.movingTimeMs) { Spoken.duration(w.movingTimeMs) })
                    StatInline(Formatters.primarySpeed(w.sport, w.averageSpeed, units), speedUnit(w.sport))
                }
            }
        }
    }
}

@Composable
private fun StatInline(value: String, unit: String?, spoken: String = value) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(value, style = MasarTheme.type.metricS.copy(textDirection = TextDirection.Ltr), color = MasarTheme.colors.onBackground, modifier = Modifier.semantics { contentDescription = spoken })
        if (unit != null) {
            Spacer(Modifier.width(2.dp))
            Text(unit, style = MaterialTheme.typography.labelSmall, color = MasarTheme.colors.onSurfaceMuted, modifier = Modifier.padding(bottom = 2.dp))
        }
    }
}

/** A hand-drawn loop with a start dot: the empty state shows what will be there. */
@Composable
fun EmptyRouteArt() {
    val c = MasarTheme.colors
    val route = remember { Polyline.encode(Polyline.simplify(RouteSimulator.DEMO_ROUTE, 25.0)) }
    Box(Modifier.size(140.dp).clip(CircleShape).background(c.surfaceRaised), contentAlignment = Alignment.Center) {
        RouteThumbnail(
            route, c.accentInk, Modifier.size(96.dp), casing = if (c.isDark) c.routeCasing else c.surfaceRaised,
        )
    }
}
