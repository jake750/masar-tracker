package com.fourat.masar.core.tracking

import com.fourat.masar.core.model.SessionStatus
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Review fix 2 + 4: what happens to a checkpoint found at start-up. */
class RestorePolicyTest {
    private val now = 1_000_000_000L
    private val minute = 60_000L

    @Test fun `a session interrupted half an hour ago continues`() {
        assertThat(RestorePolicy.shouldResume(SessionStatus.RECORDING, now - 30 * minute, now)).isTrue()
        assertThat(RestorePolicy.shouldResume(SessionStatus.PAUSED, now - 30 * minute, now)).isTrue()
    }

    @Test fun `a session silent for three hours is saved, not resumed`() {
        assertThat(RestorePolicy.shouldResume(SessionStatus.RECORDING, now - 180 * minute, now)).isFalse()
    }

    @Test fun `a finished checkpoint is never resumed`() {
        // The old race: a tick wrote FINISHED back after the save transaction had cleared it.
        assertThat(RestorePolicy.shouldResume(SessionStatus.FINISHED, now - minute, now)).isFalse()
    }

    @Test fun `a checkpoint from the future (clock moved back) is not trusted`() {
        assertThat(RestorePolicy.shouldResume(SessionStatus.RECORDING, now + 10 * minute, now)).isFalse()
    }

    @Test fun `a small clock correction does not end a session`() {
        assertThat(RestorePolicy.shouldResume(SessionStatus.RECORDING, now + 5_000, now)).isTrue()
    }

    @Test fun `only sessions with a real track are kept`() {
        assertThat(RestorePolicy.worthKeeping(pointCount = 1, distanceMeters = 500.0)).isFalse()
        assertThat(RestorePolicy.worthKeeping(pointCount = 40, distanceMeters = 60.0)).isFalse()
        assertThat(RestorePolicy.worthKeeping(pointCount = 40, distanceMeters = 1_200.0)).isTrue()
    }
}
