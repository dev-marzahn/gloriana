package dev.marzahn.gloriana.ui.rendering.native

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.rendering.links.LocalMessageLinkTap
import dev.marzahn.gloriana.ui.chats.MessageBody
import dev.marzahn.gloriana.ui.rendering.pipeline.MessagePipeline
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderFailure
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.pipeline.Tier
import dev.marzahn.gloriana.ui.rendering.tree.ParseFailureReason
import dev.marzahn.gloriana.ui.rendering.tree.RenderTree
import dev.marzahn.gloriana.ui.rendering.tree.RenderTreeResult
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.details_collapsed
import dev.marzahn.gloriana.ui.resources.details_expanded
import dev.marzahn.gloriana.ui.resources.render_error_html
import dev.marzahn.gloriana.ui.resources.task_done
import dev.marzahn.gloriana.ui.resources.task_not_done
import dev.marzahn.gloriana.ui.testing.allRenderedTexts
import dev.marzahn.gloriana.ui.testing.textLayoutOf
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class NativeMessageUiTest {
  @HeavyUi
  @Test
  fun gfmTaskListDrawsReadOnlyCheckboxesWithDoneAndNotDoneSemantics() = runComposeUiTest {
    val doneWord = runBlocking { getString(Res.string.task_done) }
    val notDoneWord = runBlocking { getString(Res.string.task_not_done) }
    setContent {
      GlorianaTheme(WidthClass.of(400.dp)) {
        Box(Modifier.size(360.dp, 400.dp)) {
          MessageBody(
            rendered = MessagePipeline.renderStandalone("- [x] Stamp the pass\n- [ ] Pay the ferryman"),
            style = GlorianaTheme.type.message,
            color = GlorianaTheme.colors.text,
          )
        }
      }
    }

    onNodeWithText("Stamp the pass").assertExists()
    onNodeWithText("Pay the ferryman").assertExists()
    onAllNodes(hasContentDescription(doneWord)).assertCountEquals(1)
    onAllNodes(hasContentDescription(notDoneWord)).assertCountEquals(1)
    onAllNodes(hasClickAction()).assertCountEquals(0)
    onAllNodes(hasText("[x]", substring = true) or hasText("[ ]", substring = true)).assertCountEquals(0)
  }

  @HeavyUi
  @Test
  fun detailsBlockHonoursOpenAttributeAndTogglesStateDescription() = runComposeUiTest {
    val collapsed = runBlocking { getString(Res.string.details_collapsed) }
    val expanded = runBlocking { getString(Res.string.details_expanded) }
    setContent {
      GlorianaTheme(WidthClass.of(400.dp)) {
        Box(Modifier.size(360.dp, 400.dp)) {
          MessageBody(
            rendered = MessagePipeline.renderStandalone(
              "<details><summary>Ledger note</summary><p>Hidden clause</p></details>",
            ),
            style = GlorianaTheme.type.message,
            color = GlorianaTheme.colors.text,
          )
        }
      }
    }

    val button = hasText("Ledger note") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
    onNode(button and hasStateDescription(collapsed)).assertExists()
    onAllNodes(hasText("Hidden clause")).assertCountEquals(0)

    onNode(button).performClick()
    waitForIdle()

    onNode(button and hasStateDescription(expanded)).assertExists()
    onNodeWithText("Hidden clause").assertExists()
  }

  @HeavyUi
  @Test
  fun fontSizeKeywordsDrawTheParentsOrTheMessagesSize() = runComposeUiTest {
    val message = """
      <p>message</p>
      <div style="font-size: 2em">
        <p>parent</p>
        <h1 style="font-size: inherit">heading inherit</h1>
        <pre style="font-size: unset">pre unset</pre>
        <h1 style="font-size: initial">heading initial</h1>
        <p style="font-size: initial">paragraph initial</p>
        <blockquote style="font-size: initial">quote initial</blockquote>
        <ul style="font-size: initial"><li>list initial</li></ul>
        <ul><li style="font-size: initial">item initial</li></ul>
        <pre style="font-size: initial">pre initial</pre>
        <table><tr><td style="font-size: initial">cell initial</td></tr></table>
        <table style="font-size: inherit"><tr><td>table inherit</td></tr></table>
        <details style="font-size: initial"><summary>summary initial</summary></details>
      </div>
    """.trimIndent()
    val tree = assertIs<RenderTreeResult.Parsed>(RenderTree.parseHtml(message)).tree
    setContent {
      GlorianaTheme(WidthClass.of(400.dp)) {
        NativeMessage(tree, onLinkClick = {}, Modifier.verticalScroll(rememberScrollState()))
      }
    }

    fun sizeOf(text: String) = textLayoutOf(text).layoutInput.style.fontSize
    listOf("heading inherit", "pre unset", "table inherit").forEach { assertEquals(sizeOf("parent"), sizeOf(it), it) }
    listOf("heading", "paragraph", "quote", "list", "item", "pre", "cell", "summary").forEach {
      assertEquals(sizeOf("message"), sizeOf("$it initial"), it)
    }
  }

  @HeavyUi
  @Test
  fun tier2SlotDefaultsToAsWrittenAndAcceptsCustomSlot() = runComposeUiTest {
    val webMessage = "<div style=\"display: grid;\">Grid panel</div>"
    var seenTier: Tier? = null
    setContent {
      GlorianaTheme(WidthClass.of(400.dp)) {
        Box(Modifier.size(360.dp, 400.dp)) {
          MessageBody(
            rendered = MessagePipeline.renderStandalone(webMessage),
            style = GlorianaTheme.type.message,
            color = GlorianaTheme.colors.text,
            webTier = { rendered ->
              seenTier = rendered.tier
              Text("Custom web slot")
            },
          )
        }
      }
    }

    onNodeWithText("Custom web slot").assertExists()
    assertEquals(Tier.Web, seenTier)
  }

  @HeavyUi
  @Test
  fun messageBodyShowsOnlyMessageContentWithNoDebugTierLabel() = runComposeUiTest {
    val nativeRendered = assertIs<RenderedMessage.Rendered>(MessagePipeline.renderStandalone("Hello **world**"))
    val webRendered = assertIs<RenderedMessage.Rendered>(
      MessagePipeline.renderStandalone("<div style=\"display: grid;\">Grid panel</div>"),
    )
    assertEquals(Tier.Native, nativeRendered.tier)
    assertEquals(Tier.Web, webRendered.tier)

    setContent {
      GlorianaTheme(WidthClass.of(400.dp)) {
        Column(Modifier.size(360.dp, 400.dp)) {
          MessageBody(
            rendered = nativeRendered,
            style = GlorianaTheme.type.message,
            color = GlorianaTheme.colors.text,
          )
          MessageBody(
            rendered = webRendered,
            style = GlorianaTheme.type.message,
            color = GlorianaTheme.colors.text,
            webTier = { Text("Grid panel") },
          )
        }
      }
    }

    assertEquals(listOf("Hello world", "Grid panel"), allRenderedTexts())
  }

  @HeavyUi
  @Test
  fun tappingLinkWithoutCallbackDoesNotOpenUriHandler() = runComposeUiTest {
    val opened = mutableListOf<String>()
    val spy = object : UriHandler {
      override fun openUri(uri: String) {
        opened += uri
      }
    }
    setContent {
      CompositionLocalProvider(LocalUriHandler provides spy, LocalMessageLinkTap provides {}) {
        GlorianaTheme(WidthClass.of(400.dp)) {
          Box(Modifier.size(360.dp, 200.dp)) {
            MessageBody(
              rendered = MessagePipeline.renderStandalone("""<a href="https://example.org">Visit harbour</a>"""),
              style = GlorianaTheme.type.message,
              color = GlorianaTheme.colors.text,
            )
          }
        }
      }
    }

    onNodeWithText("Visit harbour", substring = true).performClick()
    waitForIdle()

    assertEquals(emptyList(), opened)
  }

  @Test
  fun bodyRenderingProducesRealPipelineHtmlHash() {
    val rendered = assertIs<RenderedMessage.Rendered>(MessagePipeline.renderStandalone("Hello **world**"))
    assertEquals(64, rendered.htmlHash.length)
  }

  @HeavyUi
  @Test
  fun failedRenderShowsRawTextAndErrorLine() = runComposeUiTest {
    val errorLine = runBlocking { getString(Res.string.render_error_html) }
    setContent {
      GlorianaTheme(WidthClass.of(400.dp)) {
        Box(Modifier.size(360.dp, 200.dp)) {
          MessageBody(
            rendered = RenderedMessage.Failed(RenderFailure.ParseFailed(ParseFailureReason.Malformed), "<div>bad"),
            style = GlorianaTheme.type.message,
            color = GlorianaTheme.colors.text,
          )
        }
      }
    }

    onNodeWithText("<div>bad").assertExists()
    onNodeWithText(errorLine).assertExists()
  }

  @HeavyUi
  @Test
  fun streamingCursorSitsAtEndOfTrailingListNotEarlierParagraph() = runComposeUiTest {
    var accent = Color.Unspecified
    val listLast = listOf("Intro paragraph.", "", "- First item", "- Second item").joinToString("\n")
    setContent {
      GlorianaTheme(WidthClass.of(400.dp), reducedMotion = true) {
        accent = GlorianaTheme.colors.accent
        Box(Modifier.size(360.dp, 300.dp)) {
          MessageBody(
            rendered = MessagePipeline.renderStandalone(listLast),
            style = GlorianaTheme.type.message,
            color = GlorianaTheme.colors.text,
            writing = true,
          )
        }
      }
    }
    waitForIdle()
    val introBounds = onNodeWithText("Intro paragraph.", substring = true).getUnclippedBoundsInRoot()
    val secondBounds = onNodeWithText("Second item", substring = true).getUnclippedBoundsInRoot()
    val pixels = onRoot().captureToImage().toPixelMap()
    val accentYs = (0 until pixels.height).filter { y ->
      (0 until pixels.width).any { x ->
        val px = pixels[x, y]
        abs(px.red - accent.red) < 0.08f && abs(px.green - accent.green) < 0.08f && abs(px.blue - accent.blue) < 0.08f
      }
    }
    assertTrue(accentYs.isNotEmpty(), "expected streaming cursor pixels")
    val cursorTopDp = with(density) { accentYs.first().toDp() }
    assertTrue(
      cursorTopDp >= secondBounds.top,
      "cursor top $cursorTopDp should sit at Second item ($secondBounds), not Intro ($introBounds)",
    )
  }
}
