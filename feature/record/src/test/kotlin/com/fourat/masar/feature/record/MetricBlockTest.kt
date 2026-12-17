package com.fourat.masar.feature.record

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import com.fourat.masar.core.designsystem.component.MetricBlock
import com.fourat.masar.core.designsystem.format.Spoken
import com.fourat.masar.core.designsystem.theme.MasarTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

/** Review fix 17: a metric reads as one sentence with its label, and times read in words. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MetricBlockTest {
    @get:Rule val compose = createComposeRule()

    @Test fun spokenDuration_usesWords() {
        assertThat(Spoken.duration(754_000, Locale.US)).contains("12 minutes")
        assertThat(Spoken.duration(754_000, Locale.US)).contains("34 seconds")
        assertThat(Spoken.duration(3_754_000, Locale.US)).contains("1 hour")
    }

    @Test fun rollingMetric_isOneNodeWithLabelValueAndUnit() {
        compose.setContent {
            MasarTheme { MetricBlock("Moving time", "12:34", null, rolling = true, valueDescription = Spoken.duration(754_000, Locale.US)) }
        }
        // Merged: TalkBack reads the label and the spoken value together, not "12", ":", "34".
        val merged = compose.onAllNodes(hasText("Moving time") and hasContentDescription("12 minutes", substring = true)).fetchSemanticsNodes()
        assertThat(merged).hasSize(1)
    }

    @Test fun plainMetric_defaultsToItsVisibleText() {
        compose.setContent { MasarTheme { MetricBlock("Distance", "5.05", "km") } }
        assertThat(compose.onAllNodes(hasText("Distance") and hasContentDescription("5.05")).fetchSemanticsNodes()).hasSize(1)
    }
}
