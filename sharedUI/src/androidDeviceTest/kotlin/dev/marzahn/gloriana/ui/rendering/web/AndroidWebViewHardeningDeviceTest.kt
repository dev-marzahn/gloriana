package dev.marzahn.gloriana.ui.rendering.web

import android.net.Uri
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.webkit.ServiceWorkerControllerCompat
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import dev.marzahn.gloriana.logic.images.AllowedWebImages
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
class AndroidWebViewHardeningDeviceTest {
  @Suppress("DEPRECATION")
  @Test
  fun eachListedSettingIsOffOnARealPooledWebView() = runBlocking {
    withLiveWebViewEnvironment { env ->
      env.pool.useRenderer { renderer ->
        withContext(Dispatchers.Main.immediate) {
          val webView = renderer.webView
          val settings = webView.settings

          assertFalse(renderer.javaScriptEnabled)
          assertFalse(settings.javaScriptEnabled)
          assertFalse(settings.javaScriptCanOpenWindowsAutomatically)
          assertFalse(settings.supportMultipleWindows())
          assertFalse(settings.allowFileAccess)
          assertFalse(settings.allowContentAccess)
          assertFalse(settings.allowFileAccessFromFileURLs)
          assertFalse(settings.allowUniversalAccessFromFileURLs)
          assertFalse(settings.domStorageEnabled)
          assertFalse(settings.databaseEnabled)
          assertTrue(settings.blockNetworkLoads)
          assertEquals(WebSettings.LOAD_NO_CACHE, settings.cacheMode)
          assertEquals(WebSettings.MIXED_CONTENT_NEVER_ALLOW, settings.mixedContentMode)

          if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE)) {
            assertFalse(WebSettingsCompat.getSafeBrowsingEnabled(settings))
          }

          val cookies = CookieManager.getInstance()
          assertFalse(cookies.acceptCookie())
          assertFalse(cookies.acceptThirdPartyCookies(webView))

          if (WebViewFeature.isFeatureSupported(WebViewFeature.SERVICE_WORKER_BASIC_USAGE)) {
            val swSettings = ServiceWorkerControllerCompat.getInstance().serviceWorkerWebSettings
            if (WebViewFeature.isFeatureSupported(WebViewFeature.SERVICE_WORKER_CONTENT_ACCESS)) {
              assertFalse(swSettings.allowContentAccess)
            }
            if (WebViewFeature.isFeatureSupported(WebViewFeature.SERVICE_WORKER_FILE_ACCESS)) {
              assertFalse(swSettings.allowFileAccess)
            }
            if (WebViewFeature.isFeatureSupported(WebViewFeature.SERVICE_WORKER_BLOCK_NETWORK_LOADS)) {
              assertTrue(swSettings.blockNetworkLoads)
            }
          }
        }
      }
    }
  }

  @Test
  fun geolocationPromptAndApiAreRefusedOnPooledWebView() = runBlocking {
    withLiveWebViewEnvironment { env ->
      val html = listOf(
        "<!DOCTYPE html><html><body><pre id=\"geo-result\">pending</pre><script>",
        "navigator.geolocation.getCurrentPosition(",
        "function(){document.getElementById('geo-result').textContent=JSON.stringify({status:'granted'});},",
        "function(e){document.getElementById('geo-result').textContent=",
        "JSON.stringify({status:'error',code:String(e.code)});}",
        ");</script></body></html>",
      ).joinToString("")
      val page = WebPage(html, AllowedWebImages.Empty)

      env.pool.useRenderer { renderer ->
        var callbackInvoked = false
        var granted = true
        var retained = true
        withContext(Dispatchers.Main.immediate) {
          val chromeClient = renderer.webView.webChromeClient
          assertTrue(chromeClient is HardenedWebChromeClient)
          chromeClient.onGeolocationPermissionsShowPrompt(
            WebDocument.ASSET_ORIGIN,
            GeolocationPermissions.Callback { _, allow, retain ->
              callbackInvoked = true
              granted = allow
              retained = retain
            },
          )
        }
        assertTrue(callbackInvoked)
        assertFalse(granted)
        assertFalse(retained)

        renderer.load(page, javaScriptRequested = true)
        if (renderer.javaScriptEnabled) {
          val result = renderer.webView.awaitNonPendingJsonText("geo-result")
          assertEquals("error", result["status"])
        } else {
          assertFalse(renderer.javaScriptEnabled)
          assertFalse(withContext(Dispatchers.Main.immediate) { renderer.webView.settings.javaScriptEnabled })
          renderer.webView.awaitLoadSettled(jsEnabled = false)
        }
      }
    }
  }

  @Test
  fun navigationToNonAssetUrlIsRefusedOnPooledWebView() = runBlocking {
    withLiveWebViewEnvironment { env ->
      val html = listOf(
        "<!DOCTYPE html><html><body>",
        "<a id=\"escape-link\" href=\"https://example.invalid/link\">Escape</a>",
        "<pre id=\"nav-result\">pending</pre><script>",
        "document.getElementById('escape-link').click();",
        "try{window.location.href='https://example.invalid/script-nav';}catch(e){}",
        "document.getElementById('nav-result').textContent=JSON.stringify({done:'true'});",
        "</script></body></html>",
      ).joinToString("")
      val page = WebPage(html, AllowedWebImages.Empty)

      env.pool.useRenderer { renderer ->
        val refusedDirectly = withContext(Dispatchers.Main.immediate) {
          renderer.webView.webViewClient.shouldOverrideUrlLoading(
            renderer.webView,
            fakeNavigationRequest("https://example.invalid/direct"),
          )
        }
        assertTrue(refusedDirectly)

        renderer.withRecordedRequests { recorder ->
          renderer.load(page, javaScriptRequested = true)
          if (renderer.javaScriptEnabled) {
            val result = renderer.webView.awaitNonPendingJsonText("nav-result")
            assertEquals("true", result["done"])
          } else {
            assertFalse(renderer.javaScriptEnabled)
            assertFalse(withContext(Dispatchers.Main.immediate) { renderer.webView.settings.javaScriptEnabled })
          }
          renderer.webView.awaitLoadSettled(jsEnabled = renderer.javaScriptEnabled)

          val currentUrl = withContext(Dispatchers.Main.immediate) { renderer.webView.url }
          assertEquals(WebDocument.DOCUMENT_URL, currentUrl)
          assertEquals(listOf(WebDocument.DOCUMENT_URL), recorder.servedUrls())
        }
      }
    }
  }

  @Test
  fun releasingAPooledWebViewTurnsJavaScriptBackOff() = runBlocking {
    withLiveWebViewEnvironment { env ->
      val first = env.pool.acquire()
      val page = WebPage("<!DOCTYPE html><html><body><p>ok</p></body></html>", AllowedWebImages.Empty)
      first.load(page, javaScriptRequested = true)
      first.webView.awaitLoadSettled(jsEnabled = first.javaScriptEnabled)
      env.pool.release(first)

      val second = env.pool.acquire()
      try {
        assertFalse(second.javaScriptEnabled)
        val jsSetting = withContext(Dispatchers.Main.immediate) {
          second.webView.settings.javaScriptEnabled
        }
        assertFalse(jsSetting)
      } finally {
        env.pool.release(second)
      }
    }
  }

  private fun fakeNavigationRequest(targetUrl: String): WebResourceRequest = object : WebResourceRequest {
    override fun getUrl(): Uri = Uri.parse(targetUrl)

    override fun isForMainFrame(): Boolean = true

    override fun isRedirect(): Boolean = false

    override fun hasGesture(): Boolean = false

    override fun getMethod(): String = "GET"

    override fun getRequestHeaders(): MutableMap<String, String> = mutableMapOf()
  }
}
