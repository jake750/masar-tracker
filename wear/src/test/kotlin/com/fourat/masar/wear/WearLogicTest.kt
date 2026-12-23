package com.fourat.masar.wear

import com.fourat.masar.core.model.HeartRateSample
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class WearLogicTest {
    @Test fun pace_roundsLikeThePhone() {
        // 317.6 s per kilometre: the phone says 5:18, the watch cut it to 5:17.
        assertThat(WearFormat.pace(1000 / 317.6, imperial = false, showsPace = true)).isEqualTo("5:18")
        assertThat(WearFormat.pace(1000 / 359.7, imperial = false, showsPace = true)).isEqualTo("6:00")
    }

    @Test fun aSlowStep_isNotAnHourLongPace() {
        assertThat(WearFormat.pace(0.31, imperial = true, showsPace = true)).isEqualTo("–:––")
    }

    @Test fun aBatchThatCouldNotBeSent_goesFirstNextTime() {
        val queue = HeartRateQueue(limit = 4)
        listOf(1L, 2L, 3L).forEach { queue.add(HeartRateSample(it, 120)) }
        val batch = queue.take()
        assertThat(queue.take()).isEmpty()
        queue.add(HeartRateSample(4, 121))
        queue.add(HeartRateSample(5, 122))
        queue.giveBack(batch)
        assertThat(queue.take().map { it.timeMs }).containsExactly(2L, 3L, 4L, 5L).inOrder()
    }
}
