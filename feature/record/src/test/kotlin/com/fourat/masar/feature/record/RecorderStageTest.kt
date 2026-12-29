package com.fourat.masar.feature.record

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import com.fourat.masar.core.data.session.SavedSession
import com.fourat.masar.core.designsystem.format.Formatters
import com.fourat.masar.core.designsystem.theme.MasarTheme
import com.fourat.masar.core.model.LiveSession
import com.fourat.masar.core.model.SessionStatus
import com.fourat.masar.core.model.UnitSystem
import com.fourat.masar.feature.record.ui.RecorderStage
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The numbers of a finished activity stay until its own screen has opened, and the next one starts from zero. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RecorderStageTest {
    @get:Rule val compose = createComposeRule()

    private var live by mutableStateOf(LiveSession())
    private var saved by mutableStateOf<SavedSession?>(null)
    private val opened = mutableListOf<Long>()

    private fun open(session: LiveSession) {
        live = session
        compose.setContent {
            MasarTheme {
                RecorderStage(
                    live, saved,
                    // As the screen does: read once, then cleared.
                    onSaved = { opened += it.workoutId; saved = null },
                    preStart = { Text(START) },
                    recording = { Column { Text(Formatters.distance(it.distanceMeters, UnitSystem.METRIC)); Text(Formatters.duration(it.movingTimeMs)) } },
                )
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
    }

    private fun seen(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    /** Looks at every frame: the zeros were there for only a few of them. */
    private fun eachFrame(check: () -> Unit) = repeat(60) {
        compose.waitForIdle() // hands over what the test has just changed; the clock stands still
        compose.mainClock.advanceTimeByFrame()
        check()
    }

    @Test fun finishing_keepsTheFinalNumbersAndNeverShowsTheStartScreen() {
        open(PAUSED)
        // What the recording service does at the end, in this order.
        saved = SavedSession(7, emptyList())
        live = LiveSession(status = SessionStatus.FINISHED)
        live = LiveSession()
        eachFrame {
            compose.onNodeWithText("1.51").assertExists()
            compose.onNodeWithText("7:22").assertExists()
            assertThat(seen("0.00")).isFalse()
            assertThat(seen(START)).isFalse()
        }
        assertThat(opened).containsExactly(7L)
    }

    @Test fun discarding_bringsTheStartScreenBackWithoutZeros() {
        open(PAUSED)
        live = LiveSession()
        eachFrame { assertThat(seen("0.00")).isFalse() }
        assertThat(seen(START)).isTrue()
        assertThat(seen("1.51")).isFalse()
        assertThat(opened).isEmpty()
    }

    @Test fun theNextStart_beginsFromZero() {
        open(PAUSED)
        live = LiveSession()
        eachFrame {}
        assertThat(seen(START)).isTrue()
        live = LiveSession(status = SessionStatus.ACQUIRING)
        eachFrame { assertThat(seen("1.51")).isFalse() }
        assertThat(seen("0.00")).isTrue()
        assertThat(seen(START)).isFalse()
    }

    private companion object {
        const val START = "start screen"
        val PAUSED = LiveSession(status = SessionStatus.PAUSED, distanceMeters = 1_510.0, movingTimeMs = 442_000)
    }
}
