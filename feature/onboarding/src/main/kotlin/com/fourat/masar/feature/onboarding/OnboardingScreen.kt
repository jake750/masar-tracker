package com.fourat.masar.feature.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fourat.masar.core.data.repo.SettingsRepository
import com.fourat.masar.core.data.repo.Weeks
import com.fourat.masar.core.designsystem.component.ButtonTone
import com.fourat.masar.core.designsystem.component.MasarButton
import com.fourat.masar.core.designsystem.component.staggeredAppear
import com.fourat.masar.core.designsystem.format.Formatters
import com.fourat.masar.core.designsystem.format.distanceUnit
import com.fourat.masar.core.designsystem.theme.MasarMotion
import com.fourat.masar.core.designsystem.theme.MasarTheme
import com.fourat.masar.core.map.RouteThumbnail
import com.fourat.masar.core.model.UnitSystem
import com.fourat.masar.core.tracking.Polyline
import com.fourat.masar.core.tracking.RouteSimulator
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@HiltViewModel
class OnboardingViewModel @Inject constructor(private val settings: SettingsRepository) : ViewModel() {
    fun finish(name: String, units: UnitSystem, goalMeters: Double, done: () -> Unit) = viewModelScope.launch {
        settings.setDisplayName(name)
        settings.setUnits(units)
        settings.setWeeklyGoal(goalMeters)
        settings.setOnboardingDone(true)
        done()
    }
}

/**
 * Three short steps: a welcome with the brand moment, what the app does, and a setup page that
 * asks only what changes the first screen (units and goal). Permissions are asked later, in
 * context, when the user taps Start; [permissions] lets the app show them here too.
 */
@Composable
fun OnboardingScreen(onDone: () -> Unit, permissions: @Composable (onComplete: () -> Unit) -> Unit, vm: OnboardingViewModel = hiltViewModel()) {
    val c = MasarTheme.colors
    var page by rememberSaveable { mutableIntStateOf(0) }
    var name by rememberSaveable { mutableStateOf("") }
    var units by rememberSaveable { mutableStateOf(defaultUnits(Weeks.regionalLocale().country)) }
    var goal by rememberSaveable { mutableDoubleStateOf(weeklyGoals(units)[1]) }
    val pages = 4
    val forward = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    BackHandler(page > 0) { page-- }
    Column(Modifier.fillMaxSize().background(c.background).statusBarsPadding().navigationBarsPadding().imePadding().testTag("onboarding")) {
        Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Dots(page, pages)
            Spacer(Modifier.weight(1f))
            // Kept in layout on every page so the dots don't jump when it hides.
            Text(
                stringResource(R.string.skip), style = MaterialTheme.typography.labelLarge, color = c.onSurfaceMuted,
                modifier = Modifier.alpha(if (page < 2) 1f else 0f).then(if (page < 2) Modifier else Modifier.clearAndSetSemantics {})
                    .minimumInteractiveComponentSize().clip(CircleShape)
                    .clickable(enabled = page < 2, role = Role.Button) { page = 2 }.padding(10.dp),
            )
        }
        AnimatedContent(
            page, Modifier.weight(1f), label = "page",
            transitionSpec = {
                val dir = if (targetState > initialState) forward else -forward
                (slideInHorizontally(MasarMotion.bounceOffset) { it / 3 * dir } + fadeIn())
                    .togetherWith(slideOutHorizontally(MasarMotion.exit()) { -it / 4 * dir } + fadeOut(MasarMotion.exit()))
            },
        ) { p ->
            when (p) {
                0 -> Welcome()
                1 -> Features()
                2 -> Setup(name, { name = it }, units, { goal = matchingGoal(goal, units, it); units = it }, goal, { goal = it })
                else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                    permissions { vm.finish(name, units, goal, onDone) }
                }
            }
        }
        if (page < 3) {
            MasarButton(
                stringResource(if (page == 0) R.string.get_started else R.string.next),
                { page++ },
                Modifier.fillMaxWidth().padding(20.dp).testTag("onboarding-next"),
                tone = if (page == 0) ButtonTone.Accent else ButtonTone.Ink,
            )
        }
    }
}

@Composable
private fun Dots(page: Int, count: Int) {
    val c = MasarTheme.colors
    val label = stringResource(R.string.page_of, page + 1, count)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.semantics { contentDescription = label }) {
        repeat(count) { i ->
            val w by animateDpAsState(if (i == page) 24.dp else 8.dp, MasarMotion.soft(), label = "dot")
            Box(Modifier.height(8.dp).width(w).clip(CircleShape).background(if (i == page) c.accentInk else c.outline))
        }
    }
}

@Composable
private fun Welcome() {
    val c = MasarTheme.colors
    val route = remember { Polyline.encode(Polyline.simplify(RouteSimulator.DEMO_ROUTE, 12.0)) }
    CenteredPage {
        Box(Modifier.fillMaxWidth().height(260.dp).staggeredAppear(0), contentAlignment = Alignment.Center) {
            Box(Modifier.size(240.dp).clip(CircleShape).background(c.accent))
            RouteThumbnail(route, c.onAccent, Modifier.size(180.dp))
        }
        Spacer(Modifier.height(32.dp))
        Text(stringResource(R.string.welcome_title), style = MaterialTheme.typography.displayMedium, color = c.onBackground, modifier = Modifier.staggeredAppear(1).semantics { heading() })
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.welcome_body), style = MaterialTheme.typography.bodyLarge, color = c.onSurfaceMuted, modifier = Modifier.staggeredAppear(2))
    }
}

/** Centred when it fits, and scrolls on a small phone or with large text instead of being cut off. */
@Composable
private fun CenteredPage(content: @Composable ColumnScope.() -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.Center, content = content,
    )
}

@Composable
private fun Features() {
    CenteredPage {
        FeatureRow(0, Icons.Rounded.PhoneAndroid, R.string.feature_1_title, R.string.feature_1_body)
        FeatureRow(1, Icons.Rounded.BarChart, R.string.feature_2_title, R.string.feature_2_body)
        FeatureRow(2, Icons.Rounded.Watch, R.string.feature_3_title, R.string.feature_3_body)
    }
}

@Composable
private fun FeatureRow(i: Int, icon: ImageVector, title: Int, body: Int) {
    val c = MasarTheme.colors
    Row(Modifier.padding(vertical = 14.dp).staggeredAppear(i)) {
        Box(Modifier.size(52.dp).clip(CircleShape).background(if (i == 0) c.accent else c.surfaceRaised), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = if (i == 0) c.onAccent else c.onBackground)
        }
        Spacer(Modifier.width(16.dp))
        Column {
            Text(stringResource(title), style = MaterialTheme.typography.titleLarge, color = c.onBackground)
            Text(stringResource(body), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceMuted)
        }
    }
}

@Composable
private fun Setup(name: String, onName: (String) -> Unit, units: UnitSystem, onUnits: (UnitSystem) -> Unit, goal: Double, onGoal: (Double) -> Unit) {
    val c = MasarTheme.colors
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.setup_title), style = MaterialTheme.typography.displaySmall, color = c.onBackground, modifier = Modifier.staggeredAppear(0).semantics { heading() })
        OutlinedTextField(
            name, { onName(it.take(24)) }, label = { Text(stringResource(R.string.setup_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth().staggeredAppear(1),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
        )
        Text(stringResource(R.string.setup_units), style = MasarTheme.type.overline, color = c.onSurfaceMuted)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.staggeredAppear(2).selectableGroup()) {
            Chip(stringResource(R.string.ob_metric), units == UnitSystem.METRIC) { onUnits(UnitSystem.METRIC) }
            Chip(stringResource(R.string.ob_imperial), units == UnitSystem.IMPERIAL) { onUnits(UnitSystem.IMPERIAL) }
        }
        Text(stringResource(R.string.setup_goal), style = MasarTheme.type.overline, color = c.onSurfaceMuted)
        val unit = distanceUnit(units)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.staggeredAppear(3).selectableGroup()) {
            weeklyGoals(units).forEach { o ->
                Chip("${Formatters.distanceValue(o, units).roundToInt()} $unit", abs(o - goal) < 1) { onGoal(o) }
            }
        }
    }
}

@Composable
private fun Chip(text: String, on: Boolean, onClick: () -> Unit) {
    val c = MasarTheme.colors
    Text(
        text, style = MaterialTheme.typography.labelLarge, color = if (on) c.onAccent else c.onBackground,
        modifier = Modifier.clip(CircleShape).background(if (on) c.accent else c.surfaceRaised)
            .selectable(on, role = Role.RadioButton, onClick = onClick).padding(horizontal = 18.dp, vertical = 14.dp),
    )
}
