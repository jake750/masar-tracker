package com.fourat.masar.wear

import com.fourat.masar.core.model.HeartRateSample

/**
 * Readings waiting to go to the phone. A batch that could not be sent goes back in front of the
 * newer ones, so a short gap in the connection leaves no hole in the average and the maximum.
 * After [limit] readings the oldest are dropped: a phone that far behind has moved on.
 */
internal class HeartRateQueue(private val limit: Int = 120) {
    private val waiting = ArrayDeque<HeartRateSample>()

    @Synchronized fun add(sample: HeartRateSample) {
        waiting += sample
        trim()
    }

    @Synchronized fun take(): List<HeartRateSample> = waiting.toList().also { waiting.clear() }

    @Synchronized fun giveBack(batch: List<HeartRateSample>) {
        waiting.addAll(0, batch)
        trim()
    }

    private fun trim() { while (waiting.size > limit) waiting.removeFirst() }
}
