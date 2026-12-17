package com.fourat.masar.feature.record

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.fourat.masar.core.designsystem.theme.MasarTheme
import com.fourat.masar.feature.record.permission.LocationPrompt
import com.fourat.masar.feature.record.permission.PermissionFlow
import com.fourat.masar.feature.record.permission.locationPrompt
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
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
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
    fun choosingApproximate_asksForPreciseBeforeSendingToSettings() {
        // Found on the emulator: picking "Approximate" in the system dialog used to count as a
        // refusal, so the card said "Location is off" and sent people to settings.
        compose.setContent { MasarTheme { PermissionFlow(onComplete = {}) } }
        compose.onNodeWithText("Allow").performClick()
        answerLocationDialog(precise = false)

        compose.onNodeWithText("Turn on precise location").assertIsDisplayed()
        compose.onNodeWithText("Choose “Precise” in the next dialog.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Allow").assertIsDisplayed()
        assertThat(compose.onAllNodes(androidx.compose.ui.test.hasText("Location is off", substring = true)).fetchSemanticsNodes()).isEmpty()

        // Asked for precise and still approximate: now settings is the only way.
        compose.onNodeWithText("Allow").performClick()
        answerLocationDialog(precise = false)
        compose.onNodeWithText("Open settings").assertIsDisplayed()
        compose.onNodeWithText("Use precise location", substring = true).assertIsDisplayed()
    }

    @Test
    fun locationPrompt_onlyGoesToSettingsWhenAskingCannotHelp() {
        assertThat(locationPrompt(approximate = false, preciseAsked = false, permanentlyDenied = false)).isEqualTo(LocationPrompt.ASK)
        assertThat(locationPrompt(approximate = false, preciseAsked = false, permanentlyDenied = true)).isEqualTo(LocationPrompt.SETTINGS)
        // Approximate: Android may report "don't ask again" for precise, but the upgrade dialog still shows.
        assertThat(locationPrompt(approximate = true, preciseAsked = false, permanentlyDenied = true)).isEqualTo(LocationPrompt.ASK_PRECISE)
        assertThat(locationPrompt(approximate = true, preciseAsked = true, permanentlyDenied = true)).isEqualTo(LocationPrompt.PRECISE_IN_SETTINGS)
    }

    /** Answers the system location dialog: approximate grants coarse and refuses fine. */
    private fun answerLocationDialog(precise: Boolean) {
        val request = shadowOf(compose.activity).lastRequestedPermission
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (precise) shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        val results = request.requestedPermissions.map {
            if (it == Manifest.permission.ACCESS_FINE_LOCATION && !precise) PackageManager.PERMISSION_DENIED else PackageManager.PERMISSION_GRANTED
        }.toIntArray()
        @Suppress("DEPRECATION")
        compose.activity.onRequestPermissionsResult(request.requestCode, request.requestedPermissions, results)
        compose.waitForIdle()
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
