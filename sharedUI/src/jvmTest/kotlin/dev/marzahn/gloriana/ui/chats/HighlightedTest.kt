package dev.marzahn.gloriana.ui.chats

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.sp
import dev.marzahn.gloriana.ui.rendering.native.NativeBlock
import dev.marzahn.gloriana.ui.rendering.native.NativeTextConfig
import dev.marzahn.gloriana.ui.rendering.native.TextPaint
import dev.marzahn.gloriana.ui.rendering.native.buildNativeText
import dev.marzahn.gloriana.ui.rendering.native.walkNativeTree
import dev.marzahn.gloriana.ui.rendering.tree.RenderTree
import dev.marzahn.gloriana.ui.rendering.tree.RenderTreeResult
import dev.marzahn.gloriana.ui.theme.Highlights
import dev.marzahn.gloriana.ui.testing.SentinelMono
import dev.marzahn.gloriana.ui.theme.LightLookColors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

private val Dialogue = Color(0xFF0000FF)
private val Narration = Color(0xFF808080)
private val Colours = Highlights(dialogue = Dialogue, narration = Narration)

class HighlightedTest {
  private class Look(val text: String, val color: Color?, val italic: Boolean)

  private fun highlightedTree(markdown: String): AnnotatedString {
    val tree = assertIs<RenderTreeResult.Parsed>(RenderTree.parseMarkdown(markdown)).tree
    val block = assertIs<NativeBlock.TextBlock>(walkNativeTree(tree).first())
    return buildNativeText(
      inlines = block.inlines,
      config = NativeTextConfig(
        colors = LightLookColors,
        paint = TextPaint(LightLookColors.text, LightLookColors.raised),
        messageFontSize = 16.sp,
        highlights = Colours,
        opensInBrowser = "Opens in browser",
        taskDone = "Done",
        taskNotDone = "Not done",
        onLinkClick = {},
        mono = SentinelMono,
      ),
    ).text
  }

  private fun AnnotatedString.lookOf(part: String): Look {
    val start = text.indexOf(part)
    val styles = spanStyles.filter { it.start <= start && start + part.length <= it.end }.map { it.item }
    val color = styles.lastOrNull { it.color != Color.Unspecified }?.color
    return Look(part, color, styles.any { it.fontStyle == FontStyle.Italic })
  }

  private fun assertLook(shown: AnnotatedString, part: String, color: Color?, italic: Boolean) {
    val look = shown.lookOf(part)
    assertEquals(color to italic, look.color to look.italic, """the look of "$part" in "${shown.text}"""")
  }

  @Test
  fun dialogueKeepsItsStraightOrCurlyQuotesAndTakesTheDialogueColour() {
    val shown = highlightedTree("She said \"Stay.\" Then “Go.”")

    assertEquals("She said \"Stay.\" Then “Go.”", shown.text)
    assertLook(shown, "\"Stay.\"", Dialogue, italic = false)
    assertLook(shown, "“Go.”", Dialogue, italic = false)
    assertLook(shown, "She said", null, italic = false)
  }

  @Test
  fun qElementTakesTheDialogueColourWithCurlyQuotes() {
    val shown = highlightedTree("She said <q>Stay.</q> Then left.")

    assertEquals("She said “Stay.” Then left.", shown.text)
    assertLook(shown, "“Stay.”", Dialogue, italic = false)
    assertLook(shown, "She said", null, italic = false)
  }

  @Test
  fun narrationDropsItsAsterisksAndIsItalicInTheNarrationColour() {
    val shown = highlightedTree("*She waits.* Then nothing.")

    assertEquals("She waits. Then nothing.", shown.text)
    assertLook(shown, "She waits.", Narration, italic = true)
    assertLook(shown, "Then nothing.", null, italic = false)
  }

  @Test
  fun aQuoteInsideNarrationTakesTheDialogueColourAndKeepsTheItalics() {
    val shown = highlightedTree("*She whispers \"now\" and goes.*")

    assertEquals("She whispers \"now\" and goes.", shown.text)
    assertLook(shown, "\"now\"", Dialogue, italic = true)
    assertLook(shown, "and goes.", Narration, italic = true)
  }

  @Test
  fun anUnclosedMarkShowsAsWrittenAndPlain() {
    listOf("*She starts to", "\"Wait, I", "“Wait").forEach { written ->
      val shown = highlightedTree(written)

      assertEquals(written, shown.text)
      assertEquals(emptyList(), shown.spanStyles)
    }
  }

  @Test
  fun doubleAsterisksAreNotNarration() {
    val shown = highlightedTree("**loud** and *soft*")

    assertEquals("loud and soft", shown.text)
    assertLook(shown, "loud", null, italic = false)
    assertLook(shown, "soft", Narration, italic = true)
  }
}
