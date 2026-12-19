package dev.marzahn.gloriana.ui.rendering.web

import dev.marzahn.gloriana.logic.images.AllowedWebImages
import dev.marzahn.gloriana.logic.images.ImageFetchResult
import dev.marzahn.gloriana.logic.images.ImageFetcher
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import dev.marzahn.gloriana.ui.rendering.web.document.WebFont
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage
import dev.marzahn.gloriana.ui.resources.Res

sealed interface WebAssetResponse {
  class Served(
    val mimeType: String,
    val encoding: String?,
    val headers: Map<String, String>,
    val body: ByteArray,
  ) : WebAssetResponse

  data object Refused : WebAssetResponse
}

object WebAssetResponder {
  const val STATUS_OK: Int = 200
  const val REASON_OK: String = "OK"
  const val STATUS_FORBIDDEN: Int = 403
  const val REASON_FORBIDDEN: String = "Forbidden"

  private val NoCacheHeaders: Map<String, String> = mapOf("Cache-Control" to "no-store")

  val StandardHeaders: Map<String, String> = WebDocument.Headers + ImageFetcher.ResponseHeaders + NoCacheHeaders

  val FontHeaders: Map<String, String> = StandardHeaders + ("Access-Control-Allow-Origin" to "*")

  suspend fun respond(
    url: String,
    method: String,
    page: WebPage?,
    fetchImage: suspend (String, AllowedWebImages) -> ImageFetchResult,
  ): WebAssetResponse = when {
    page == null || !method.equals("GET", ignoreCase = true) || !isAssetOriginUrl(url) -> WebAssetResponse.Refused
    url == WebDocument.DOCUMENT_URL -> WebAssetResponse.Served(
      mimeType = WebDocument.MIME_TYPE,
      encoding = WebDocument.ENCODING,
      headers = StandardHeaders,
      body = page.html.encodeToByteArray(),
    )
    page.remoteImages[url] != null -> serveImage(url, page.remoteImages, fetchImage)
    else -> WebFont.atUrl(url)?.let { serveFont(it) } ?: WebAssetResponse.Refused
  }

  private suspend fun serveFont(font: WebFont): WebAssetResponse = WebAssetResponse.Served(
    mimeType = WebFont.MIME_TYPE,
    encoding = null,
    headers = FontHeaders,
    body = Res.readBytes(font.resourcePath),
  )

  private fun isAssetOriginUrl(url: String): Boolean {
    val origin = WebDocument.ASSET_ORIGIN
    val matchesPrefix = url.startsWith(origin, ignoreCase = true)
    return matchesPrefix && (url.length == origin.length || url[origin.length] == '/')
  }

  private suspend fun serveImage(
    url: String,
    allowed: AllowedWebImages,
    fetchImage: suspend (String, AllowedWebImages) -> ImageFetchResult,
  ): WebAssetResponse = when (val fetched = fetchImage(url, allowed)) {
    is ImageFetchResult.Loaded -> WebAssetResponse.Served(
      mimeType = fetched.contentType,
      encoding = null,
      headers = StandardHeaders,
      body = fetched.bytes,
    )
    is ImageFetchResult.Refused,
    ImageFetchResult.Failed,
    -> WebAssetResponse.Refused
  }
}
