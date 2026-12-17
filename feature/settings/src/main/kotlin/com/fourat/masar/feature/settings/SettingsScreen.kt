package com.fourat.masar.feature.settings

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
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
import com.fourat.masar.core.designsystem.component.pressScale
import com.fourat.masar.core.designsystem.theme.MasarMotion
import com.fourat.masar.core.designsystem.theme.MasarTheme
import com.fourat.masar.core.model.GpsMode
import com.fourat.masar.core.model.ThemeMode
import com.fourat.masar.core.model.UnitSystem
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class SettingsViewModel @Inject constructor(private val repo: SettingsRepository, val health: HealthConnectManager) : ViewModel() {
    val settings: StateFlow<UserSettings> = repo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, UserSettings())
    private val _hcGranted = MutableStateFlow(false)
    val hcGranted = _hcGranted.asStateFlow()

    fun refreshHealth() = viewModelScope.launch { _hcGranted.value = health.hasWriteAccess() }
    fun onHealthResult(granted: Set<String>) = viewModelScope.launch {
        val ok = granted.isNotEmpty() && health.hasWriteAccess()
        _hcGranted.value = ok
        repo.setHealthConnect(ok)
    }
    fun setUnits(u: UnitSystem) = viewModelScope.launch { repo.setUnits(u) }
    fun setTheme(t: ThemeMode) = viewModelScope.launch { repo.setTheme(t) }
    fun setGps(g: GpsMode) = viewModelScope.launch { repo.setGpsMode(g) }
    fun setAutoPause(v: Boolean) = viewModelScope.launch { repo.setAutoPause(v) }
    fun setAnnounce(v: Boolean) = viewModelScope.launch { repo.setAnnounceSplits(v) }
    fun setSimulate(v: Boolean) = viewModelScope.launch { repo.setSimulateGps(v) }
    fun setName(v: String) = viewModelScope.launch { repo.setDisplayName(v) }
    fun setWeight(v: Double) = viewModelScope.launch { repo.setWeight(v.coerceIn(30.0, 250.0)) }
}

@SuppressLint("BatteryLife")
@Composable
fun SettingsScreen(onBack: () -> Unit, versionName: String, vm: SettingsViewModel = hiltViewModel()) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val hcGranted by vm.hcGranted.collectAsStateWithLifecycle()
    val c = MasarTheme.colors
    val context = LocalContext.current
    var editName by remember { mutableStateOf(false) }
    var editWeight by remember { mutableStateOf(false) }
    var resumeTick by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { resumeTick++; vm.refreshHealth() } }
    val hcLauncher = rememberLauncherForActivityResult(vm.health.permissionContract()) { vm.onHealthResult(it) }
    val batteryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { resumeTick++ }
    val ignoresBattery = remember(resumeTick) { context.getSystemService<PowerManager>()?.isIgnoringBatteryOptimizations(context.packageName) == true }

    // The title bar stays put; only the sections scroll, so nothing slides under the status bar.
    Column(Modifier.fillMaxSize().background(c.background).statusBarsPadding().testTag("settings")) {
        Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            CircleIconButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back), onBack)
            Spacer(Modifier.width(14.dp))
            Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineMedium, color = c.onBackground)
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Section(stringResource(R.string.section_you)) {
                ValueRow(stringResource(R.string.name), s.displayName.ifBlank { stringResource(R.string.name_unset) }) { editName = true }
                ValueRow(stringResource(R.string.weight), "${s.weightKg.toInt()} ${stringResource(R.string.kg)}", stringResource(R.string.weight_help)) { editWeight = true }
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
                SwitchRow(stringResource(R.string.simulate), stringResource(R.string.simulate_help), s.simulateGps, vm::setSimulate, Modifier.testTag("simulate-switch"))
            }

            Section(stringResource(R.string.section_health)) {
                when (vm.health.availability()) {
                    HealthConnectAvailability.UNAVAILABLE -> Text(stringResource(R.string.hc_unavailable), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceMuted)
                    HealthConnectAvailability.NEEDS_UPDATE -> {
                        Text(stringResource(R.string.hc_update), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceMuted)
                        MasarButton(stringResource(R.string.hc_connect), {
                            context.openFirst(
                                Uri.parse("market://details?id=com.google.android.apps.healthdata"),
                                Uri.parse("https://play.google.com/store/apps/details?id=com.google.android.apps.healthdata"),
                            )
                        }, tone = ButtonTone.Tonal)
                    }
                    HealthConnectAvailability.AVAILABLE -> {
                        if (hcGranted && s.healthConnect) {
                            StatusLine(Icons.Rounded.Favorite, stringResource(R.string.hc_connected), c.heart)
                            MasarButton(stringResource(R.string.hc_sync_now), { HealthConnectSyncWorker.enqueue(context) }, tone = ButtonTone.Tonal)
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
                        runCatching { batteryLauncher.launch(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))) }
                    }, tone = ButtonTone.Tonal)
                }
                Text(stringResource(R.string.oem_help), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceMuted)
                TextButton({ context.openFirst(Uri.parse("https://dontkillmyapp.com")) }) {
                    Text(stringResource(R.string.open_guide), color = c.accentInk)
                }
            }

            Section(stringResource(R.string.section_about)) {
                Text(stringResource(R.string.version, versionName), style = MaterialTheme.typography.bodyMedium, color = c.onBackground)
                Text(stringResource(R.string.map_attribution), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceMuted)
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (editName) TextDialog(stringResource(R.string.name), s.displayName, KeyboardType.Text, { editName = false }) { vm.setName(it); editName = false }
    if (editWeight) TextDialog(stringResource(R.string.weight), s.weightKg.toInt().toString(), KeyboardType.Number, { editWeight = false }) {
        it.toDoubleOrNull()?.let(vm::setWeight); editWeight = false
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(title, style = MasarTheme.type.overline, color = MasarTheme.colors.onSurfaceMuted, modifier = Modifier.padding(top = 12.dp, start = 4.dp))
    MasarCard(Modifier.fillMaxWidth()) { Column(verticalArrangement = Arrangement.spacedBy(16.dp), content = content) }
}

@Composable
private fun ValueRow(label: String, value: String, help: String? = null, onClick: () -> Unit) {
    val c = MasarTheme.colors
    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable(role = Role.Button, onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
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
    Row(modifier.fillMaxWidth().clickable(role = Role.Switch) { onChange(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label, style = MaterialTheme.typography.titleSmall, color = c.onBackground)
            Text(help, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceMuted)
        }
        Switch(
            checked, onChange,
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
        Row(Modifier.fillMaxWidth().clip(CircleShape).background(c.surfaceSunken).padding(4.dp)) {
            options.forEach { (value, text) ->
                val on = value == selected
                val a by animateFloatAsState(if (on) 1f else 0f, MasarMotion.soft(), label = "seg")
                val interaction = remember { MutableInteractionSource() }
                Box(
                    Modifier.weight(1f).pressScale(interaction).clip(CircleShape).background(c.onBackground.copy(alpha = a))
                        .clickable(interaction, null, role = Role.RadioButton) { onSelect(value) }.padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(text, style = MaterialTheme.typography.labelLarge, color = if (on) c.background else c.onSurfaceMuted) }
            }
        }
    }
}

@Composable
private fun StatusLine(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, tint: androidx.compose.ui.graphics.Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MasarTheme.colors.onBackground)
    }
}

@Composable
private fun TextDialog(title: String, initial: String, type: KeyboardType, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var v by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(v, { v = it.take(24) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = type)) },
        confirmButton = { TextButton({ onSave(v) }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Suppress("unused") private val l = Locale.ROOT

/** Opens the first link something on the phone can handle; nothing happens (no crash) if none can. */
private fun Context.openFirst(vararg uris: Uri) {
    for (uri in uris) {
        val ok = runCatching { startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        if (ok) return
    }
}
