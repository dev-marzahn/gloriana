package dev.marzahn.gloriana.logic.images

import dev.marzahn.gloriana.logic.network.AddressCheck
import dev.marzahn.gloriana.logic.network.CheckedSockets
import dev.marzahn.gloriana.logic.network.httpEngine
import dev.marzahn.gloriana.logic.network.isPrivate
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import okhttp3.Dns
import okhttp3.Interceptor
import okhttp3.Response
import org.koin.core.module.Module
import org.koin.dsl.module
import java.net.InetAddress
import java.net.Proxy
import java.net.ProxySelector
import kotlin.time.Duration.Companion.seconds

internal actual val imageHttpModule: Module = module {
  single { RemoteImages(publicImageClient(), get<ImageLoading>().allowed) }
  single { ImageFetcher(get()) }
}

private val ImageRequestTimeout = 30.seconds

internal fun publicImageClient(
  resolver: Dns = Dns.SYSTEM,
  proxySelector: () -> ProxySelector? = ProxySelector::getDefault,
): HttpClient = HttpClient(
  httpEngine(resolver) {
    proxy(Proxy.NO_PROXY)
    followSslRedirects(false)
    socketFactory(CheckedSockets(PublicAddressesOnly))
    addInterceptor(HttpsOnly)
    addInterceptor(NotBehindASystemProxy(proxySelector))
    addNetworkInterceptor(HttpsOnly)
    addNetworkInterceptor(NotBehindASystemProxy(proxySelector))
  },
) {
  install(HttpTimeout) { requestTimeoutMillis = ImageRequestTimeout.inWholeMilliseconds }
}

private object PublicAddressesOnly : AddressCheck {
  override fun refuseUnless(address: InetAddress) {
    if (address.isPrivate() || address.isAnyLocalAddress || address.isMulticastAddress) {
      throw ImageHostRefused(ImageRefusalReason.PrivateAddress)
    }
  }
}

private object HttpsOnly : Interceptor {
  override fun intercept(chain: Interceptor.Chain): Response {
    if (!chain.request().url.isHttps) throw ImageHostRefused(ImageRefusalReason.NotHttps)
    return chain.proceed(chain.request())
  }
}

private class NotBehindASystemProxy(private val selector: () -> ProxySelector?) : Interceptor {
  override fun intercept(chain: Interceptor.Chain): Response {
    val proxies = selector()?.select(chain.request().url.toUri()).orEmpty()
    if (proxies.any { it.type() != Proxy.Type.DIRECT }) throw ImageHostRefused(ImageRefusalReason.SystemProxy)
    return chain.proceed(chain.request())
  }
}
