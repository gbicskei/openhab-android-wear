package org.openhab.habdroid.wear.data.api

import java.net.InetAddress
import java.net.Socket
import javax.net.SocketFactory

/**
 * Socket factory that enables TCP keep-alive on all created sockets.
 *
 * This is critical for SSE connections through HTTP proxies (e.g., myopenhab.org cloud relay).
 * Without TCP keep-alive, the proxy's idle timer can close the connection between server
 * heartbeats (every ~10s), causing spurious SSE disconnections.
 *
 * TCP keep-alive sends periodic probes at the OS level, preventing the proxy from
 * considering the connection idle.
 */
class KeepAliveSocketFactory : SocketFactory() {

    private val delegate = getDefault()

    override fun createSocket(): Socket {
        return delegate.createSocket().apply { keepAlive = true }
    }

    override fun createSocket(host: String, port: Int): Socket {
        return delegate.createSocket(host, port).apply { keepAlive = true }
    }

    override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket {
        return delegate.createSocket(host, port, localHost, localPort).apply { keepAlive = true }
    }

    override fun createSocket(host: InetAddress, port: Int): Socket {
        return delegate.createSocket(host, port).apply { keepAlive = true }
    }

    override fun createSocket(address: InetAddress, port: Int, localAddress: InetAddress, localPort: Int): Socket {
        return delegate.createSocket(address, port, localAddress, localPort).apply { keepAlive = true }
    }
}
