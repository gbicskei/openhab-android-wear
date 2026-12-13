package org.openhab.habdroid.wear.data.api

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Busy state of the openHAB communication: busy while at least one request runs, and for at least
 * [minBusyMs] after the first request of a burst started, so a fast request still shows up.
 */
internal class BusyWindow(private val minBusyMs: Long) {
    private var inFlight = 0
    private var busyStart = 0L
    private var busyUntil = 0L

    @Synchronized
    fun begin(now: Long) {
        if (inFlight == 0 && now >= busyUntil) busyStart = now
        inFlight++
    }

    @Synchronized
    fun end(now: Long) {
        if (inFlight == 0) return // unbalanced end: nothing was running
        inFlight--
        if (inFlight == 0) busyUntil = maxOf(now, busyStart + minBusyMs)
    }

    @Synchronized
    fun isBusy(now: Long): Boolean = inFlight > 0 || now < busyUntil

    /** When the busy state ends if nothing new starts; meaningful only when nothing is in flight. */
    @Synchronized
    fun idleAt(): Long = busyUntil
}

/**
 * Tracks whether the watch is talking to the openHAB server right now (command, state refresh,
 * config load, SSE connect). The tile shows it as a blinking status dot.
 */
@Singleton
class ServerActivityTracker @Inject constructor() {
    companion object {
        /** Minimum visible busy time; a tile update alone takes a few hundred ms. */
        internal const val MIN_BUSY_MS = 1_000L
    }

    private val window = BusyWindow(MIN_BUSY_MS)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()
    private var idleJob: Job? = null

    fun begin() {
        window.begin(System.currentTimeMillis())
        publish()
    }

    fun end() {
        window.end(System.currentTimeMillis())
        publish()
    }

    suspend fun <T> track(block: suspend () -> T): T {
        begin()
        try {
            return block()
        } finally {
            end()
        }
    }

    @Synchronized
    private fun publish() {
        val now = System.currentTimeMillis()
        val busyNow = window.isBusy(now)
        _busy.value = busyNow
        idleJob?.cancel()
        if (busyNow) {
            val wait = window.idleAt() - now
            if (wait > 0) {
                idleJob = scope.launch {
                    delay(wait)
                    publish()
                }
            }
        }
    }
}

/** Counts every request of the openHAB API client as server communication. */
class ServerActivityInterceptor(private val tracker: ServerActivityTracker) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        tracker.begin()
        try {
            return chain.proceed(chain.request())
        } finally {
            tracker.end()
        }
    }
}
