package dev.marzahn.gloriana.ui.rendering.web

import dev.marzahn.gloriana.logic.images.AllowedWebImages
import dev.marzahn.gloriana.logic.images.ImageFetchResult
import dev.marzahn.gloriana.logic.images.ImageFetcher
import dev.marzahn.gloriana.logic.images.ImageRefusalReason
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import dev.marzahn.gloriana.ui.rendering.web.document.WebFont
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs

class WebAssetResponderTest {
  private val assetImageUrl = "${WebDocument.ASSET_ORIGIN}/remote-images/0"
  private val page = WebPage(
    html = "<!DOCTYPE html><html><head></head><body><img src=\"$assetImageUrl\"></body></html>",
    remoteImages = AllowedWebImages(mapOf(assetImageUrl to "https://cdn.example.com/pic.png")),
  )

  @Test
  fun documentResponseCarriesHtmlWithCspDnsPrefetchAndNosniffHeaders() = runTest {
    val response = WebAssetResponder.respond(
      url = WebDocument.DOCUMENT_URL,
      method = "GET",
      page = page,
      fetchImage = { _, _ -> error("Image fetcher should not be called for document") },
    )

    val served = assertIs<WebAssetResponse.Served>(response)
    assertEquals(WebDocument.MIME_TYPE, served.mimeType)
    assertEquals(WebDocument.ENCODING, served.encoding)
    assertEquals(page.html, served.body.decodeToString())
    assertEquals(WebDocument.Headers["Content-Security-Policy"], served.headers["Content-Security-Policy"])
    assertEquals("off", served.headers["X-DNS-Prefetch-Control"])
    assertEquals("nosniff", served.headers["X-Content-Type-Options"])
    assertEquals("no-store", served.headers["Cache-Control"])
    assertEquals(
      WebDocument.Headers + ImageFetcher.ResponseHeaders + ("Cache-Control" to "no-store"),
      served.headers,
    )
  }

  @Test
  fun allowedAssetImageResponseCarriesCspAndNosniffHeaders() = runTest {
    val pngBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)
    val response = WebAssetResponder.respond(
      url = assetImageUrl,
      method = "GET",
      page = page,
      fetchImage = { _, _ -> ImageFetchResult.Loaded(pngBytes, "image/png") },
    )

    val served = assertIs<WebAssetResponse.Served>(response)
    assertEquals("image/png", served.mimeType)
    assertContentEquals(pngBytes, served.body)
    assertEquals(WebDocument.Headers["Content-Security-Policy"], served.headers["Content-Security-Policy"])
    assertEquals("off", served.headers["X-DNS-Prefetch-Control"])
    assertEquals("nosniff", served.headers["X-Content-Type-Options"])
    assertEquals("no-store", served.headers["Cache-Control"])
  }

  @Test
  fun requestsOutsideAssetOriginGetNoResponse() = runTest {
    val blockedUrls = listOf(
      "https://evil.invalid/script.js",
      "https://cdn.example.com/pic.png",
      "http://assets.gloriana.invalid/document.html",
      "https://assets.gloriana.invalid.evil.com/document.html",
      "https://assets.gloriana.invalid:8443/document.html",
      "https://assets.gloriana.invalid@evil.com/document.html",
      "file:///data/data/dev.marzahn.gloriana/files/library.db",
      "content://dev.marzahn.gloriana/secret",
      "javascript:alert(1)",
      "data:text/html,<script>alert(1)</script>",
    )

    blockedUrls.forEach { url ->
      val response = WebAssetResponder.respond(
        url = url,
        method = "GET",
        page = page,
        fetchImage = { _, _ -> error("Image fetcher must not run for $url") },
      )
      assertEquals(WebAssetResponse.Refused, response, "Expected refusal for $url")
    }
  }

  @Test
  fun forgedAssetPathsNonGetMethodsAndFailedImageFetchesGetNoResponse() = runTest {
    val forgedPath = WebAssetResponder.respond(
      url = "${WebDocument.ASSET_ORIGIN}/remote-images/99",
      method = "GET",
      page = page,
      fetchImage = { _, _ -> error("Unlisted image URL must not reach fetcher") },
    )
    assertEquals(WebAssetResponse.Refused, forgedPath)

    val postDocument = WebAssetResponder.respond(
      url = WebDocument.DOCUMENT_URL,
      method = "POST",
      page = page,
      fetchImage = { _, _ -> error("POST must be refused") },
    )
    assertEquals(WebAssetResponse.Refused, postDocument)

    val noActivePage = WebAssetResponder.respond(
      url = WebDocument.DOCUMENT_URL,
      method = "GET",
      page = null,
      fetchImage = { _, _ -> error("Null page must be refused") },
    )
    assertEquals(WebAssetResponse.Refused, noActivePage)

    val refusedImage = WebAssetResponder.respond(
      url = assetImageUrl,
      method = "GET",
      page = page,
      fetchImage = { _, _ -> ImageFetchResult.Refused(ImageRefusalReason.ImagesDisabled) },
    )
    assertEquals(WebAssetResponse.Refused, refusedImage)

    val failedImage = WebAssetResponder.respond(
      url = assetImageUrl,
      method = "GET",
      page = page,
      fetchImage = { _, _ -> ImageFetchResult.Failed },
    )
    assertEquals(WebAssetResponse.Refused, failedImage)
  }

  @Test
  fun bundledSectionFontsAreServedAsTrueTypeAndOtherFontPathsAreRefused() = runTest {
    WebFont.entries.forEach { font ->
      val served = assertIs<WebAssetResponse.Served>(
        WebAssetResponder.respond(font.url, "GET", page) { _, _ -> error("Fonts never reach the image fetcher") },
      )
      assertEquals("font/ttf", served.mimeType)
      assertEquals(WebAssetResponder.StandardHeaders + ("Access-Control-Allow-Origin" to "*"), served.headers)
      assertContentEquals(TRUE_TYPE_MAGIC, served.body.copyOfRange(0, TRUE_TYPE_MAGIC.size), font.fileName)
    }

    val unbundled = WebAssetResponder.respond(
      url = "${WebDocument.ASSET_ORIGIN}/fonts/inter_regular.ttf",
      method = "GET",
      page = page,
      fetchImage = { _, _ -> error("Unlisted font must not reach the fetcher") },
    )
    assertEquals(WebAssetResponse.Refused, unbundled)
  }

  private companion object {
    val TRUE_TYPE_MAGIC = byteArrayOf(0x00, 0x01, 0x00, 0x00)
  }
}
