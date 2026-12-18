package dev.marzahn.gloriana.ui.rendering.native

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyScreenshot
import dev.marzahn.gloriana.ui.chats.MessageBody
import dev.marzahn.gloriana.ui.rendering.pipeline.MessagePipeline
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.pipeline.Tier
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.theme.DarkLookColors
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.LightLookColors
import dev.marzahn.gloriana.ui.theme.LookColors
import dev.marzahn.gloriana.ui.theme.WidthClass
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

private const val EVIDENCE_DIR_PROPERTY = "gloriana.evidenceDir"

private val FullSubsetMarkdown = """
### Harbour log

*Mira turns the ledger toward you.* "Two crossings left tonight."

> Latecomers wait for dawn. No exceptions, not even for the mayor.

| Crossing | Leaves | Seats |
| :--- | :---: | ---: |
| Ferry | 22:00 | 4 |
| Mail boat | 06:30 | 12 |

- [x] Stamp the pass
- [ ] Pay the ferryman

<div style="background-color: #1b5e20; color: #ffffff; padding: 10px 12px; border-radius: 8px;"><b>Status</b> &middot; HP 85 &middot; MP 40 &middot; <i>Harbour Gate</i></div>

Use `pier-2` or visit <a href="https://example.org/harbour">Harbour notices</a>.

<details open><summary>Harbour watch</summary><p>Fog expected after midnight.</p></details>

![the harbour at night](https://example.org/harbour.png)
""".trimIndent()

private val NativeFixtureHtml = """
<div id="status-card" class="panel" data-fixture="native" style="background-color: #1f2937; color: #f9fafb; padding: 12px; margin: 4px; border: 1px solid #4b5563; border-radius: 8px;"><h3 style="color: #93c5fd; text-align: center;">Harbour Ledger</h3><p style="font-size: 0.95em;"><b>Vessel:</b> <i>Northwind</i> &middot; <span style="color: #86efac; font-weight: bold;">Ready</span> &middot; <mark>Berth 4</mark></p><hr><table><thead><tr><th align="left">Store</th><th align="right">Count</th></tr></thead><tbody><tr><td>Lantern oil</td><td align="right"><code>14</code></td></tr><tr><td>Salt rations</td><td align="right"><code>28</code></td></tr></tbody></table><details open><summary>Status</summary><p style="font-style: italic; text-decoration: underline;">Hull checked at dawn; <s>two</s> zero leaks.</p></details></div>
""".trimIndent()

@OptIn(ExperimentalTestApi::class)
@HeavyScreenshot
class NativeMessageScreenshotTest {
  @Test
  fun fullSubsetMessageDrawsInLightAndDarkOnDesktop() {
    val rendered = assertIs<RenderedMessage.Rendered>(MessagePipeline.renderStandalone(FullSubsetMarkdown))
    assertEquals(Tier.Native, rendered.tier)
    LiveLibrary.use { library ->
      val light = captureMessage(library, rendered, dark = false, width = 420.dp, name = "subset-light")
      val dark = captureMessage(library, rendered, dark = true, width = 420.dp, name = "subset-dark")

      assertNotBlank(light)
      assertNotBlank(dark)
      assertNotEquals(light.toPixelMap()[2, 2], dark.toPixelMap()[2, 2])
      assertSubsetElementsDrawn(light, LightLookColors)
      assertSubsetElementsDrawn(dark, DarkLookColors)
    }
  }

  private fun assertSubsetElementsDrawn(image: ImageBitmap, colors: LookColors) {
    assertHasColorNear(image, Color(0xFF1B5E20), "status panel background")
    assertHasColorNear(image, colors.surface2, "table header and inline code fill")
    assertHasColorNear(image, colors.borderStrong, "blockquote bar")
    assertHasColorNear(image, colors.border, "table and details border")
    assertHasColorNear(image, colors.accentText, "dialogue highlight")
    assertHasColorNear(image, colors.textMuted, "task checkbox and chevron ink")
  }

  @Test
  fun nativeFixtureMessageDrawsInLightAndDarkOnDesktop() {
    val rendered = assertIs<RenderedMessage.Rendered>(MessagePipeline.renderStandalone(NativeFixtureHtml))
    assertEquals(Tier.Native, rendered.tier)
    LiveLibrary.use { library ->
      val light = captureMessage(
        library,
        rendered,
        dark = false,
        width = 560.dp,
        name = "desktop-fixture-light",
      )
      val dark = captureMessage(
        library,
        rendered,
        dark = true,
        width = 560.dp,
        name = "desktop-fixture-dark",
      )

      assertNotBlank(light)
      assertNotBlank(dark)
      assertNotEquals(light.toPixelMap()[2, 2], dark.toPixelMap()[2, 2])
      assertHasColorNear(light, Color(0xFF1F2937))
      assertHasColorNear(dark, Color(0xFF1F2937))
    }
  }

  private fun captureMessage(
    library: LiveLibrary,
    rendered: RenderedMessage,
    dark: Boolean,
    width: Dp,
    name: String,
  ): ImageBitmap {
    lateinit var captured: ImageBitmap
    runComposeUiTest {
      setContent {
        library.Show {
          GlorianaTheme(WidthClass.of(width), dark = dark) {
            val bubble = GlorianaTheme.chat.characterBubble
            Box(Modifier.background(GlorianaTheme.colors.canvas).padding(16.dp).width(width)) {
              Box(
                Modifier
                  .background(bubble.container, bubble.shape)
                  .border(1.dp, bubble.border, bubble.shape)
                  .padding(bubble.padding),
              ) {
                MessageBody(
                  rendered = rendered,
                  style = GlorianaTheme.type.message,
                  color = bubble.content,
                  panel = bubble.container,
                )
              }
            }
          }
        }
      }
      waitForIdle()
      captured = onRoot().captureToImage()
    }
    saveEvidenceIfRequested(captured, name)
    return captured
  }

  private fun assertNotBlank(image: ImageBitmap) {
    val map = image.toPixelMap()
    val corner = map[0, 0]
    var different = 0
    for (y in 0 until map.height step 4) {
      for (x in 0 until map.width step 4) {
        if (map[x, y] != corner) different++
      }
    }
    assertTrue(different > 100, "rendered screenshot looks blank ($different non-background samples)")
  }

  private fun assertHasColorNear(image: ImageBitmap, expected: Color, what: String = expected.toString()) {
    val map = image.toPixelMap()
    var found = false
    for (y in 0 until map.height step 2) {
      for (x in 0 until map.width step 2) {
        val px = map[x, y]
        val close = abs(px.red - expected.red) < 0.08f &&
          abs(px.green - expected.green) < 0.08f &&
          abs(px.blue - expected.blue) < 0.08f
        if (close) {
          found = true
          break
        }
      }
      if (found) break
    }
    assertTrue(found, "expected $what ($expected) not found in rendered pixels")
  }

  private fun saveEvidenceIfRequested(image: ImageBitmap, name: String) {
    val dir = System.getProperty(EVIDENCE_DIR_PROPERTY)?.takeIf(String::isNotBlank) ?: return
    val outDir = Path.of(dir)
    Files.createDirectories(outDir)
    val bytes = Image.makeFromBitmap(image.asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)?.bytes ?: return
    Files.write(outDir.resolve("$name.png"), bytes)
  }
}
