package com.fourat.masar.feature.settings

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import androidx.core.os.LocaleListCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import com.fourat.masar.core.data.health.HealthConnectAvailability
import com.fourat.masar.core.data.health.HealthConnectManager
import com.fourat.masar.core.data.health.HealthConnectSyncWorker
import com.fourat.masar.core.data.repo.SettingsRepository
import com.fourat.masar.core.data.repo.UserSettings
import com.fourat.masar.core.designsystem.component.ButtonTone
import com.fourat.masar.core.designsystem.component.CircleIconButton
import com.fourat.masar.core.designsystem.component.MasarButton
import com.fourat.masar.core.designsystem.component.MasarCard
import com.fourat.masar.core.designsystem.component.MasarIndication
import com.fourat.masar.core.designsystem.component.pressScale
import com.fourat.masar.core.designsystem.theme.MasarMotion
import com.fourat.masar.core.designsystem.theme.MasarTheme
import com.fourat.masar.core.model.GpsMode
import com.fourat.masar.core.model.ThemeMode
import com.fourat.masar.core.model.UnitSystem
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class SettingsViewModel @Inject constructor(private val repo: SettingsRepository, val health: HealthConnectManager) : ViewModel() {
    /** Null until read: drawing the defaults first made every switch slide into place on opening. */
    val settings: StateFlow<UserSettings?> = repo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val simulationAllowed: Boolean get() = repo.simulationAllowed
    private val _hcGranted = MutableStateFlow(false)
    val hcGranted = _hcGranted.asStateFlow()

    fun refreshHealth() = viewModelScope.launch { _hcGranted.value = health.hasWriteAccess() }

    /** [onResult] hears whether workouts can now be written. */
    fun connectHealth(onResult: (Boolean) -> Unit) = viewModelScope.launch {
        val ok = health.hasWriteAccess()
        _hcGranted.value = ok
        repo.setHealthConnect(ok)
        onResult(ok)
    }
    fun disconnectHealth() = viewModelScope.launch { repo.setHealthConnect(false) }
    fun setUnits(u: UnitSystem) = viewModelScope.launch { repo.setUnits(u) }
    fun setTheme(t: ThemeMode) = viewModelScope.launch { repo.setTheme(t) }
    fun setGps(g: GpsMode) = viewModelScope.launch { repo.setGpsMode(g) }
    fun setAutoPause(v: Boolean) = viewModelScope.launch { repo.setAutoPause(v) }
    fun setAnnounce(v: Boolean) = viewModelScope.launch { repo.setAnnounceSplits(v) }
    fun setSimulate(v: Boolean) = viewModelScope.launch { repo.setSimulateGps(v) }
    fun setName(v: String) = viewModelScope.launch { repo.setDisplayName(v) }
    fun setWeight(v: Double) = viewModelScope.launch { repo.setWeight(v) }
}

@SuppressLint("BatteryLife")
@Composable
fun SettingsScreen(onBack: () -> Unit, onPrivacy: () -> Unit, versionName: String, vm: SettingsViewModel = hiltViewModel()) {
    val loaded by vm.settings.collectAsStateWithLifecycle()
    val hcGranted by vm.hcGranted.collectAsStateWithLifecycle()
    val c = MasarTheme.colors
    val context = LocalContext.current
    var editName by rememberSaveable { mutableStateOf(false) }
    var editWeight by rememberSaveable { mutableStateOf(false) }
    var resumeTick by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { resumeTick++; vm.refreshHealth() } }
    val healthAvailability = remember(resumeTick) { vm.health.availability() }
    val syncStarted = stringResource(R.string.hc_sync_started)
    val notAllowed = stringResource(R.string.hc_not_allowed)
    val hcLauncher = rememberLauncherForActivityResult(vm.health.permissionContract()) {
        vm.connectHealth { ok ->
            // Earlier workouts go over at once instead of after the next one. After two refusals
            // Android no longer shows the dialog, and the button would seem to do nothing.
            if (ok) HealthConnectSyncWorker.enqueue(context) else Toast.makeText(context, notAllowed, Toast.LENGTH_LONG).show()
        }
    }
    val batteryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { resumeTick++ }
    val ignoresBattery = remember(resumeTick) { context.getSystemService<PowerManager>()?.isIgnoringBatteryOptimizations(context.packageName) == true }

    // The title bar stays put; only the sections scroll, so nothing slides under the status bar.
    Column(Modifier.fillMaxSize().background(c.background).statusBarsPadding().testTag("settings")) {
        Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            CircleIconButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back), onBack)
            Spacer(Modifier.width(14.dp))
            Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineMedium, color = c.onBackground, modifier = Modifier.semantics { heading() })
        }
        val s = loaded ?: return@Column
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Section(stringResource(R.string.section_you)) {
                ValueRow(stringResource(R.string.name), s.displayName.ifBlank { stringResource(R.string.name_unset) }) { editName = true }
                ValueRow(stringResource(R.string.weight), "${weightText(s.weightKg, s.units)} ${weightUnit(s.units)}", stringResource(R.string.weight_help)) { editWeight = true }
            }

            Section(stringResource(R.string.section_display)) {
                Segmented(stringResource(R.string.units), listOf(UnitSystem.METRIC to stringResource(R.string.metric), UnitSystem.IMPERIAL to stringResource(R.string.imperial)), s.units, vm::setUnits)
                Segmented(
                    stringResource(R.string.theme),
                    listOf(ThemeMode.SYSTEM to stringResource(R.string.theme_system), ThemeMode.LIGHT to stringResource(R.string.theme_light), ThemeMode.DARK to stringResource(R.string.theme_dark)),
                    s.theme, vm::setTheme,
                )
                val current = AppCompatDelegate.getApplicationLocales().toLanguageTags().ifEmpty { "" }.substringBefore('-')
                Segmented(
                    stringResource(R.string.language),
                    listOf("" to stringResource(R.string.language_system), "en" to "English", "ar" to "العربية"),
                    current,
                    onSelect = { tag: String -> AppCompatDelegate.setApplicationLocales(if (tag.isEmpty()) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(tag)) },
                )
            }

            Section(stringResource(R.string.section_recording)) {
                Segmented(stringResource(R.string.gps_mode), listOf(GpsMode.PRECISE to stringResource(R.string.gps_precise), GpsMode.BALANCED to stringResource(R.string.gps_balanced)), s.gpsMode, vm::setGps, stringResource(R.string.gps_help))
                SwitchRow(stringResource(R.string.auto_pause), stringResource(R.string.auto_pause_help), s.autoPause, vm::setAutoPause)
                SwitchRow(stringResource(R.string.announce), stringResource(R.string.announce_help), s.announceSplits, vm::setAnnounce)
                // A release has no simulator: someone who turned it on by mistake recorded a run in a city they were not in.
                if (vm.simulationAllowed) SwitchRow(stringResource(R.string.simulate), stringResource(R.string.simulate_help), s.simulateGps, vm::setSimulate, Modifier.testTag("simulate-switch"))
            }

            Section(stringResource(R.string.section_health)) {
                when (healthAvailability) {
                    HealthConnectAvailability.UNAVAILABLE -> Text(stringResource(R.string.hc_unavailable), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceMuted)
                    HealthConnectAvailability.NEEDS_UPDATE -> {
                        Text(stringResource(R.string.hc_update), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceMuted)
                        MasarButton(stringResource(R.string.hc_connect), {
                            context.openFirst(
                                "market://details?id=com.google.android.apps.healthdata".toUri(),
                                "https://play.google.com/store/apps/details?id=com.google.android.apps.healthdata".toUri(),
                            )
                        }, tone = ButtonTone.Tonal)
                    }
                    HealthConnectAvailability.AVAILABLE -> {
                        if (hcGranted && s.healthConnect) {
                            StatusLine(Icons.Rounded.Favorite, stringResource(R.string.hc_connected), c.heart)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                                MasarButton(stringResource(R.string.hc_sync_now), {
                                    HealthConnectSyncWorker.enqueue(context)
                                    Toast.makeText(context, syncStarted, Toast.LENGTH_SHORT).show()
                                }, tone = ButtonTone.Tonal)
                                TextButton({ vm.disconnectHealth() }) { Text(stringResource(R.string.hc_stop), color = c.onSurfaceMuted) }
                            }
                        } else {
                            MasarButton(stringResource(R.string.hc_connect), { hcLauncher.launch(vm.health.permissions) }, icon = Icons.Rounded.Favorite, modifier = Modifier.testTag("hc-connect"))
                        }
                    }
                }
                Text(stringResource(R.string.hc_help), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceMuted)
            }

            Section(stringResource(R.string.section_reliability)) {
                if (ignoresBattery) {
                    StatusLine(Icons.Rounded.CheckCircle, stringResource(R.string.battery_ok), c.success)
                } else {
                    StatusLine(Icons.Rounded.Warning, stringResource(R.string.battery_restricted), c.warning)
                    MasarButton(stringResource(R.string.battery_fix), {
                        runCatching { batteryLauncher.launch(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, "package:${context.packageName}".toUri())) }
                    }, tone = ButtonTone.Tonal)
                }
                Text(stringResource(R.string.oem_help), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceMuted)
                TextButton({ context.openFirst("https://dontkillmyapp.com".toUri()) }) {
                    Text(stringResource(R.string.open_guide), color = c.accentInk)
                }
            }

            Section(stringResource(R.string.section_about)) {
                Text(stringResource(R.string.version, versionName), style = MaterialTheme.typography.bodyMedium, color = c.onBackground)
                Text(stringResource(R.string.map_attribution), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceMuted)
                TextButton(onPrivacy) { Text(stringResource(R.string.privacy), color = c.accentInk) }
            }
            Spacer(Modifier.height(24.dp))
        }
        if (editName) {
            TextDialog(
                stringResource(R.string.name), s.displayName,
                KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done), { editName = false },
            ) { vm.setName(it); editName = false }
        }
        if (editWeight) {
            TextDialog(
                "${stringResource(R.string.weight)} (${weightUnit(s.units)})", weightText(s.weightKg, s.units),
                KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done), { editWeight = false },
                valid = { parseWeight(it, s.units) != null },
            ) { parseWeight(it, s.units)?.let(vm::setWeight); editWeight = false }
        }
    }
}

@Composable
private fun weightUnit(units: UnitSystem) = stringResource(if (units == UnitSystem.METRIC) R.string.kg else R.string.lb)

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(title, style = MasarTheme.type.overline, color = MasarTheme.colors.onSurfaceMuted, modifier = Modifier.padding(top = 12.dp, start = 4.dp).semantics { heading() })
    MasarCard(Modifier.fillMaxWidth()) { Column(verticalArrangement = Arrangement.spacedBy(16.dp), content = content) }
}

@Composable
private fun ValueRow(label: String, value: String, help: String? = null, onClick: () -> Unit) {
    val c = MasarTheme.colors
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleSmall, color = c.onBackground)
            if (help != null) Text(help, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceMuted)
        }
        Text(value, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceMuted)
    }
}

@Composable
private fun SwitchRow(label: String, help: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val c = MasarTheme.colors
    // One control for TalkBack: the row carries the label and the on/off state, the switch only shows it.
    Row(
        modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).toggleable(checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label, style = MaterialTheme.typography.titleSmall, color = c.onBackground)
            Text(help, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceMuted)
        }
        Switch(
            checked, null,
            colors = SwitchDefaults.colors(checkedTrackColor = c.accent, checkedThumbColor = c.onAccent, uncheckedTrackColor = c.surfaceSunken),
        )
    }
}

@Composable
private fun <T> Segmented(label: String, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, help: String? = null) {
    val c = MasarTheme.colors
    Column {
        Text(label, style = MaterialTheme.typography.titleSmall, color = c.onBackground)
        if (help != null) Text(help, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceMuted)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().selectableGroup().clip(CircleShape).background(c.surfaceSunken).padding(4.dp)) {
            options.forEach { (value, text) ->
                val on = value == selected
                val a by animateFloatAsState(if (on) 1f else 0f, MasarMotion.soft(), label = "seg")
                val interaction = remember { MutableInteractionSource() }
                Box(
                    Modifier.weight(1f).pressScale(interaction).clip(CircleShape).background(c.onBackground.copy(alpha = a))
                        .selectable(on, interaction, MasarIndication, role = Role.RadioButton) { onSelect(value) }
                        .heightIn(min = 48.dp).padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(text, style = MaterialTheme.typography.labelLarge, color = if (on) c.background else c.onSurfaceMuted, textAlign = TextAlign.Center) }
            }
        }
    }
}

@Composable
private fun StatusLine(icon: ImageVector, text: String, tint: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MasarTheme.colors.onBackground)
    }
}

@Composable
private fun TextDialog(title: String, initial: String, keyboard: KeyboardOptions, onDismiss: () -> Unit, valid: (String) -> Boolean = { true }, onSave: (String) -> Unit) {
    var v by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                v, { v = it.take(24) }, singleLine = true, isError = !valid(v),
                keyboardOptions = keyboard, keyboardActions = KeyboardActions { if (valid(v)) onSave(v) },
            )
        },
        confirmButton = { TextButton({ onSave(v) }, enabled = valid(v)) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Opens the first link something on the phone can handle; nothing happens (no crash) if none can. */
private fun Context.openFirst(vararg uris: Uri) {
    for (uri in uris) {
        val ok = runCatching { startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        if (ok) return
    }
}
