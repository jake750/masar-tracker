package com.fourat.masar.feature.record

import android.Manifest
import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.fourat.masar.core.designsystem.theme.MasarTheme
import com.fourat.masar.feature.record.permission.PermissionFlow
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The permission flow asks one thing at a time, location first, and says why. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PermissionFlowTest {
    @get:Rule val compose = createComposeRule()
    private val app: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun asksForLocationFirst_withAReason() {
        compose.setContent { MasarTheme { PermissionFlow(onComplete = {}) } }
        compose.onNodeWithText("Your route needs your location").assertIsDisplayed()
        compose.onNodeWithText("Allow").assertIsDisplayed()
        // Location is required: there is no way to skip it.
        assertThat(compose.onAllNodes(androidx.compose.ui.test.hasText("Not now")).fetchSemanticsNodes()).isEmpty()
    }

    @Test
    fun withLocationGranted_movesOnToNotifications() {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        compose.setContent { MasarTheme { PermissionFlow(onComplete = {}) } }
        compose.onNodeWithText("Live stats on your lock screen").assertIsDisplayed()
        compose.onNodeWithText("Not now").assertIsDisplayed()
    }

    @Test
    fun approximateLocationOnly_explainsWhyPreciseIsNeeded() {
        // Review fix 23: Android 12+ lets people pick "Approximate"; say why that is not enough.
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        compose.setContent { MasarTheme { PermissionFlow(onComplete = {}) } }
        compose.onNodeWithText("Turn on precise location").assertIsDisplayed()
    }

    @Test
    fun everythingGranted_completesWithoutShowingACard() {
        shadowOf(app).grantPermissions(
            Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.ACTIVITY_RECOGNITION,
        )
        var done = false
        compose.setContent { MasarTheme { PermissionFlow(onComplete = { done = true }, includeOptional = false) } }
        compose.waitForIdle()
        assertThat(done).isTrue()
    }
}
