package com.fourat.masar.feature.activities

import android.content.Intent
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.fourat.masar.core.data.export.GpxExporter
import com.fourat.masar.core.data.health.HealthConnectManager
import com.fourat.masar.core.data.repo.WorkoutRepository
import com.fourat.masar.core.designsystem.R as DsR
import com.fourat.masar.core.designsystem.chart.AreaChart
import com.fourat.masar.core.designsystem.chart.Meter
import com.fourat.masar.core.designsystem.chart.thin
import com.fourat.masar.core.designsystem.component.CircleIconButton
import com.fourat.masar.core.designsystem.component.MasarCard
import com.fourat.masar.core.designsystem.component.MetricBlock
import com.fourat.masar.core.designsystem.component.SectionHeader
import com.fourat.masar.core.designsystem.component.sportIcon
import com.fourat.masar.core.designsystem.component.staggeredAppear
import com.fourat.masar.core.designsystem.format.Formatters
import com.fourat.masar.core.designsystem.format.distanceUnit
import com.fourat.masar.core.designsystem.format.elevationUnit
import com.fourat.masar.core.designsystem.format.speedLabel
import com.fourat.masar.core.designsystem.format.speedUnit
import com.fourat.masar.core.designsystem.format.sportName
import com.fourat.masar.core.designsystem.theme.LocalReducedMotion
import com.fourat.masar.core.designsystem.theme.MasarMotion
import com.fourat.masar.core.designsystem.theme.MasarTheme
import com.fourat.masar.core.map.RouteMap
import com.fourat.masar.core.model.LatLng
import com.fourat.masar.core.model.PersonalRecord
import com.fourat.masar.core.model.RecordKind
import com.fourat.masar.core.model.TrackPoint
import com.fourat.masar.core.model.UnitSystem
import com.fourat.masar.core.model.Workout
import com.fourat.masar.core.model.WorkoutSource
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import javax.inject.Inject
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DetailState(
    val workout: Workout? = null,
    val points: List<TrackPoint> = emptyList(),
    val records: List<PersonalRecord> = emptyList(),
    val borrowedHr: Boolean = false,
    val deleted: Boolean = false,
)

@HiltViewModel
class DetailViewModel @Inject constructor(
    handle: SavedStateHandle,
    private val repo: WorkoutRepository,
    private val gpx: GpxExporter,
    private val health: HealthConnectManager,
) : ViewModel() {
    val id: Long = checkNotNull(handle.get<Long>("id"))
    private val points = MutableStateFlow<List<TrackPoint>>(emptyList())
    private val borrowed = MutableStateFlow(false)
    private val deleted = MutableStateFlow(false)

    val state: StateFlow<DetailState> = combine(repo.observeWorkout(id), points, repo.observeRecords(), borrowed, deleted) { w, p, r, b, d ->
        DetailState(w, p, r.filter { it.workoutId == id }, b, d)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DetailState())

    init {
        viewModelScope.launch {
            var track = repo.points(id)
            val w = repo.get(id)
            // No heart rate recorded? Borrow what Health Connect has for the same time window.
            if (w != null && track.isNotEmpty() && track.none { it.heartRate != null }) {
                val hr = runCatching { health.readHeartRate(w.startTimeMs, w.endTimeMs) }.getOrDefault(emptyList())
                if (hr.isNotEmpty()) {
                    var j = 0
                    track = track.map { p ->
                        while (j + 1 < hr.size && hr[j + 1].timeMs <= p.timeMs) j++
                        if (kotlin.math.abs(hr[j].timeMs - p.timeMs) < 30_000) p.copy(heartRate = hr[j].bpm) else p
                    }
                    borrowed.value = true
                }
            }
            points.value = track
        }
    }

    fun rename(title: String) = viewModelScope.launch { repo.rename(id, title) }
    fun delete() = viewModelScope.launch { repo.delete(id); deleted.value = true }
    suspend fun exportGpx(): Intent? {
        val w = state.value.workout ?: return null
        val uri = gpx.export(id) ?: return null
        return gpx.shareIntent(uri, w.title)
    }
}

@Composable
fun DetailScreen(onBack: () -> Unit, celebrate: Boolean = false, vm: DetailViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val c = MasarTheme.colors
    val units = MasarTheme.units
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    LaunchedEffect(state.deleted) { if (state.deleted) onBack() }
    val w = state.workout ?: run {
        Box(Modifier.fillMaxSize().background(c.background))
        return
    }
    val latLngs = remember(state.points) { state.points.map { LatLng(it.latitude, it.longitude) } }
    val speeds = remember(state.points) { state.points.map { it.speed } }
    val segments = remember(state.points) { state.points.map { it.segment } }
    val shareLabel = stringResource(R.string.export_gpx)

    val scroll = rememberScrollState()
    val density = androidx.compose.ui.platform.LocalDensity.current
    // Once the map has scrolled away, the floating buttons get a solid bar behind them so
    // text never runs underneath the status bar or the icons.
    val barAlpha by androidx.compose.animation.core.animateFloatAsState(
        if (scroll.value > with(density) { 280.dp.toPx() }) 1f else 0f, label = "bar",
    )
    Box(Modifier.fillMaxSize().background(c.background)) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll).navigationBarsPadding().testTag("detail")) {
            Box(Modifier.fillMaxWidth().height(360.dp)) {
                if (latLngs.size >= 2) {
                    RouteMap(latLngs, Modifier.fillMaxSize(), speeds = speeds, segments = segments, interactive = false, edgePadding = 72.dp)
                } else {
                    Box(Modifier.fillMaxSize().background(c.surfaceSunken), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.no_route), color = c.onSurfaceMuted, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(28.dp).clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(c.background))
            }
            Column(Modifier.padding(horizontal = 20.dp)) {
                Header(w)
                if (celebrate || state.records.isNotEmpty()) {
                    if (state.records.isNotEmpty()) {
                        Spacer(Modifier.height(16.dp))
                        RecordsBanner(state.records, units, celebrate)
                    }
                }
                Spacer(Modifier.height(16.dp))
                StatsGrid(w, units)
                if (w.splits.isNotEmpty()) {
                    Spacer(Modifier.height(24.dp))
                    SectionHeader(stringResource(R.string.splits))
                    SplitsCard(w, units)
                }
                val chartPts = remember(state.points) { state.points.thin(220) }
                if (chartPts.size >= 2) {
                    if (chartPts.any { it.altitude != null }) {
                        Spacer(Modifier.height(24.dp))
                        SectionHeader(stringResource(R.string.elevation_profile))
                        ElevationChart(chartPts, units)
                    }
                    Spacer(Modifier.height(24.dp))
                    SectionHeader(stringResource(if (w.sport.showsPace) R.string.pace_chart else R.string.speed_chart))
                    PaceChart(chartPts, w, units)
                    if (chartPts.any { it.heartRate != null }) {
                        Spacer(Modifier.height(24.dp))
                        SectionHeader(
                            stringResource(R.string.heart_chart),
                            trailing = if (state.borrowedHr) {
                                { Text(stringResource(R.string.hc_hr_borrowed), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceMuted) }
                            } else null,
                        )
                        HeartChart(chartPts, units)
                    }
                }
                Spacer(Modifier.height(40.dp))
            }
        }
        Row(
            Modifier.fillMaxWidth().background(c.background.copy(alpha = barAlpha))
                .statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            CircleIconButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back), onBack, container = c.background.copy(alpha = 0.9f))
            Spacer(Modifier.weight(1f))
            CircleIconButton(
                Icons.Rounded.IosShare, shareLabel,
                { scope.launch { vm.exportGpx()?.let { context.startActivity(it) } } },
                container = c.background.copy(alpha = 0.9f), modifier = Modifier.testTag("export-gpx"),
            )
            Spacer(Modifier.width(8.dp))
            Box {
                CircleIconButton(Icons.Rounded.MoreVert, stringResource(R.string.more), { menu = true }, container = c.background.copy(alpha = 0.9f))
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.rename)) }, leadingIcon = { Icon(Icons.Rounded.Edit, null) }, onClick = { menu = false; renaming = true })
                    DropdownMenuItem(text = { Text(stringResource(R.string.delete), color = c.danger) }, leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = c.danger) }, onClick = { menu = false; deleting = true })
                }
            }
        }
    }
    if (renaming) {
        var text by remember { mutableStateOf(w.title) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text(stringResource(R.string.rename_title)) },
            text = { OutlinedTextField(text, { text = it.take(60) }, singleLine = true) },
            confirmButton = { TextButton({ vm.rename(text); renaming = false }) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextButton({ renaming = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text(stringResource(R.string.delete_title)) },
            text = { Text(stringResource(R.string.delete_body)) },
            confirmButton = { TextButton({ deleting = false; vm.delete() }) { Text(stringResource(R.string.delete), color = c.danger) } },
            dismissButton = { TextButton({ deleting = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun Header(w: Workout) {
    val c = MasarTheme.colors
    val date = remember(w.startTimeMs) {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.FULL, FormatStyle.SHORT).withLocale(Locale.getDefault())
            .format(Instant.ofEpochMilli(w.startTimeMs).atZone(ZoneId.systemDefault()))
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.staggeredAppear(0)) {
        Icon(sportIcon(w.sport), null, tint = c.onSurfaceMuted, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text("${sportName(w.sport)} · $date", style = MaterialTheme.typography.labelMedium, color = c.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
    }
    Text(w.title, style = MaterialTheme.typography.headlineMedium, color = c.onBackground, modifier = Modifier.staggeredAppear(1))
    val badges = buildList {
        if (w.source == WorkoutSource.SIMULATED) add(Icons.Rounded.Route to stringResource(R.string.simulated_badge))
        if (w.source == WorkoutSource.WATCH) add(Icons.Rounded.Watch to stringResource(R.string.watch_badge))
        if (w.healthConnectId != null) add(Icons.Rounded.Favorite to stringResource(R.string.hc_synced))
    }
    if (badges.isNotEmpty()) {
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.staggeredAppear(2)) {
            badges.forEach { (icon, label) ->
                Row(Modifier.clip(CircleShape).background(c.surfaceRaised).padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, null, tint = c.onSurfaceMuted, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(label, style = MaterialTheme.typography.labelSmall, color = c.onBackground)
                }
            }
        }
    }
}

/** New bests get a trophy and a small burst of Volt confetti the first time the summary opens. */
@Composable
private fun RecordsBanner(records: List<PersonalRecord>, units: UnitSystem, celebrate: Boolean) {
    val c = MasarTheme.colors
    val reduced = LocalReducedMotion.current
    val burst = remember { Animatable(if (celebrate && !reduced) 0f else 1f) }
    LaunchedEffect(Unit) { burst.animateTo(1f, MasarMotion.gentle()) }
    val dUnit = distanceUnit()
    val eUnit = elevationUnit()
    Box(Modifier.staggeredAppear(3)) {
        MasarCard(Modifier.fillMaxWidth(), color = c.accent) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.EmojiEvents, null, tint = c.onAccent, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        if (records.size == 1) stringResource(R.string.new_record) else stringResource(R.string.records_count, records.size),
                        style = MaterialTheme.typography.labelMedium, color = c.onAccent.copy(alpha = 0.75f),
                    )
                    records.sortedBy { it.kind.ordinal }.forEach { r ->
                        Text(
                            recordName(r.kind) + "  " + recordValue(r.kind, r.value, units, dUnit, eUnit),
                            style = MaterialTheme.typography.titleMedium, color = c.onAccent,
                        )
                    }
                }
            }
        }
        if (burst.value < 1f) {
            val colors = listOf(c.onAccent, c.pace, c.heart, c.accent, c.elevation)
            Canvas(Modifier.matchParentSize()) {
                val t = burst.value
                repeat(28) { i ->
                    val angle = i * (360f / 28) * (Math.PI / 180)
                    val dist = size.minDimension * (0.2f + 0.9f * t) * (0.6f + (i % 5) * 0.12f)
                    val center = Offset(size.width * 0.15f, size.height / 2)
                    drawCircle(
                        colors[i % colors.size].copy(alpha = 1f - t),
                        radius = (3 + i % 3).dp.toPx(),
                        center = center + Offset((cos(angle) * dist).toFloat(), (sin(angle) * dist).toFloat()),
                    )
                }
            }
        }
    }
}

@Composable
private fun StatsGrid(w: Workout, units: UnitSystem) {
    val c = MasarTheme.colors
    val items = buildList {
        add(Triple(stringResource(DsR.string.metric_distance), Formatters.distance(w.distanceMeters, units), distanceUnit()) to c.distance)
        add(Triple(stringResource(DsR.string.metric_moving_time), Formatters.duration(w.movingTimeMs), null as String?) to null as Color?)
        add(Triple(speedLabel(w.sport, true), Formatters.primarySpeed(w.sport, w.averageSpeed, units), speedUnit(w.sport)) to c.pace)
        add(Triple(stringResource(DsR.string.metric_elevation), "+" + Formatters.elevation(w.elevationGain, units), elevationUnit()) to c.elevation)
        w.averageHeartRate?.let { add(Triple(stringResource(R.string.avg_hr), it.toString(), stringResource(DsR.string.unit_bpm)) to c.heart) }
        add(Triple(stringResource(DsR.string.metric_calories), w.calories.toString(), stringResource(DsR.string.unit_kcal)) to null)
        w.averageCadence?.let { add(Triple(stringResource(R.string.cadence), it.toString(), stringResource(R.string.spm)) to null) }
        add(Triple(stringResource(R.string.max_speed), Formatters.speed(w.maxSpeed, units), stringResource(if (units == UnitSystem.METRIC) DsR.string.unit_kmh else DsR.string.unit_mph)) to null)
    }
    MasarCard(Modifier.fillMaxWidth().staggeredAppear(4)) {
        items.chunked(2).forEachIndexed { i, row ->
            if (i > 0) Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth()) {
                row.forEach { (m, accent) -> MetricBlock(m.first, m.second, m.third, Modifier.weight(1f), accent = accent) }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SplitsCard(w: Workout, units: UnitSystem) {
    val c = MasarTheme.colors
    val full = w.splits.filter { it.distance >= Formatters.splitLength(units) * 0.98 }
    val fastest = full.maxByOrNull { it.speed }
    val maxSpeed = w.splits.maxOf { it.speed }.coerceAtLeast(0.1)
    val minSpeed = w.splits.minOf { it.speed }
    MasarCard(Modifier.fillMaxWidth().staggeredAppear(5)) {
        w.splits.forEachIndexed { i, s ->
            if (i > 0) Spacer(Modifier.height(12.dp))
            val isFastest = s == fastest && full.size > 1
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (s.distance < Formatters.splitLength(units) * 0.98) Formatters.distance(s.distance, units) else s.index.toString(),
                    style = MasarTheme.type.metricS, color = c.onSurfaceMuted, modifier = Modifier.width(44.dp),
                )
                // Longer bar = faster. Scale from a floor so slow splits remain visible.
                val f = (0.25 + 0.75 * ((s.speed - minSpeed * 0.9) / (maxSpeed - minSpeed * 0.9).coerceAtLeast(0.01))).toFloat()
                Box(Modifier.weight(1f)) { Meter(f, if (isFastest) c.accentInk else c.pace.copy(alpha = 0.75f)) }
                Spacer(Modifier.width(12.dp))
                Column(horizontalAlignment = Alignment.End, modifier = Modifier.width(76.dp)) {
                    Text(Formatters.primarySpeed(w.sport, s.speed, units), style = MasarTheme.type.metricS, color = c.onBackground)
                    if (isFastest) Text(stringResource(R.string.fastest), style = MaterialTheme.typography.labelSmall, color = c.accentInk)
                }
            }
        }
    }
}

@Composable
private fun ElevationChart(pts: List<TrackPoint>, units: UnitSystem) {
    val c = MasarTheme.colors
    val withAlt = pts.filter { it.altitude != null }
    val xs = withAlt.map { Formatters.distanceValue(it.distance, units) }
    val ys = withAlt.map { a -> a.altitude!!.let { if (units == UnitSystem.METRIC) it else it * Formatters.FEET_PER_METER } }
    val dUnit = distanceUnit(); val eUnit = elevationUnit()
    MasarCard(Modifier.fillMaxWidth()) {
        AreaChart(
            xs, ys, c.elevation,
            xText = { String.format(Locale.ROOT, "%.1f %s", it, dUnit) },
            yText = { "${it.toInt()} $eUnit" },
            description = stringResource(R.string.chart_elevation_desc, ys.min().toInt().toString(), ys.max().toInt().toString(), eUnit),
        )
    }
}

@Composable
private fun PaceChart(pts: List<TrackPoint>, w: Workout, units: UnitSystem) {
    val c = MasarTheme.colors
    val moving = pts.filter { it.speed > 0.5 }
    if (moving.size < 2) return
    // Pace in seconds per unit; plotted inverted so faster sits higher.
    val smooth = moving.windowed(5, 1, partialWindows = true) { win -> win.map { it.speed }.average() }
    val xs = moving.map { Formatters.distanceValue(it.distance, units) }
    val ys = if (w.sport.showsPace) smooth.map { Formatters.splitLength(units) / it } else smooth.map { if (units == UnitSystem.METRIC) it * 3.6 else it * 2.23694 }
    val dUnit = distanceUnit(); val sUnit = speedUnit(w.sport)
    val fastestText = if (w.sport.showsPace) Formatters.pace(smooth.max(), units) else Formatters.speed(smooth.max(), units)
    MasarCard(Modifier.fillMaxWidth()) {
        AreaChart(
            xs, ys, c.pace,
            xText = { String.format(Locale.ROOT, "%.1f %s", it, dUnit) },
            yText = { v -> if (w.sport.showsPace) Formatters.pace(Formatters.splitLength(units) / v, units) + " " + sUnit else String.format(Locale.ROOT, "%.1f %s", v, sUnit) },
            description = stringResource(R.string.chart_pace_desc, fastestText),
            invertY = w.sport.showsPace,
            fill = false,
        )
    }
}

@Composable
private fun HeartChart(pts: List<TrackPoint>, units: UnitSystem) {
    val c = MasarTheme.colors
    val hr = pts.filter { it.heartRate != null }
    if (hr.size < 2) return
    val dUnit = distanceUnit()
    val bpm = stringResource(DsR.string.unit_bpm)
    MasarCard(Modifier.fillMaxWidth()) {
        AreaChart(
            hr.map { Formatters.distanceValue(it.distance, units) }, hr.map { it.heartRate!!.toDouble() }, c.heart,
            xText = { String.format(Locale.ROOT, "%.1f %s", it, dUnit) },
            yText = { "${it.toInt()} $bpm" },
            description = stringResource(R.string.chart_hr_desc, hr.minOf { it.heartRate!! }, hr.maxOf { it.heartRate!! }),
        )
    }
}

@Suppress("unused") private val unusedKinds = RecordKind.entries
