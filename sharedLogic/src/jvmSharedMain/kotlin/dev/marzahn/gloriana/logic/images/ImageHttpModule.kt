package dev.marzahn.gloriana.logic.images

import dev.marzahn.gloriana.logic.network.AddressCheck
import dev.marzahn.gloriana.logic.network.CheckedSockets
import dev.marzahn.gloriana.logic.network.isPrivate
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import okhttp3.Interceptor
import okhttp3.Response
import org.koin.core.module.Module
import org.koin.dsl.module
import java.io.IOException
import java.net.InetAddress
import java.net.Proxy
import java.net.ProxySelector
import kotlin.time.Duration.Companion.seconds

internal actual val imageHttpModule: Module = module {
  single { RemoteImages(publicImageClient(), get<ImageLoading>().allowed) }
}

internal class ImageHostRefused :
  IOException("An image host that is not public, not https or behind a system proxy was not reached")

private val ImageRequestTimeout = 30.seconds

internal fun publicImageClient(): HttpClient = HttpClient(
  OkHttp.create {
    config {
      proxy(Proxy.NO_PROXY)
      followSslRedirects(false)
      socketFactory(CheckedSockets(PublicAddressesOnly))
      addInterceptor(HttpsOnly)
      addInterceptor(NotBehindASystemProxy)
    }
  },
) {
  install(HttpTimeout) { requestTimeoutMillis = ImageRequestTimeout.inWholeMilliseconds }
}

private object PublicAddressesOnly : AddressCheck {
  override fun refuseUnless(address: InetAddress) {
    if (address.isPrivate() || address.isAnyLocalAddress || address.isMulticastAddress) throw ImageHostRefused()
  }
}

private object HttpsOnly : Interceptor {
  override fun intercept(chain: Interceptor.Chain): Response {
    if (!chain.request().url.isHttps) throw ImageHostRefused()
    return chain.proceed(chain.request())
  }
}

private object NotBehindASystemProxy : Interceptor {
  override fun intercept(chain: Interceptor.Chain): Response {
    val proxies = ProxySelector.getDefault()?.select(chain.request().url.toUri()).orEmpty()
    if (proxies.any { it.type() != Proxy.Type.DIRECT }) throw ImageHostRefused()
    return chain.proceed(chain.request())
  }
}
