package com.fourat.masar.app.wear

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Test

class RememberedTest {
    @Test fun aReachableWatch_isFoundOnTheFirstQuestion() = runBlocking {
        val reachable = Remembered(30_000) { true }
        assertThat(reachable.get(nowMs = 5_000)).isTrue()
    }

    @Test fun anAnswer_isKeptForItsTimeThenAskedAgain() = runBlocking {
        var asked = 0
        val reachable = Remembered(30_000) { asked++; asked > 1 }
        assertThat(reachable.get(1_000)).isFalse()
        assertThat(reachable.get(31_000)).isFalse()
        assertThat(asked).isEqualTo(1)
        assertThat(reachable.get(31_001)).isTrue()
        assertThat(asked).isEqualTo(2)
    }

    @Test fun aQuestionCutOff_isNotAnAnswer() = runBlocking {
        var asked = 0
        val reachable = Remembered(30_000) { if (asked++ == 0) awaitCancellation() else true }
        val first = launch(start = CoroutineStart.UNDISPATCHED) { reachable.get(1_000) }
        first.cancelAndJoin()
        assertThat(reachable.get(1_500)).isTrue()
    }

    @Test fun aQuestionThatFails_countsAsNo() = runBlocking {
        val reachable = Remembered(30_000) { error("no Play services") }
        assertThat(reachable.get(1_000)).isFalse()
    }
}
