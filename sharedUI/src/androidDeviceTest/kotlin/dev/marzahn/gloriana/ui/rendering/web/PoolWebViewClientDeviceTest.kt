package dev.marzahn.gloriana.ui.rendering.web

import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.marzahn.gloriana.logic.images.AllowedWebImages
import dev.marzahn.gloriana.logic.images.ImageFetchResult
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class PoolWebViewClientDeviceTest {
  @Test
  fun reloadOrResetDuringInterceptionKeepsPageAndScriptPolicyFromOneLoad() = runBlocking {
    val pageA = htmlPage("page-a")
    val pageB = htmlPage("page-b")

    withWebView { webView ->
      val client = PoolWebViewClient { _, _ -> ImageFetchResult.Failed }
      client.beginLoad(pageA, allowJs = true, linkTap = null)
      client.onBeforeRespond = { client.beginLoad(pageB, allowJs = false, linkTap = null) }

      val reloadResponse = client.shouldInterceptRequest(webView, documentRequest())
      val reloadBody = reloadResponse.data.bufferedReader().use { it.readText() }
      val reloadCsp = reloadResponse.responseHeaders["Content-Security-Policy"].orEmpty()

      assertEquals(WebAssetResponder.STATUS_OK, reloadResponse.statusCode)
      assertTrue(reloadBody.contains("page-a"), "Expected load A body, got: $reloadBody")
      assertFalse(reloadCsp.contains("script-src 'none'"), "Expected load A script policy, got: $reloadCsp")

      client.beginLoad(pageA, allowJs = false, linkTap = null)
      client.onBeforeRespond = { client.clear() }
      val clearResponse = client.shouldInterceptRequest(webView, documentRequest())
      val clearBody = clearResponse.data.bufferedReader().use { it.readText() }
      val clearCsp = clearResponse.responseHeaders["Content-Security-Policy"].orEmpty()

      assertEquals(WebAssetResponder.STATUS_OK, clearResponse.statusCode)
      assertTrue(clearBody.contains("page-a"), "Expected captured load body after clear, got: $clearBody")
      assertTrue(clearCsp.contains("script-src 'none'"), "Expected captured load script policy, got: $clearCsp")
    }
  }

  @Test
  fun latePageFinishedFromPreviousLoadAfterNextInterceptionIsIgnored() = runBlocking {
    val pageA = htmlPage("page-a")
    val pageB = htmlPage("page-b")

    withWebView { webView ->
      val client = PoolWebViewClient { _, _ -> ImageFetchResult.Failed }
      val finishedUrls = mutableListOf<String?>()
      client.onPageFinished = { finishedUrls.add(it) }

      client.beginLoad(pageA, allowJs = false, linkTap = null)
      client.shouldInterceptRequest(webView, documentRequest())
      client.onPageStarted(webView, WebDocument.DOCUMENT_URL, null)

      client.beginLoad(pageB, allowJs = false, linkTap = null)
      client.shouldInterceptRequest(webView, documentRequest())

      client.onPageFinished(webView, WebDocument.DOCUMENT_URL)
      assertTrue(finishedUrls.isEmpty(), "Expected late finish from load A to be ignored, got: $finishedUrls")

      client.onPageStarted(webView, WebDocument.DOCUMENT_URL, null)
      client.onPageFinished(webView, WebDocument.DOCUMENT_URL)
      assertEquals(listOf<String?>(WebDocument.DOCUMENT_URL), finishedUrls)
    }
  }

  private suspend fun withWebView(block: (WebView) -> Unit) {
    val context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    withContext(Dispatchers.Main.immediate) {
      val webView = WebView(context)
      try {
        block(webView)
      } finally {
        webView.destroy()
      }
    }
  }

  private fun htmlPage(body: String): WebPage =
    WebPage("<!DOCTYPE html><html><body>$body</body></html>", AllowedWebImages.Empty)

  private fun documentRequest(): WebResourceRequest = object : WebResourceRequest {
    override fun getUrl(): Uri = Uri.parse(WebDocument.DOCUMENT_URL)
    override fun isForMainFrame(): Boolean = true
    override fun isRedirect(): Boolean = false
    override fun hasGesture(): Boolean = false
    override fun getMethod(): String = "GET"
    override fun getRequestHeaders(): Map<String, String> = emptyMap()
  }
}
