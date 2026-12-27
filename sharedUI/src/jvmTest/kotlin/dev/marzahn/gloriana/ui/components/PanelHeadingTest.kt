package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_hub
import dev.marzahn.gloriana.ui.testing.assertOn
import dev.marzahn.gloriana.ui.testing.near
import dev.marzahn.gloriana.ui.testing.text
import dev.marzahn.gloriana.ui.testing.textLayoutOf
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.LightLookColors
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private val PhoneHeadingWidth = 380.dp
private const val LARGEST_TEXT = 2f
private const val INK_CONTRAST = 0.3f
private val Headings = listOf("Lorebooks" to PanelAudience.Model, "Card details" to PanelAudience.Private)

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class PanelHeadingTest {
  @Test
  fun atTheLargestTextATagThatDoesNotFitMovesUnderTheTitleWhichBreaksOnlyBetweenWords() =
    runSkikoComposeUiTest(Size(PhoneHeadingWidth.value, 600f), Density(1f, fontScale = LARGEST_TEXT)) {
      showHeadings()

      Headings.forEach { (title, audience) ->
        assertTrue(breaksOnlyBetweenWords(title), "\"$title\" breaks inside a word")
        val titleBounds = boundsOf(title)
        val tagBounds = boundsOf(text(audience.tag))
        assertTrue(tagBounds.top >= titleBounds.bottom, "the tag under \"$title\" overlaps it")
        assertTrue(tagBounds.left >= titleBounds.left, "the tag under \"$title\" starts before it")
      }
      assertEquals(boundsOf("Lorebooks").left, boundsOf(text(PanelAudience.Model.tag)).left)
    }

  @Test
  fun atOrdinaryTextTheTagEndsTheTitlesLine() =
    runSkikoComposeUiTest(Size(PhoneHeadingWidth.value, 600f), Density(1f)) {
      showHeadings()

      Headings.forEach { (title, audience) ->
        assertEquals(1, textLayoutOf(title).lineCount, "\"$title\" wraps")
        val titleBounds = boundsOf(title)
        val tagBounds = boundsOf(text(audience.tag))
        assertTrue(tagBounds.top < titleBounds.bottom && tagBounds.left >= titleBounds.right, "\"$title\" stacks")
        assertEquals(PhoneHeadingWidth, tagBounds.right, "the tag beside \"$title\" doesn't end the line")
      }
    }

  @Test
  fun theIconIsCentredOnTheTitlesCapitalsAtOrdinaryAndLargestText() {
    listOf(1f, LARGEST_TEXT).forEach { fontScale ->
      runSkikoComposeUiTest(Size(PhoneHeadingWidth.value, 100f), Density(1f, fontScale)) {
        setContent {
          GlorianaTheme(WidthClass.Compact, dark = false) {
            Box(Modifier.fillMaxSize().background(GlorianaTheme.colors.canvas)) {
              PanelHeading(Res.drawable.ic_hub, "HEH")
            }
          }
        }
        val pixels = onRoot().captureToImage().toPixelMap()
        val titleStart = boundsOf("HEH").left.value.toInt()

        val icon = pixels.inkCentre(0 until titleStart)
        val capitals = pixels.inkCentre(titleStart until pixels.width)

        assertOn(capitals.dp, icon.dp, "the icon's centre at $fontScale text")
      }
    }
  }

  private fun PixelMap.inkCentre(columns: IntRange): Float {
    val ground = LightLookColors.canvas
    val inked = (0 until height).filter { y -> columns.any { x -> !this[x, y].near(ground, INK_CONTRAST) } }
    return (inked.first() + inked.last() + 1) / 2f
  }

  private fun ComposeUiTest.showHeadings() {
    setContent {
      GlorianaTheme(WidthClass.of(PhoneHeadingWidth)) {
        Column(Modifier.width(PhoneHeadingWidth)) {
          Headings.forEach { (title, audience) -> PanelHeading(Res.drawable.ic_hub, title, audience = audience) }
        }
      }
    }
    waitForIdle()
  }

  private fun ComposeUiTest.boundsOf(text: String): DpRect =
    onNodeWithText(text, useUnmergedTree = true).getBoundsInRoot()

  private fun ComposeUiTest.breaksOnlyBetweenWords(title: String): Boolean {
    val layout = textLayoutOf(title)
    return (0 until layout.lineCount - 1).all { line ->
      val end = layout.getLineEnd(line)
      title[end - 1].isWhitespace() || title[end].isWhitespace()
    }
  }
}
