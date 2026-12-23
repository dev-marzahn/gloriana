package dev.marzahn.gloriana.logic.janitor

import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.assets.LibraryDirectory
import dev.marzahn.gloriana.logic.network.httpEngine
import dev.marzahn.gloriana.logic.storage.createDirectoriesDurably
import dev.marzahn.gloriana.logic.storage.writeAtomically
import io.ktor.client.HttpClient
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import okhttp3.Dns
import org.koin.core.module.Module
import org.koin.dsl.bind
import org.koin.dsl.module
import java.net.Proxy
import java.nio.file.Files

private const val CACHE_DIR = "cache"
private const val WRAPPER_FILE = "janitor-wrapper.json"

internal actual val janitorPlatformModule: Module = module {
  single { OkHttpJanitorClients() } bind JanitorHttpClients::class
  single { FileJanitorWrapperStore(get()) } bind JanitorWrapperStore::class
}

internal class OkHttpJanitorClients(resolver: Dns = Dns.SYSTEM) : JanitorHttpClients {
  private val secure = janitorHttpClient(
    httpEngine(resolver) {
      followRedirects(false)
      followSslRedirects(false)
    },
  )
  private val loopback = janitorHttpClient(
    httpEngine(resolver) {
      proxy(Proxy.NO_PROXY)
      followRedirects(false)
      followSslRedirects(false)
    },
  )

  override fun forUrl(url: Url): HttpClient = if (url.protocol == URLProtocol.HTTP) loopback else secure
}

internal class FileJanitorWrapperStore(private val library: LibraryDirectory) : JanitorWrapperStore {
  private fun path() = library.path().resolve(CACHE_DIR).resolve(WRAPPER_FILE)

  @Suppress("TooGenericExceptionCaught")
  override fun read(): JanitorWrapper? = try {
    val file = path()
    if (!Files.isRegularFile(file)) {
      null
    } else {
      janitorJson.decodeFromString(JanitorWrapper.serializer(), Files.readAllBytes(file).decodeToString())
    }
  } catch (_: Exception) {
    null
  }

  override fun write(wrapper: JanitorWrapper) {
    fallingBackTo(Unit) {
      val file = path()
      file.parent?.createDirectoriesDurably()
      file.writeAtomically { out ->
        out.write(janitorJson.encodeToString(JanitorWrapper.serializer(), wrapper).encodeToByteArray())
      }
    }
  }
}
