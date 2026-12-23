package com.fourat.masar.core.data.session

import com.fourat.masar.core.model.LiveSession
import com.fourat.masar.core.model.Sport
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** In-memory broadcast of the live session, written by the tracking service, read by UI, widget and watch sync. */
@Singleton
class LiveSessionBus @Inject constructor() {
    private val _state = MutableStateFlow(LiveSession())
    val state: StateFlow<LiveSession> = _state.asStateFlow()
    fun publish(session: LiveSession) { _state.value = session }

    /** Id of the workout the last session was saved as, for the summary screen. */
    private val _lastSaved = MutableStateFlow<SavedSession?>(null)
    val lastSaved: StateFlow<SavedSession?> = _lastSaved.asStateFlow()
    fun saved(s: SavedSession?) { _lastSaved.value = s }

    /**
     * For a recorder screen that opens with nothing running. An activity finished meanwhile from
     * the watch is already saved; its summary must not open in place of the start screen.
     */
    fun forgetSaved() { if (!_state.value.isActive) _lastSaved.value = null }
}

data class SavedSession(val workoutId: Long, val newRecords: List<com.fourat.masar.core.model.RecordKind>)

/** Commands into the recorder, implemented by the tracking service controller (feature:record). */
interface SessionCommands {
    fun start(sport: Sport)
    fun pause()
    fun resume()

    /** Ends and saves the session. */
    fun finish()

    /** Ends without saving. */
    fun discard()
    fun heartRate(bpm: Int, timeMs: Long)
}
