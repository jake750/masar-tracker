package com.fourat.masar.feature.record

import com.fourat.masar.core.model.LiveSession
import com.fourat.masar.core.model.SessionStatus
import com.fourat.masar.feature.record.ui.LONG_SEARCH_MS
import com.fourat.masar.feature.record.ui.LocateState
import com.fourat.masar.feature.record.ui.SignalHint
import com.fourat.masar.feature.record.ui.liveHint
import com.fourat.masar.feature.record.ui.locateState
import com.fourat.masar.feature.record.ui.startHint
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** What the start and recording screens say while there is no position. */
class StartWithoutSignalTest {
    @Test
    fun locateButton_namesTheFirstThingInTheWay() {
        assertThat(locateState(permission = false, locationOn = false, ready = false)).isEqualTo(LocateState.NO_PERMISSION)
        assertThat(locateState(permission = true, locationOn = false, ready = false)).isEqualTo(LocateState.LOCATION_OFF)
        assertThat(locateState(permission = true, locationOn = true, ready = false)).isEqualTo(LocateState.SEARCHING)
        assertThat(locateState(permission = true, locationOn = true, ready = true)).isEqualTo(LocateState.READY)
    }

    @Test
    fun beforeTheStart_searchingNeverSoundsLikeWaitingIsNeeded() {
        assertThat(startHint(ready = false, accuracy = null, searchedMs = 0)).isEqualTo(SignalHint.START_NOW)
        assertThat(startHint(ready = false, accuracy = null, searchedMs = LONG_SEARCH_MS)).isEqualTo(SignalHint.COLD_START)
        assertThat(startHint(ready = false, accuracy = 120f, searchedMs = LONG_SEARCH_MS)).isEqualTo(SignalHint.WEAK)
        assertThat(startHint(ready = true, accuracy = 6f, searchedMs = LONG_SEARCH_MS)).isEqualTo(SignalHint.READY)
    }

    @Test
    fun recording_saysWhyDistanceStandsStill() {
        val waiting = LiveSession(status = SessionStatus.ACQUIRING, movingTimeMs = 5_000)
        assertThat(liveHint(waiting, locationOn = true)).isEqualTo(SignalHint.TIME_RUNS)
        assertThat(liveHint(waiting.copy(movingTimeMs = LONG_SEARCH_MS), locationOn = true)).isEqualTo(SignalHint.COLD_START)
        assertThat(liveHint(waiting.copy(movingTimeMs = LONG_SEARCH_MS, gpsAccuracy = 90f), locationOn = true)).isEqualTo(SignalHint.WEAK)
        assertThat(liveHint(waiting, locationOn = false)).isEqualTo(SignalHint.LOCATION_OFF)

        val running = LiveSession(status = SessionStatus.RECORDING, gpsAccuracy = 6f)
        assertThat(liveHint(running, locationOn = true)).isNull()
        assertThat(liveHint(running.copy(gpsAccuracy = null), locationOn = true)).isEqualTo(SignalHint.LOST)
        assertThat(liveHint(running.copy(gpsAccuracy = null), locationOn = false)).isEqualTo(SignalHint.LOCATION_OFF)
        // Paused by the user: nothing is measured, so there is nothing to explain.
        assertThat(liveHint(running.copy(status = SessionStatus.PAUSED, gpsAccuracy = null), locationOn = false)).isNull()
    }
}
