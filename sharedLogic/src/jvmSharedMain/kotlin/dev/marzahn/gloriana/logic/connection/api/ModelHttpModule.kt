package dev.marzahn.gloriana.logic.connection.api

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.engine.okhttp.OkHttpConfig
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import okhttp3.Dns
import org.koin.core.module.Module
import org.koin.dsl.bind
import org.koin.dsl.module
import java.net.Proxy

internal actual val modelHttpModule: Module = module {
  single<Dns> { Dns.SYSTEM }
  single { OkHttpModelClients(get(), get()) } bind ModelHttpClients::class
}

internal class OkHttpModelClients(localNetwork: LocalNetworkAccess, resolver: Dns) : ModelHttpClients {
  private val names = LocalNamesChecked(localNetwork, resolver)
  private val secure = modelHttpClient(
    OkHttp.create {
      config {
        socketFactory(localNetworkCheckedSockets(localNetwork))
        dns(names)
      }
    },
  )
  private val plain = modelHttpClient(OkHttp.create { allowOnlyPrivateHosts(localNetwork, names) })

  override fun forUrl(url: Url): HttpClient = if (url.protocol == URLProtocol.HTTP) plain else secure
}

internal fun OkHttpConfig.allowOnlyPrivateHosts(localNetwork: LocalNetworkAccess, names: LocalNamesChecked) = config {
  proxy(Proxy.NO_PROXY)
  socketFactory(localNetworkCheckedSockets(localNetwork))
  dns(PrivateAddressesOnly(names))
  addInterceptor(PrivateAddressLiteralsOnly)
}
