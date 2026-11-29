package dev.marzahn.gloriana.logic.images

import io.ktor.client.HttpClient
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.URLProtocol
import io.ktor.http.contentLength
import io.ktor.http.isSuccess
import io.ktor.http.parseUrl
import io.ktor.utils.io.readBuffer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.io.IOException
import kotlinx.io.readByteArray
import kotlin.io.encoding.Base64

const val MAX_IMAGE_BYTES: Long = 10L * 1024 * 1024

private const val DATA_SCHEME = "data:"
private const val BASE64_MARK = ";base64"
private const val IMAGE_TYPE = "image/"
private const val BASE64_GROUP = 4
private const val BYTES_PER_GROUP = 3
private val FetchedProtocols = setOf(URLProtocol.HTTP, URLProtocol.HTTPS)

class RemoteImages internal constructor(private val client: HttpClient, private val allowed: Flow<Boolean>) {
  suspend fun bytesOf(url: String): ByteArray? = when {
    !allowed.first() -> null
    url.startsWith(DATA_SCHEME, ignoreCase = true) -> dataUriBytes(url)
    else -> fetched(url)
  }

  private suspend fun fetched(url: String): ByteArray? {
    val target = parseUrl(url)?.takeIf { it.protocol in FetchedProtocols } ?: return null
    return try {
      client.prepareGet(target.toString()).execute { boundedBody(it) }
    } catch (_: IOException) {
      null
    }
  }

  private suspend fun boundedBody(response: HttpResponse): ByteArray? {
    if (!response.status.isSuccess() || (response.contentLength() ?: 0) > MAX_IMAGE_BYTES) return null
    return response.bodyAsChannel().readBuffer(MAX_IMAGE_BYTES + 1).readByteArray()
      .takeIf { it.size <= MAX_IMAGE_BYTES }
  }
}

internal fun dataUriBytes(uri: String): ByteArray? {
  val header = uri.substring(DATA_SCHEME.length).substringBefore(',', missingDelimiterValue = "")
  val encoded = uri.substringAfter(',', missingDelimiterValue = "")
  val isBase64Image =
    header.startsWith(IMAGE_TYPE, ignoreCase = true) && header.endsWith(BASE64_MARK, ignoreCase = true)
  if (!isBase64Image || encoded.length / BASE64_GROUP * BYTES_PER_GROUP > MAX_IMAGE_BYTES) return null
  return try {
    Base64.Default.decode(encoded.filterNot(Char::isWhitespace))
  } catch (_: IllegalArgumentException) {
    null
  }
}
