package dev.marzahn.gloriana.logic.connection.api

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import okhttp3.Dns
import org.koin.core.module.Module
import org.koin.dsl.bind
import org.koin.dsl.module
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.SocketAddress
import javax.net.SocketFactory

internal actual val modelHttpModule: Module = module {
  single<Dns> { Dns.SYSTEM }
  single { OkHttpModelClients(get(), get()) } bind ModelHttpClients::class
}

internal class OkHttpModelClients(localNetwork: LocalNetworkAccess, resolver: Dns) : ModelHttpClients {
  private val names = LocalNamesChecked(localNetwork, resolver)
  private val secure = modelHttpClient(
    OkHttp.create {
      config {
        socketFactory(LocalNetworkCheckedSockets(localNetwork))
        dns(names)
      }
    },
  )
  private val plain = modelHttpClient(
    OkHttp.create {
      config {
        proxy(Proxy.NO_PROXY)
        socketFactory(LocalNetworkCheckedSockets(localNetwork))
        dns(PrivateAddressesOnly(names))
        addInterceptor(PrivateAddressLiteralsOnly)
      }
    },
  )

  override fun forUrl(url: Url): HttpClient = if (url.protocol == URLProtocol.HTTP) plain else secure
}

internal class LocalNetworkCheckedSockets(private val localNetwork: LocalNetworkAccess) : SocketFactory() {
  override fun createSocket(): Socket = CheckedSocket(localNetwork)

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

private class CheckedSocket(private val localNetwork: LocalNetworkAccess) : Socket(Proxy.NO_PROXY) {
  override fun connect(endpoint: SocketAddress, timeout: Int) {
    val address = (endpoint as? InetSocketAddress)?.address
    if (address != null && address.needsLocalNetwork() && !localNetwork.granted()) throw LocalNetworkRefused()
    super.connect(endpoint, timeout)
  }
}
