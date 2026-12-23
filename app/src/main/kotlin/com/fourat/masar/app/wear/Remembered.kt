package com.fourat.masar.app.wear

import kotlinx.coroutines.CancellationException

/**
 * Remembers an answer for [ttlMs], so an expensive question is not asked again every second. A
 * question that fails counts as "no"; one that was cancelled was never answered and is asked again.
 */
internal class Remembered(private val ttlMs: Long, private val ask: suspend () -> Boolean) {
    private var askedAt: Long? = null
    var last = false
        private set

    suspend fun get(nowMs: Long): Boolean {
        if (askedAt.let { it == null || nowMs - it > ttlMs }) {
            last = try {
                ask()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            askedAt = nowMs
        }
        return last
    }
}
