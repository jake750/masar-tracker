package com.fourat.masar.feature.record

import android.Manifest
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.fourat.masar.core.data.session.LiveSessionBus
import com.fourat.masar.core.model.LiveSession
import com.fourat.masar.core.model.SessionStatus
import com.fourat.masar.core.model.Sport
import com.fourat.masar.feature.record.service.Command
import com.fourat.masar.feature.record.service.TrackingController
import com.fourat.masar.feature.record.service.TrackingService
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** What the screens, the notification and the watch can ask of the recorder. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TrackingControllerTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val bus = LiveSessionBus()
    private val controller = TrackingController(app, bus)

    private fun commandsFrom(block: () -> Unit): List<Command> = runBlocking {
        val seen = mutableListOf<Command>()
        val job = launch(Dispatchers.Unconfined) { controller.commands.collect { seen += it } }
        block()
        job.cancel()
        seen
    }

    @Test fun pause_worksWhileWaitingForGps() {
        bus.publish(LiveSession(status = SessionStatus.ACQUIRING))
        assertThat(commandsFrom { controller.pause() }).containsExactly(Command.Pause)
    }

    @Test fun pause_isNotSentWhenThereIsNothingToPause() {
        for (status in listOf(SessionStatus.IDLE, SessionStatus.PAUSED, SessionStatus.FINISHED)) {
            bus.publish(LiveSession(status = status))
            assertThat(commandsFrom { controller.pause() }).isEmpty()
        }
    }

    @Test fun startWithoutLocationPermission_reportsItInsteadOfStartingAServiceThatMustCrash() {
        // Android kills an app whose foreground service stops before it could show its notification.
        controller.start(Sport.RUN)
        assertThat(shadowOf(app).nextStartedService).isNull()
        assertThat(controller.lastStartError).isInstanceOf(SecurityException::class.java)
    }

    @Test fun startWithLocationPermission_startsTheService() {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        controller.start(Sport.RIDE)
        val intent = shadowOf(app).nextStartedService
        assertThat(intent.action).isEqualTo(TrackingService.ACTION_START)
        assertThat(intent.getStringExtra(TrackingService.EXTRA_SPORT)).isEqualTo("RIDE")
        assertThat(controller.lastStartError).isNull()
    }
}
