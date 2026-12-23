package dev.marzahn.gloriana.logic.connection.api

import dev.marzahn.gloriana.logic.network.httpEngine
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import okhttp3.Dns
import okhttp3.Interceptor
import org.koin.core.module.Module
import org.koin.dsl.bind
import org.koin.dsl.module
import java.net.Proxy

internal actual val modelHttpModule: Module = module {
  single<Dns> { Dns.SYSTEM }
  single { OkHttpModelClients(get(), get()) } bind ModelHttpClients::class
}

internal class OkHttpModelClients(localNetwork: LocalNetworkAccess, resolver: Dns) : ModelHttpClients {
  private val secure = modelHttpClient(
    httpEngine(LocalNamesChecked(localNetwork, resolver)) {
      socketFactory(localNetworkCheckedSockets(localNetwork))
    },
  )
  private val plain = modelHttpClient(privateHostsEngine(localNetwork, resolver))

  override fun forUrl(url: Url): HttpClient = if (url.protocol == URLProtocol.HTTP) plain else secure
}

internal fun privateHostsEngine(
  localNetwork: LocalNetworkAccess,
  resolver: Dns,
  vararg interceptors: Interceptor,
): HttpClientEngine = httpEngine(PrivateAddressesOnly(LocalNamesChecked(localNetwork, resolver))) {
  proxy(Proxy.NO_PROXY)
  socketFactory(localNetworkCheckedSockets(localNetwork))
  addInterceptor(PrivateAddressLiteralsOnly)
  interceptors.forEach(::addInterceptor)
}
