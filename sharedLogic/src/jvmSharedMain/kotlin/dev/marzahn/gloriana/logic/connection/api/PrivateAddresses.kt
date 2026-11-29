package dev.marzahn.gloriana.logic.connection.api

import dev.marzahn.gloriana.logic.network.CheckedSockets
import dev.marzahn.gloriana.logic.network.isPrivate
import dev.marzahn.gloriana.logic.network.needsLocalNetwork
import okhttp3.Dns
import okhttp3.Interceptor
import okhttp3.Response
import java.net.InetAddress
import javax.net.SocketFactory

internal fun localNetworkCheckedSockets(localNetwork: LocalNetworkAccess): SocketFactory = CheckedSockets { address ->
  if (address.needsLocalNetwork() && !localNetwork.granted()) throw LocalNetworkRefused()
}

internal class PrivateAddressesOnly(private val resolver: Dns) : Dns {
  override fun lookup(hostname: String): List<InetAddress> {
    val addresses = resolver.lookup(hostname)
    if (addresses.isEmpty() || !addresses.all(InetAddress::isPrivate)) throw PlainHttpRefused()
    return addresses
  }
}

internal class LocalNamesChecked(private val localNetwork: LocalNetworkAccess, private val resolver: Dns) : Dns {
  override fun lookup(hostname: String): List<InetAddress> {
    if (hostname.isLocalName() && !localNetwork.granted()) throw LocalNetworkRefused()
    return resolver.lookup(hostname)
  }
}

private fun String.isLocalName(): Boolean = lowercase().trimEnd('.').endsWith(".local")

internal object PrivateAddressLiteralsOnly : Interceptor {
  override fun intercept(chain: Interceptor.Chain): Response {
    val host = chain.request().url.host
    if (host.isAddressLiteral() && !InetAddress.getByName(host).isPrivate()) throw PlainHttpRefused()
    return chain.proceed(chain.request())
  }
}

private fun String.isAddressLiteral(): Boolean = contains(':') || all { it.isDigit() || it == '.' }
