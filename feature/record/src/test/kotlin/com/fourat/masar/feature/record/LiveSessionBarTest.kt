package com.fourat.masar.feature.record

import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.fourat.masar.core.designsystem.theme.MasarTheme
import com.fourat.masar.core.model.LiveSession
import com.fourat.masar.core.model.SessionStatus
import com.fourat.masar.core.model.Sport
import com.fourat.masar.core.model.UnitSystem
import com.fourat.masar.feature.record.ui.LiveSessionBar
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Review fix 21: the bar on other screens says the state in words and opens the recorder. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LiveSessionBarTest {
    @get:Rule val compose = createComposeRule()

    private fun show(status: SessionStatus, onClick: () -> Unit = {}) = compose.setContent {
        MasarTheme {
            LiveSessionBar(LiveSession(status = status, sport = Sport.RUN, distanceMeters = 2_500.0, movingTimeMs = 754_000), UnitSystem.METRIC, onClick)
        }
    }

    @Test fun pausedSession_saysPaused() {
        show(SessionStatus.PAUSED)
        compose.onNodeWithText("Paused", useUnmergedTree = true).assertExists()
    }

    @Test fun recordingSession_showsNoPausedLabel() {
        show(SessionStatus.RECORDING)
        assertThat(compose.onAllNodes(androidx.compose.ui.test.hasText("Paused"), useUnmergedTree = true).fetchSemanticsNodes()).isEmpty()
    }

    @Test fun tappingTheBar_opensTheRecorder() {
        var opened = false
        show(SessionStatus.RECORDING) { opened = true }
        compose.onNodeWithContentDescription("Activity in progress, open recorder", substring = true).assertHasClickAction().performClick()
        assertThat(opened).isTrue()
    }
}
