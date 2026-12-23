package dev.marzahn.gloriana.logic.network

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import okhttp3.Dns
import okhttp3.OkHttpClient
import java.net.UnknownHostException

internal fun httpEngine(resolver: Dns, configure: OkHttpClient.Builder.() -> Unit): HttpClientEngine = OkHttp.create {
  config {
    configure()
    dns(refusedNamesUnknown(resolver))
  }
}

private fun refusedNamesUnknown(resolver: Dns): Dns = Dns { hostname ->
  try {
    resolver.lookup(hostname)
  } catch (refused: SecurityException) {
    throw UnknownHostException(hostname).apply { initCause(refused) }
  }
}
