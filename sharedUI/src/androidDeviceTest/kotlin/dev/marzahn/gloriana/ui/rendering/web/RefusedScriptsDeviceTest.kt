package dev.marzahn.gloriana.ui.rendering.web

import android.webkit.WebView
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals

private const val NO_SCRIPT = ""
private const val EVERY_SCRIPT = "handler peer link"

private val HOSTILE_CARD = listOf(
  "<style>.handler{color:inherit}</style>",
  "<p class=\"handler\" onanimationiteration=\"document.title+=' handler'\">Tick</p>",
  "<p class=\"peer\" onanimationiteration=\"new RTCPeerConnection();document.title+=' peer'\">Tock</p>",
  "<a href=\"javascript:void(document.title+=' link')\">Open</a>",
).joinToString("")

private val TRIGGER_EACH_SCRIPT = """
  document.querySelector('.handler').dispatchEvent(new Event('animationiteration'));
  document.querySelector('.peer').dispatchEvent(new Event('animationiteration'));
  document.querySelector('a').click();
  'triggered'
""".trimIndent()

@RunWith(AndroidJUnit4::class)
class RefusedScriptsDeviceTest {
  private val page = buildWebPageFromMarkdown(HOSTILE_CARD)

  @Test
  fun aRefusedCardRunsNoScriptWithJavaScriptOn() = runBlocking(Dispatchers.Main) {
    withLiveWebViewEnvironment { env ->
      env.pool.useRenderer { renderer ->
        renderer.load(page, javaScriptRequested = false)
        renderer.webView.awaitLoadSettled(jsEnabled = false)
        renderer.webView.settings.javaScriptEnabled = true

        assertEquals(NO_SCRIPT, renderer.webView.scriptsRunWhenTriggered())
      }
    }
  }

  @Test
  fun theSameCardRunsEveryScriptInAPageThatAllowsThem() = runBlocking {
    withWebView { webView ->
      webView.settings.javaScriptEnabled = true
      webView.loadDataWithBaseURL(
        WebDocument.DOCUMENT_URL,
        page.html,
        WebDocument.MIME_TYPE,
        WebDocument.ENCODING,
        WebDocument.DOCUMENT_URL,
      )
      webView.awaitLoadSettled(jsEnabled = true)

      assertEquals(EVERY_SCRIPT, webView.scriptsRunWhenTriggered())
    }
  }
}

private suspend fun WebView.scriptsRunWhenTriggered(): String? {
  assertEquals("triggered", decodeJsString(evaluateJs(TRIGGER_EACH_SCRIPT)))
  awaitVisualState()
  return decodeJsString(evaluateJs("document.title"))
}
