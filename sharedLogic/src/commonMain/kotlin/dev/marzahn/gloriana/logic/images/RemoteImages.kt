package dev.marzahn.gloriana.logic.images

import dev.marzahn.gloriana.logic.files.readAtMost
import io.ktor.client.HttpClient
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.URLProtocol
import io.ktor.http.contentLength
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.http.parseUrl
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
    url.startsWith(DATA_SCHEME, ignoreCase = true) -> if (allowed.first()) dataUriBytes(url) else null
    else -> (fetchRaw(url) as? RawFetch.Ok)?.bytes
  }

  internal suspend fun fetchDocumentImage(url: String): ImageFetchResult = when (val raw = fetchRaw(url)) {
    is RawFetch.Refused -> ImageFetchResult.Refused(raw.reason)
    RawFetch.Failed -> ImageFetchResult.Failed
    is RawFetch.Ok -> validatedImage(raw)
  }

  private fun validatedImage(raw: RawFetch.Ok): ImageFetchResult {
    val isImageHeader = raw.contentType?.startsWith(IMAGE_TYPE, ignoreCase = true) == true
    val sniffedType = if (isImageHeader) sniffImageContentType(raw.bytes) else null
    return if (sniffedType != null) {
      ImageFetchResult.Loaded(bytes = raw.bytes, contentType = sniffedType)
    } else {
      ImageFetchResult.Refused(ImageRefusalReason.NotAnImage)
    }
  }

  private suspend fun fetchRaw(url: String): RawFetch = when {
    !allowed.first() -> RawFetch.Refused(ImageRefusalReason.ImagesDisabled)
    else -> fetchParsed(url)
  }

  private suspend fun fetchParsed(url: String): RawFetch {
    val target = parseUrl(url)?.takeIf { it.protocol in FetchedProtocols }
      ?: return RawFetch.Refused(ImageRefusalReason.NotHttps)
    return try {
      client.prepareGet(target.toString()).execute { boundedImage(it) }
    } catch (refused: ImageHostRefused) {
      RawFetch.Refused(refused.reason)
    } catch (_: IOException) {
      RawFetch.Failed
    }
  }

  private suspend fun boundedImage(response: HttpResponse): RawFetch = when {
    !response.status.isSuccess() -> RawFetch.Failed
    (response.contentLength() ?: 0) > MAX_IMAGE_BYTES -> RawFetch.Refused(ImageRefusalReason.TooLarge)
    else -> readBoundedBody(response)
  }

  private suspend fun readBoundedBody(response: HttpResponse): RawFetch {
    val bytes = response.bodyAsChannel().readAtMost(MAX_IMAGE_BYTES + 1).readByteArray()
    return if (bytes.size > MAX_IMAGE_BYTES) {
      RawFetch.Refused(ImageRefusalReason.TooLarge)
    } else {
      RawFetch.Ok(bytes = bytes, contentType = response.contentType()?.withoutParameters()?.toString())
    }
  }
}

private sealed interface RawFetch {
  class Ok(val bytes: ByteArray, val contentType: String?) : RawFetch

  data class Refused(val reason: ImageRefusalReason) : RawFetch

  data object Failed : RawFetch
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
