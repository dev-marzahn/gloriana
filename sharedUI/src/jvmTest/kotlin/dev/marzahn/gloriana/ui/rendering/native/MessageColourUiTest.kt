package dev.marzahn.gloriana.ui.rendering.native

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.characters.fields.FieldBlock
import dev.marzahn.gloriana.ui.characters.fields.FieldText
import dev.marzahn.gloriana.ui.characters.fields.parseFieldMarkup
import dev.marzahn.gloriana.ui.rendering.tree.RenderTree
import dev.marzahn.gloriana.ui.rendering.tree.RenderTreeResult
import dev.marzahn.gloriana.ui.testing.GRAPHIC_CONTRAST
import dev.marzahn.gloriana.ui.testing.assertAtLeast
import dev.marzahn.gloriana.ui.testing.contrastBetween
import dev.marzahn.gloriana.ui.testing.textLayoutOf
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

@OptIn(ExperimentalTestApi::class)
class MessageColourUiTest {
  @HeavyUi
  @Test
  fun aColourOnABoxReachesTheTextInsideIt() = runComposeUiTest {
    val message = """
      <blockquote style="color: blue"><p>quote</p></blockquote>
      <ul style="color: blue"><li>list</li></ul>
      <ul><li style="color: blue">item</li></ul>
      <details open style="color: blue"><summary>summary</summary><p>section</p></details>
      <table style="color: blue"><tr><td>cell</td></tr></table>
    """.trimIndent()
    val tree = parsed(message)
    setContent {
      GlorianaTheme(WidthClass.of(400.dp)) {
        NativeMessage(tree, onLinkClick = {}, panel = Color.White)
      }
    }

    listOf("quote", "list", "item", "summary", "section", "cell").forEach {
      assertEquals(Color.Blue, textLayoutOf(it).layoutInput.style.color, it)
    }
  }

  @HeavyUi
  @Test
  fun aSectionsArrowIsReadableOnTheMessagesFill() = runComposeUiTest {
    val fills = listOf(
      false to "background-color: #111827; color: #f9fafb",
      true to "background-color: #f9fafb; color: #111827",
    )
    setContent {
      Column {
        fills.forEach { (dark, style) ->
          val tree = parsed("""<details style="$style"><summary>Notes</summary><p>x</p></details>""")
          GlorianaTheme(WidthClass.of(400.dp), dark = dark) { NativeMessage(tree, onLinkClick = {}) }
        }
      }
    }

    fills.forEachIndexed { index, (_, style) ->
      val row = onAllNodes(hasClickAction())[index].captureToImage().toPixelMap()
      val ground = row[row.width - 1, row.height / 2]
      val arrow = with(density) { row.width - 32.dp.roundToPx() until row.width - 12.dp.roundToPx() }
      val strongest = arrow.maxOf { x -> (0 until row.height).maxOf { y -> contrastBetween(row[x, y], ground) } }
      assertAtLeast(style, strongest, GRAPHIC_CONTRAST)
    }
  }

  private fun parsed(html: String): RenderTree = assertIs<RenderTreeResult.Parsed>(RenderTree.parseHtml(html)).tree

  @HeavyUi
  @Test
  fun aSeeThroughColourInAFieldIsDrawnSeeThroughWhenItReads() = runComposeUiTest {
    val fields = listOf("0.7", "0.1").map { alpha ->
      val markup = """before <span style="color: rgba(127, 29, 29, $alpha)">at $alpha</span>"""
      assertIs<FieldBlock.Paragraph>(parseFieldMarkup(markup).single()).inlines
    }
    setContent {
      GlorianaTheme(WidthClass.of(400.dp)) {
        Column { fields.forEach { FieldText(it, GlorianaTheme.type.message, panel = Color.White) } }
      }
    }

    val drawn = listOf("0.7", "0.1").map { alpha ->
      textLayoutOf("before at $alpha").layoutInput.text.spanStyles.single().item.color.alpha
    }
    assertEquals(listOf(Color.Black.copy(alpha = 0.7f).alpha, 1f), drawn)
  }
}
