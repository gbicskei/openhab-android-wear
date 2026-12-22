package org.openhab.habdroid.wear.data.icon

/** Backoff schedule for re-rendering a tile whose icons failed to load. */
object IconRetryPolicy {
    /** Delays before retry 1, 2 and 3 within one tile visit. */
    private val DELAYS_MS = longArrayOf(5_000L, 30_000L, 120_000L)

    /** Delay before retry number [attempt] (0-based), or null when retries are exhausted. */
    fun delayMillis(attempt: Int): Long? = DELAYS_MS.getOrNull(attempt)
}

/**
 * Remembers icon fetch failures so retries don't hit the network again.
 * A 404 is permanent until [clear]; any other failure is cached for [TRANSIENT_TTL_MS].
 */
class IconNegativeCache(private val clock: () -> Long = System::currentTimeMillis) {
    companion object {
        const val TRANSIENT_TTL_MS = 2 * 60_000L
        private const val PERMANENT = Long.MAX_VALUE
    }

    private val expiry = HashMap<String, Long>()

    @Synchronized
    fun isBlocked(key: String): Boolean {
        val until = expiry[key] ?: return false
        if (until != PERMANENT && clock() >= until) {
            expiry.remove(key)
            return false
        }
        return true
    }

    /** Record a failure. [httpCode] is the response code, or null for network errors. */
    @Synchronized
    fun recordFailure(key: String, httpCode: Int?) {
        expiry[key] = if (httpCode == 404) PERMANENT else clock() + TRANSIENT_TTL_MS
    }

    @Synchronized
    fun clear() = expiry.clear()
}
