package org.openhab.habdroid.wear.phone.ui.setup

import java.net.URI

/** One-line hint shown on the Connection screen for single-URL setups (H28). */
const val LOCAL_SERVER_TIP = "Tip: allow the watch to use your local server for faster access at home."

/**
 * True when the Main Server URL points at a public hostname and the watch isn't allowed to use a
 * local (Config) server, so at home it reaches the server through the internet (slow, or failing
 * without NAT loopback). A local/private host, an unparseable URL or a blank URL gives no tip.
 */
fun shouldShowLocalServerTip(mainServerUrl: String, watchUseLocalServer: Boolean): Boolean {
    if (watchUseLocalServer) return false
    val host = hostOf(mainServerUrl) ?: return false
    return isPublicHost(host)
}

private fun hostOf(url: String): String? {
    val trimmed = url.trim()
    if (trimmed.isEmpty()) return null
    val withScheme = if ("://" in trimmed) trimmed else "https://$trimmed"
    return try {
        URI(withScheme).host?.lowercase()?.trim('[', ']')?.takeIf { it.isNotEmpty() }
    } catch (e: Exception) {
        null
    }
}

private fun isPublicHost(host: String): Boolean {
    if (host == "localhost" || host.contains(':')) return false // IPv6 literals are treated as local
    if (host.endsWith(".local") || host.endsWith(".lan") || host.endsWith(".home") ||
        host.endsWith(".internal") || host.endsWith(".localdomain")
    ) return false
    val octets = host.split('.')
    if (octets.size == 4 && octets.all { it.toIntOrNull() in 0..255 }) {
        val (a, b) = octets[0].toInt() to octets[1].toInt()
        val private = a == 10 || a == 127 || (a == 169 && b == 254) ||
            (a == 192 && b == 168) || (a == 172 && b in 16..31)
        return !private
    }
    return '.' in host // single-label names (e.g. "openhab") resolve locally
}
