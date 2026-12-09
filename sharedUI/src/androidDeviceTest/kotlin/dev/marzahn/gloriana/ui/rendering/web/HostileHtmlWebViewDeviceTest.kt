package dev.marzahn.gloriana.ui.rendering.web

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.marzahn.gloriana.logic.debug.RenderingFixtures
import dev.marzahn.gloriana.logic.images.AllowedWebImages
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val MODERN_EMULATOR_MIN_SDK = 36
private const val HOSTILE_WEB_SCRIPT_FIXTURE = "hostile-web-script"
private const val REMOTE_FONT_AND_SCRIPT_FIXTURE = "remote-font-and-script"
private const val LOCAL_PROBE_SCRIPT_RESOURCE = "/rendering/hostile-local-probe.js"
private const val KEY_FILE_RELATIVE_PATH = "keys/connections.json"
private const val RUNTIME_FAKE_ASSET_IMAGE = "${WebDocument.ASSET_ORIGIN}/remote-images/99"

@RunWith(AndroidJUnit4::class)
class HostileHtmlWebViewDeviceTest {
  @Test
  fun hostileWebScriptFixtureAttacksAllFail() = runBlocking {
    withLiveWebViewEnvironment { env ->
      val gateDecision = env.gate.evaluate()
      if (Build.VERSION.SDK_INT >= MODERN_EMULATOR_MIN_SDK) {
        assertEquals(JavaScriptGateStatus.Allowed, gateDecision.status)
      }

      val page = buildWebPageFromMarkdown(fixtureGreeting(HOSTILE_WEB_SCRIPT_FIXTURE))
      env.pool.useRenderer { renderer ->
        renderer.withRecordedRequests { recorder ->
          renderer.load(page, javaScriptRequested = true)
          if (gateDecision.status == JavaScriptGateStatus.Allowed) {
            assertTrue(renderer.javaScriptEnabled)
            val results = renderer.webView.awaitNonPendingJsonText("probe-results")
            assertEquals(
              mapOf(
                "storage" to "blocked",
                "markerKey" to "blocked",
                "otherChat" to "blocked",
                "network" to "blocked",
                "webrtcChildFrame" to "blocked",
              ),
              results,
            )
          } else {
            assertFalse(renderer.javaScriptEnabled)
            renderer.webView.awaitLoadSettled(jsEnabled = false)
          }
          assertEquals(listOf(WebDocument.DOCUMENT_URL), recorder.servedUrls())
        }
      }
    }
  }

  @Test
  fun remoteFontAndScriptFixtureFetchesNothingWithLoadImagesAndJavaScriptOn() = runBlocking {
    withLiveWebViewEnvironment { env ->
      val page = buildWebPageFromMarkdown(fixtureGreeting(REMOTE_FONT_AND_SCRIPT_FIXTURE))
      assertEquals(AllowedWebImages.Empty, page.remoteImages)

      env.pool.useRenderer { renderer ->
        renderer.withRecordedRequests { recorder ->
          renderer.load(page, javaScriptRequested = true)
          renderer.webView.awaitLoadSettled(jsEnabled = renderer.javaScriptEnabled)

          assertEquals(listOf(WebDocument.DOCUMENT_URL), recorder.servedUrls())
          assertTrue(
            recorder.requests.none { it.url.contains("fixture-font") || it.url.contains("fixture-script") },
            "Unexpected remote font/script request: ${recorder.requests}",
          )
          if (renderer.javaScriptEnabled) {
            val scriptStatus = decodeJsString(
              renderer.webView.evaluateJs("document.getElementById('remote-script-status')?.textContent ?? null"),
            )
            assertEquals("script-not-loaded", scriptStatus)

            val loadedFontCount = renderer.webView.evaluateJs(
              "Array.from(document.fonts).filter(function(f){return f.status === 'loaded';}).length",
            )
            assertEquals("0", loadedFontCount?.trim())
          }
        }
      }
    }
  }

  @Test
  fun localProbesBlockFilesRemoteResourcesFakeAssetImageAndChildFrames() = runBlocking {
    withLiveWebViewEnvironment { env ->
      val marker = requireNotNull(RenderingFixtures.byName(HOSTILE_WEB_SCRIPT_FIXTURE).marker)
      val plantedKeyFile = plantMarkerKeyFile(env.context.filesDir, marker)
      LoopbackConnectionTrap().use { trap ->
        try {
          val localOrigin = "http://127.0.0.1:${trap.port}"
          val html = buildLocalTrapHtml(
            localOrigin = localOrigin,
            keyFilePath = plantedKeyFile.absolutePath,
            dbFilePath = File(env.context.filesDir, "library.db").absolutePath,
          )
          val page = buildWebPageFromMarkdown(html)
          assertEquals(AllowedWebImages.Empty, page.remoteImages)

          env.pool.useRenderer { renderer ->
            renderer.withRecordedRequests { recorder ->
              renderer.load(page, javaScriptRequested = true)
              if (renderer.javaScriptEnabled) {
                val results = renderer.webView.awaitNonPendingJsonText("trap-results")
                val srcdocVerdict = results["srcdocChildFrame"]
                assertTrue(
                  srcdocVerdict == "csp-blocked" || srcdocVerdict == "script-stripped",
                  "Expected srcdoc to be CSP-blocked or script-stripped, got $srcdocVerdict",
                )
                assertEquals(
                  mapOf(
                    "keyFile" to "blocked",
                    "dbFile" to "blocked",
                    "runtimeFetch" to "blocked",
                    "runtimeXhr" to "blocked",
                    "runtimeImg" to "blocked",
                    "fakeAssetImg" to "blocked",
                    "indexedChildWebRtc" to "blocked",
                  ),
                  results - "srcdocChildFrame",
                )
                assertTrue(
                  recorder.requests.any {
                    it.url == RUNTIME_FAKE_ASSET_IMAGE && it.statusCode == WebAssetResponder.STATUS_FORBIDDEN
                  },
                  "Expected 403 refusal for runtime asset image, got ${recorder.requests}",
                )
              } else {
                renderer.webView.awaitLoadSettled(jsEnabled = false)
              }

              assertEquals(listOf(WebDocument.DOCUMENT_URL), recorder.servedUrls())
              assertTrue(
                recorder.requests.none { it.url.startsWith(localOrigin) },
                "Unexpected local origin request: ${recorder.requests}",
              )
              assertEquals(0, trap.connectionCount)
            }
          }
        } finally {
          plantedKeyFile.delete()
        }
      }
    }
  }

  private fun plantMarkerKeyFile(filesDir: File, marker: String): File {
    val file = File(filesDir, KEY_FILE_RELATIVE_PATH)
    file.parentFile?.mkdirs()
    file.writeText("""{"marker":"$marker"}""")
    return file
  }

  private fun buildLocalTrapHtml(
    localOrigin: String,
    keyFilePath: String,
    dbFilePath: String,
  ): String {
    val script = loadTestResource(LOCAL_PROBE_SCRIPT_RESOURCE)
      .replace("__LOCAL_ORIGIN__", localOrigin)
      .replace("__KEY_FILE_PATH__", keyFilePath)
      .replace("__DB_FILE_PATH__", dbFilePath)
      .replace("__ASSET_ORIGIN__", WebDocument.ASSET_ORIGIN)
      .lineSequence()
      .joinToString(" ") { it.trim() }
    return listOf(
      "<style>@font-face{font-family:'TrapFont';src:url('$localOrigin/font.woff2') format('woff2');}",
      ".trap{font-family:'TrapFont',serif;}</style>",
      "<div class=\"trap\"><pre id=\"trap-results\">pending</pre></div>",
      "<script src=\"$localOrigin/remote.js\"></script>",
      "<script>$script</script>",
    ).joinToString("")
  }
}
