package com.fourat.masar.app.nav

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.fourat.masar.app.LaunchAction
import com.fourat.masar.app.PrivacyActivity
import com.fourat.masar.app.R
import com.fourat.masar.core.data.session.LiveSessionBus
import com.fourat.masar.core.designsystem.component.MasarIndication
import com.fourat.masar.core.designsystem.component.pressScale
import com.fourat.masar.core.designsystem.theme.MasarMotion
import com.fourat.masar.core.designsystem.theme.MasarTheme
import com.fourat.masar.core.model.Sport
import com.fourat.masar.feature.activities.ActivitiesScreen
import com.fourat.masar.feature.activities.DetailScreen
import com.fourat.masar.feature.challenges.ChallengesScreen
import com.fourat.masar.feature.onboarding.OnboardingScreen
import com.fourat.masar.feature.progress.HomeScreen
import com.fourat.masar.feature.progress.ProgressScreen
import com.fourat.masar.feature.record.permission.PermissionFlow
import com.fourat.masar.feature.record.ui.LiveSessionBar
import com.fourat.masar.feature.record.ui.RecordScreen
import com.fourat.masar.feature.settings.SettingsScreen
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class ShellViewModel @Inject constructor(bus: LiveSessionBus) : ViewModel() {
    val live = bus.state
}

private object Routes {
    const val ONBOARDING = "onboarding"
    const val HOME = "home"
    const val ACTIVITIES = "activities"
    const val PROGRESS = "progress"
    const val CHALLENGES = "challenges"
    const val SETTINGS = "settings"
    const val RECORD = "record?auto={auto}&sport={sport}"
    const val DETAIL = "detail/{id}?celebrate={celebrate}"
    fun record(auto: Boolean = false, sport: String? = null) = "record?auto=$auto" + sport?.let { "&sport=$it" }.orEmpty()
    fun detail(id: Long, celebrate: Boolean = false) = "detail/$id?celebrate=$celebrate"
}

private data class Tab(val route: String, val icon: ImageVector, val label: Int)

@Composable
fun MasarNavHost(
    onboardingDone: Boolean,
    launchAction: LaunchAction?,
    onLaunchActionConsumed: () -> Unit,
    versionName: String,
    shell: ShellViewModel = hiltViewModel(),
) {
    val nav = rememberNavController()
    val live by shell.live.collectAsStateWithLifecycle()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val tabs = remember {
        listOf(
            Tab(Routes.HOME, Icons.Rounded.Home, R.string.tab_today),
            Tab(Routes.ACTIVITIES, Icons.Rounded.Route, R.string.tab_activities),
            Tab(Routes.PROGRESS, Icons.Rounded.BarChart, R.string.tab_progress),
            Tab(Routes.CHALLENGES, Icons.Rounded.EmojiEvents, R.string.tab_challenges),
        )
    }
    val showBar = route in tabs.map { it.route }
    var challengeLink by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(launchAction, onboardingDone) {
        val a = launchAction ?: return@LaunchedEffect
        if (!onboardingDone) return@LaunchedEffect
        when (a) {
            LaunchAction.OpenRecord -> nav.navigate(Routes.record()) { launchSingleTop = true }
            // A fresh recorder: one left open remembers that it has already started by itself once.
            is LaunchAction.StartRecording -> nav.navigate(Routes.record(auto = true, sport = a.sport)) { popUpTo(Routes.RECORD) { inclusive = true } }
            is LaunchAction.Challenge -> {
                challengeLink = a.link
                nav.navigateTab(Routes.CHALLENGES)
            }
        }
        onLaunchActionConsumed()
    }

    // Measured, not assumed: three-button navigation and large text both make the bars taller.
    val density = LocalDensity.current
    var barsHeight by remember { mutableStateOf(0.dp) }
    val padding = PaddingValues(bottom = if (showBar) barsHeight else 0.dp)
    Box(Modifier.fillMaxSize().background(MasarTheme.colors.background)) {
        NavHost(
            nav,
            startDestination = if (onboardingDone) Routes.HOME else Routes.ONBOARDING,
            enterTransition = { fadeIn(MasarMotion.appear()) + scaleIn(MasarMotion.soft(), initialScale = 0.98f) },
            exitTransition = { fadeOut(MasarMotion.exit()) },
            popEnterTransition = { fadeIn(MasarMotion.appear()) },
            popExitTransition = { fadeOut(MasarMotion.exit()) + scaleOut(MasarMotion.exit(), targetScale = 0.98f) },
        ) {
            composable(Routes.ONBOARDING) {
                OnboardingScreen(
                    onDone = { nav.navigate(Routes.HOME) { popUpTo(Routes.ONBOARDING) { inclusive = true } } },
                    permissions = { done -> PermissionFlow(onComplete = done, modifier = Modifier.fillMaxWidth().padding(20.dp)) },
                )
            }
            composable(Routes.HOME) {
                HomeScreen(
                    onStart = { nav.open(Routes.record()) },
                    onOpenWorkout = { nav.open(Routes.detail(it)) },
                    onSeeAll = { nav.navigateTab(Routes.ACTIVITIES) },
                    onSettings = { nav.open(Routes.SETTINGS) },
                    contentPadding = padding,
                )
            }
            composable(Routes.ACTIVITIES) {
                ActivitiesScreen(onOpen = { nav.open(Routes.detail(it)) }, onStart = { nav.open(Routes.record()) }, contentPadding = padding)
            }
            composable(Routes.PROGRESS) { ProgressScreen(onOpenWorkout = { nav.open(Routes.detail(it)) }, contentPadding = padding) }
            composable(Routes.CHALLENGES) {
                ChallengesScreen(contentPadding = padding, pendingLink = challengeLink, onLinkConsumed = { challengeLink = null })
            }
            composable(Routes.SETTINGS) { e ->
                val context = LocalContext.current
                SettingsScreen(
                    onBack = { nav.close(e) },
                    onPrivacy = { context.startActivity(Intent(context, PrivacyActivity::class.java)) },
                    versionName = versionName,
                )
            }
            composable(
                Routes.RECORD,
                arguments = listOf(
                    navArgument("auto") { type = NavType.BoolType; defaultValue = false },
                    navArgument("sport") { type = NavType.StringType; nullable = true; defaultValue = null },
                ),
                enterTransition = { slideInVertically(MasarMotion.soft()) { it / 3 } + fadeIn(MasarMotion.appear()) },
                popExitTransition = { slideOutVertically(MasarMotion.exit()) { it / 3 } + fadeOut(MasarMotion.exit()) },
            ) { e ->
                RecordScreen(
                    onClose = { nav.close(e) },
                    onSaved = { id ->
                        nav.navigate(Routes.detail(id, celebrate = true)) { popUpTo(Routes.RECORD) { inclusive = true } }
                    },
                    autoStart = e.arguments?.getBoolean("auto") == true,
                    autoStartSport = e.arguments?.getString("sport")?.let { name -> Sport.entries.firstOrNull { it.name == name } },
                )
            }
            composable(
                Routes.DETAIL,
                arguments = listOf(
                    navArgument("id") { type = NavType.LongType },
                    navArgument("celebrate") { type = NavType.BoolType; defaultValue = false },
                ),
            ) { e -> DetailScreen(onBack = { nav.close(e) }, celebrate = e.arguments?.getBoolean("celebrate") == true) }
        }

        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().onSizeChanged { barsHeight = with(density) { it.height.toDp() } }) {
            AnimatedVisibility(
                live.isActive && route != Routes.RECORD,
                enter = slideInVertically(MasarMotion.bounceOffset) { it } + fadeIn(),
                exit = slideOutVertically(MasarMotion.exit()) { it } + fadeOut(MasarMotion.exit()),
            ) {
                LiveSessionBar(
                    live, MasarTheme.units, onClick = { nav.open(Routes.record()) },
                    modifier = Modifier.padding(horizontal = 12.dp).let { if (!showBar) it.navigationBarsPadding().padding(bottom = 8.dp) else it },
                )
            }
            AnimatedVisibility(
                showBar,
                enter = slideInVertically(MasarMotion.soft()) { it } + fadeIn(),
                exit = slideOutVertically(MasarMotion.exit()) { it } + fadeOut(MasarMotion.exit()),
            ) {
                BottomBar(tabs, route, recording = live.isActive, onTab = { nav.navigateTab(it) }, onRecord = { nav.open(Routes.record()) })
            }
        }
    }
}

/** A double tap opens one screen, not two on top of each other. */
private fun NavHostController.open(route: String) = navigate(route) { launchSingleTop = true }

/** Goes back only while [entry] is on top: a double tap on Back must not close the screen behind it too. */
private fun NavHostController.close(entry: NavBackStackEntry) { if (currentBackStackEntry?.id == entry.id) popBackStack() }

private fun NavHostController.navigateTab(route: String) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

@Composable
private fun BottomBar(tabs: List<Tab>, current: String?, recording: Boolean, onTab: (String) -> Unit, onRecord: () -> Unit) {
    val c = MasarTheme.colors
    Box(Modifier.fillMaxWidth().background(c.background.copy(alpha = 0.96f)).navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().selectableGroup().heightIn(min = 72.dp).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            tabs.take(2).forEach { TabItem(it, current == it.route, onTab) }
            RecordTab(recording, onRecord)
            tabs.drop(2).forEach { TabItem(it, current == it.route, onTab) }
        }
    }
}

@Composable
private fun RowScope.TabItem(tab: Tab, selected: Boolean, onTab: (String) -> Unit) {
    val c = MasarTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val pill by animateFloatAsState(if (selected) 1f else 0f, MasarMotion.bounce(), label = "pill")
    Column(
        Modifier.weight(1f).pressScale(interaction).clip(MaterialTheme.shapes.medium)
            .selectable(selected, interaction, MasarIndication, role = Role.Tab) { onTab(tab.route) }
            .padding(vertical = 6.dp).testTag("tab-${tab.route}"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Box(Modifier.size(width = 56.dp, height = 30.dp).scale(scaleX = 0.6f + 0.4f * pill, scaleY = 1f).clip(CircleShape).background(c.accent.copy(alpha = pill)))
            Icon(tab.icon, null, tint = if (selected) c.onAccent else c.onSurfaceMuted, modifier = Modifier.size(22.dp))
        }
        Text(
            stringResource(tab.label), style = MaterialTheme.typography.labelSmall, color = if (selected) c.onBackground else c.onSurfaceMuted,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
private fun RecordTab(recording: Boolean, onClick: () -> Unit) {
    val c = MasarTheme.colors
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier.size(58.dp).pressScale(interaction).clip(CircleShape).background(if (recording) c.heart else c.onBackground)
            .clickable(interaction, MasarIndication, role = Role.Button, onClick = onClick).testTag("tab-record"),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.FiberManualRecord, stringResource(if (recording) R.string.record_open else R.string.record), tint = if (recording) c.background else c.accent, modifier = Modifier.size(26.dp))
    }
}
