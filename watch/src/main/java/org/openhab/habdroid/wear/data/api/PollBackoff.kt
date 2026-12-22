package org.openhab.habdroid.wear.data.api

/** Delay between polling attempts while SSE is unavailable: 15s, 30s, then 60s. */
object PollBackoff {
    private val DELAYS_MS = longArrayOf(15_000L, 30_000L, 60_000L)

    /** Delay after poll attempt number [attempt] (0-based) failed. */
    fun delayMillis(attempt: Int): Long = DELAYS_MS[attempt.coerceIn(0, DELAYS_MS.lastIndex)]
}
