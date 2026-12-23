package com.fourat.masar.core.designsystem

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.fourat.masar.core.designsystem.chart.AreaChart
import com.fourat.masar.core.designsystem.chart.BarChart
import com.fourat.masar.core.designsystem.chart.thin
import com.fourat.masar.core.designsystem.component.GoalRing
import com.fourat.masar.core.designsystem.component.HoldToConfirmButton
import com.fourat.masar.core.designsystem.component.SectionHeader
import com.fourat.masar.core.designsystem.component.SportSelector
import com.fourat.masar.core.designsystem.theme.MasarTheme
import com.fourat.masar.core.model.Sport
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DesignSystemTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun show(content: @Composable () -> Unit) = compose.setContent { MasarTheme { content() } }

    /** Really draws the window: a crash inside a chart's draw block only shows up here. */
    private fun draw() {
        compose.waitForIdle()
        val view = compose.activity.window.decorView
        compose.runOnIdle { view.draw(Canvas(Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888))) }
    }

    @Test fun barChart_survivesAValueWiderThanItself() {
        show { Box(Modifier.size(40.dp, 160.dp)) { BarChart(listOf(1.0), listOf("M"), MasarTheme.colors.distance, { "a very long value label" }, "chart", highlight = 0) } }
        draw()
    }

    @Test fun areaChart_survivesAValueWiderThanItself() {
        show {
            Box(Modifier.size(40.dp, 140.dp)) {
                AreaChart(listOf(0.0, 1.0, 2.0), listOf(1.0, 3.0, 2.0), MasarTheme.colors.pace, { "a long distance" }, { "a very long value label" }, "chart")
            }
        }
        compose.onNodeWithContentDescription("chart").performTouchInput { down(center); up() }
        draw()
        compose.onNodeWithContentDescription("chart").performTouchInput { down(center); moveBy(androidx.compose.ui.geometry.Offset(30f, 0f)); moveBy(androidx.compose.ui.geometry.Offset(10f, 0f)) }
        draw()
    }

    @Test fun holdButton_needsAFreshHoldEveryTime() {
        var confirmed = 0
        show { HoldToConfirmButton(Icons.Rounded.Stop, "Finish", { confirmed++ }) }
        val button = compose.onNodeWithContentDescription("Finish")
        button.performTouchInput { down(center); advanceEventTime(1_500) }
        compose.mainClock.advanceTimeBy(1_500)
        button.performTouchInput { up() }
        compose.waitForIdle()
        assertThat(confirmed).isEqualTo(1)
        button.performTouchInput { down(center); advanceEventTime(50); up() }
        compose.waitForIdle()
        assertThat(confirmed).isEqualTo(1)
    }

    @Test fun holdButton_callsTheCurrentAction() {
        var step by mutableStateOf("old")
        val calls = mutableListOf<String>()
        show { step.let { s -> HoldToConfirmButton(Icons.Rounded.Stop, "Finish", { calls += s }) } }
        val button = compose.onNodeWithContentDescription("Finish")
        // The gesture handler starts with the first touch and lives on, so touch it once before the change.
        button.performTouchInput { down(center); advanceEventTime(50); up() }
        compose.waitForIdle()
        step = "new"
        compose.waitForIdle()
        button.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(1_500)
        button.performTouchInput { up() }
        compose.waitForIdle()
        assertThat(calls).containsExactly("new")
    }

    @Test fun sportSelector_saysWhichSportIsSelected() {
        show { SportSelector(Sport.RIDE, {}) }
        compose.onNodeWithText("Ride").assertIsSelected()
    }

    @Test fun sectionHeader_isAHeading() {
        show { SectionHeader("Records") }
        assertThat(compose.onAllNodes(isHeading()).fetchSemanticsNodes()).hasSize(1)
    }

    @Test fun goalRing_tellsItsProgress() {
        show { GoalRing(0.4f, Modifier.size(100.dp)) }
        assertThat(compose.onAllNodes(hasProgressBarRangeInfo(ProgressBarRangeInfo(0.4f, 0f..1f))).fetchSemanticsNodes()).hasSize(1)
    }

    @Test fun thin_keepsBothEndsWithinTheLimit() {
        for (size in listOf(221, 500, 5_000)) {
            val thinned = List(size) { it }.thin(220)
            assertThat(thinned.first()).isEqualTo(0)
            assertThat(thinned.last()).isEqualTo(size - 1)
            assertThat(thinned.size).isAtMost(220)
            assertThat(thinned).isInStrictOrder()
        }
    }
}
