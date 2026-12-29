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
import com.fourat.masar.core.tracking.KalmanLocationFilter
import com.fourat.masar.core.tracking.RouteSimulator
import com.fourat.masar.core.tracking.SamplingRequest
import com.fourat.masar.core.tracking.trackRuns
import com.fourat.masar.feature.record.location.GpsLocationSource
import com.fourat.masar.feature.record.service.TrackingController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** [accuracy] is null while no fresh fix comes in; [location] stays at the last known place. */
data class GpsPreview(val accuracy: Float? = null, val location: LatLng? = null) {
    /** Good enough for distance to start with the first step. */
    val ready: Boolean get() = accuracy != null && accuracy <= KalmanLocationFilter.MAX_ACCURACY_M
}

/** The line so far. [runs] breaks it where it was not recorded (see [trackRuns]). */
data class LiveRoute(val points: List<LatLng> = emptyList(), val runs: List<Int> = emptyList())

@HiltViewModel
class RecordViewModel @Inject constructor(
    private val bus: LiveSessionBus,
    private val controller: TrackingController,
    private val settingsRepo: SettingsRepository,
    store: ActiveSessionStore,
    private val gps: GpsLocationSource,
    private val savedState: SavedStateHandle,
) : ViewModel() {
    val live: StateFlow<LiveSession> = bus.state
    val saved: StateFlow<SavedSession?> = bus.lastSaved
    val settings: StateFlow<UserSettings> = settingsRepo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, UserSettings())
    val route: StateFlow<LiveRoute> = store.observePoints()
        .map { pts ->
            val drawn = pts.zip(trackRuns(pts)).thin(1_500)
            LiveRoute(drawn.map { (p, _) -> LatLng(p.latitude, p.longitude) }, drawn.map { it.second })
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LiveRoute())

    private val _preview = MutableStateFlow(GpsPreview())
    val preview: StateFlow<GpsPreview> = _preview.asStateFlow()
    private var previewJob: Job? = null

    val demoStart: LatLng = RouteSimulator.DEMO_ROUTE.first()

    init { bus.forgetSaved() }

    /**
     * Starts the search for satellites as soon as the start screen opens, so most of a cold start
     * is over before the tap on Start. A signal that stops coming in is not shown as ready.
     */
    fun startPreview() {
        if (previewJob?.isActive == true) return
        previewJob = viewModelScope.launch {
            launch {
                val known = gps.lastKnown() ?: return@launch
                _preview.update { if (it.location == null) it.copy(location = known) else it }
            }
            gps.updates(SamplingRequest(2_000, 1_000, 0f, true)).collectLatest { fix ->
                _preview.value = GpsPreview(fix.accuracy, LatLng(fix.latitude, fix.longitude))
                delay(PREVIEW_STALE_MS)
                _preview.update { it.copy(accuracy = null) }
            }
        }
    }

    fun stopPreview() {
        previewJob?.cancel()
        previewJob = null
        _preview.update { it.copy(accuracy = null) }
    }

    fun setSport(sport: Sport) = viewModelScope.launch { settingsRepo.setLastSport(sport) }
    fun useRealGps() = viewModelScope.launch { settingsRepo.setSimulateGps(false) }
    fun toggleAutoPause() = viewModelScope.launch { settingsRepo.setAutoPause(!settings.value.autoPause) }

    /** Never waits for a fix, a map or the internet. The preview runs until the service listens itself. */
    fun start(sport: Sport) {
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

    private companion object {
        const val KEY_AUTO_STARTED = "auto_started"
        const val PREVIEW_STALE_MS = 10_000L
    }
}
