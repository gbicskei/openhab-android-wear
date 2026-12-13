package org.openhab.habdroid.wear.data.api

import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Whether [failure] suggests the device moved to another network (Wi-Fi to mobile, home to away),
 * so the local/cloud server choice should be probed again. Name resolution failures, unreachable
 * hosts, refused or timed-out connects qualify. An aborted socket ("Software caused connection
 * abort", a platform-blocked process) or a server-side close does not: the network is the same.
 * The SSE client has no read timeout, so a socket timeout always comes from connecting.
 */
internal fun failureSuggestsNetworkChange(failure: Throwable?): Boolean {
    var t = failure
    var depth = 0
    while (t != null && depth < 5) {
        if (t is UnknownHostException || t is NoRouteToHostException ||
            t is ConnectException || t is SocketTimeoutException
        ) return true
        t = t.cause
        depth++
    }
    return false
}

/**
 * Whether to re-race the local and cloud server before connecting. True at the start of a live
 * connection (new live window, resume, network change) and after a failure that suggests a
 * network change; false for event timeouts and for reconnects after long sessions.
 */
internal fun shouldResetServerSelector(connectionStart: Boolean, lastFailure: Throwable?): Boolean =
    connectionStart || failureSuggestsNetworkChange(lastFailure)
