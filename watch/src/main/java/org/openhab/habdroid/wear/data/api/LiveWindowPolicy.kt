package org.openhab.habdroid.wear.data.api

/** Why the tile's live updates (SSE/polling) were stopped by a safety rule. */
enum class LiveStopReason { SCREEN_OFF, IDLE, MAX_SESSION }

/**
 * Safety rules that bound the tile's live updates, independent of whether the platform
 * delivers tile leave events. Pure so it can be tested with plain timestamps.
 */
object LiveWindowPolicy {
    /** No tile request or interaction for this long ends the session. */
    const val IDLE_TIMEOUT_MS = 60_000L

    /** Hard upper bound for one session; the next tile enter starts a new one. */
    const val MAX_SESSION_MS = 10 * 60_000L

    fun stopReason(
        now: Long,
        sessionStart: Long,
        lastActivity: Long,
        screenInteractive: Boolean
    ): LiveStopReason? = when {
        !screenInteractive -> LiveStopReason.SCREEN_OFF
        now - sessionStart >= MAX_SESSION_MS -> LiveStopReason.MAX_SESSION
        now - lastActivity >= IDLE_TIMEOUT_MS -> LiveStopReason.IDLE
        else -> null
    }
}
