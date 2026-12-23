package com.fourat.masar.feature.record.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fourat.masar.core.data.repo.SettingsRepository
import com.fourat.masar.core.data.repo.UserSettings
import com.fourat.masar.core.data.session.ActiveSessionStore
import com.fourat.masar.core.data.session.LiveSessionBus
import com.fourat.masar.core.data.session.SavedSession
import com.fourat.masar.core.designsystem.chart.thin
import com.fourat.masar.core.model.LatLng
import com.fourat.masar.core.model.LiveSession
import com.fourat.masar.core.model.Sport
import com.fourat.masar.core.tracking.RouteSimulator
import com.fourat.masar.core.tracking.SamplingRequest
import com.fourat.masar.feature.record.location.FusedLocationSource
import com.fourat.masar.feature.record.service.TrackingController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class GpsPreview(val accuracy: Float? = null, val location: LatLng? = null)

@HiltViewModel
class RecordViewModel @Inject constructor(
    private val bus: LiveSessionBus,
    private val controller: TrackingController,
    private val settingsRepo: SettingsRepository,
    store: ActiveSessionStore,
    private val fused: FusedLocationSource,
    private val savedState: SavedStateHandle,
) : ViewModel() {
    val live: StateFlow<LiveSession> = bus.state
    val saved: StateFlow<SavedSession?> = bus.lastSaved
    val settings: StateFlow<UserSettings> = settingsRepo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, UserSettings())
    val route: StateFlow<List<LatLng>> = store.observePoints()
        .map { pts -> pts.map { LatLng(it.latitude, it.longitude) }.thin(1_500) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _preview = MutableStateFlow(GpsPreview())
    val preview: StateFlow<GpsPreview> = _preview.asStateFlow()
    private var previewJob: Job? = null

    val demoStart: LatLng = RouteSimulator.DEMO_ROUTE.first()

    init { bus.forgetSaved() }

    /** Warm up GPS on the start screen so the signal pill is honest and the start is instant. */
    fun startPreview() {
        if (previewJob?.isActive == true) return
        previewJob = viewModelScope.launch {
            fused.lastKnown()?.let { _preview.value = _preview.value.copy(location = it) }
            fused.updates(SamplingRequest(2_000, 1_000, 0f, true)).collect {
                _preview.value = GpsPreview(it.accuracy, LatLng(it.latitude, it.longitude))
            }
        }
    }

    fun stopPreview() { previewJob?.cancel(); previewJob = null }

    fun setSport(sport: Sport) = viewModelScope.launch { settingsRepo.setLastSport(sport) }
    fun toggleAutoPause() = viewModelScope.launch { settingsRepo.setAutoPause(!settings.value.autoPause) }

    fun start(sport: Sport) {
        stopPreview()
        viewModelScope.launch { controller.start(sport, settingsRepo.current().simulateGps) }
    }

    /**
     * The widget's / watch's start request, honoured once per screen. The route keeps `auto=true`,
     * so without this a Discard (or "too short") would land back on the start screen and start a
     * new recording at once. Survives process death through the saved state.
     */
    fun autoStartOnce(sport: Sport?) {
        if (savedState.get<Boolean>(KEY_AUTO_STARTED) == true) return
        savedState[KEY_AUTO_STARTED] = true
        startFromSaved(sport)
    }

    /**
     * Widget / watch start: reads the stored settings, not the possibly not-yet-loaded state.
     * The sport chosen on the watch wins over the last one used on the phone.
     */
    private fun startFromSaved(sport: Sport?) {
        stopPreview()
        viewModelScope.launch {
            val s = settingsRepo.current()
            sport?.let { settingsRepo.setLastSport(it) }
            controller.start(sport ?: s.lastSport, s.simulateGps)
        }
    }

    fun pause() = controller.pause()
    fun resume() = controller.resume()
    fun finish() = controller.finish()
    fun discard() = controller.discard()
    fun consumeSaved() = bus.saved(null)

    override fun onCleared() { stopPreview() }

    private companion object { const val KEY_AUTO_STARTED = "auto_started" }
}
