package dev.marzahn.gloriana.logic.network

import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.SocketAddress
import javax.net.SocketFactory

internal fun interface AddressCheck {
  fun refuseUnless(address: InetAddress)
}

internal class CheckedSockets(private val check: AddressCheck) : SocketFactory() {
  override fun createSocket(): Socket = CheckedSocket(check)

  override fun createSocket(host: String, port: Int): Socket = connected(InetSocketAddress(host, port))

  override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket =
    connected(InetSocketAddress(host, port), InetSocketAddress(localHost, localPort))

  override fun createSocket(host: InetAddress, port: Int): Socket = connected(InetSocketAddress(host, port))

  override fun createSocket(address: InetAddress, port: Int, localAddress: InetAddress, localPort: Int): Socket =
    connected(InetSocketAddress(address, port), InetSocketAddress(localAddress, localPort))

  private fun connected(remote: InetSocketAddress, local: InetSocketAddress? = null): Socket =
    createSocket().apply {
      local?.let(::bind)
      connect(remote)
    }
}

private class CheckedSocket(private val check: AddressCheck) : Socket(Proxy.NO_PROXY) {
  override fun connect(endpoint: SocketAddress, timeout: Int) {
    (endpoint as? InetSocketAddress)?.address?.let(check::refuseUnless)
    super.connect(endpoint, timeout)
  }
}
