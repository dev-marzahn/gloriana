package dev.marzahn.gloriana.ui.chats

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import dev.marzahn.gloriana.ui.theme.Highlights
import kotlin.test.Test
import kotlin.test.assertEquals

private val Dialogue = Color(0xFF0000FF)
private val Narration = Color(0xFF808080)
private val Colours = Highlights(dialogue = Dialogue, narration = Narration)

class HighlightedTest {
  private class Look(val text: String, val color: Color?, val italic: Boolean)

  private fun AnnotatedString.lookOf(part: String): Look {
    val start = text.indexOf(part)
    val styles = spanStyles.filter { it.start <= start && start + part.length <= it.end }.map { it.item }
    val color = styles.lastOrNull { it.color != Color.Unspecified }?.color
    return Look(part, color, styles.any { it.fontStyle == FontStyle.Italic })
  }

  private fun assertLook(shown: AnnotatedString, part: String, color: Color?, italic: Boolean) {
    val look = shown.lookOf(part)
    assertEquals(color to italic, look.color to look.italic, "the look of \"$part\" in \"${shown.text}\"")
  }

  @Test
  fun dialogueKeepsItsStraightOrCurlyQuotesAndTakesTheDialogueColour() {
    val shown = highlighted("She said \"Stay.\" Then “Go.”", Colours)

    assertEquals("She said \"Stay.\" Then “Go.”", shown.text)
    assertLook(shown, "\"Stay.\"", Dialogue, italic = false)
    assertLook(shown, "“Go.”", Dialogue, italic = false)
    assertLook(shown, "She said", null, italic = false)
  }

  @Test
  fun narrationDropsItsAsterisksAndIsItalicInTheNarrationColour() {
    val shown = highlighted("*She waits.* Then nothing.", Colours)

    assertEquals("She waits. Then nothing.", shown.text)
    assertLook(shown, "She waits.", Narration, italic = true)
    assertLook(shown, "Then nothing.", null, italic = false)
  }

  @Test
  fun aQuoteInsideNarrationTakesTheDialogueColourAndKeepsTheItalics() {
    val shown = highlighted("*She whispers \"now\" and goes.*", Colours)

    assertEquals("She whispers \"now\" and goes.", shown.text)
    assertLook(shown, "\"now\"", Dialogue, italic = true)
    assertLook(shown, "and goes.", Narration, italic = true)
  }

  @Test
  fun anUnclosedMarkShowsAsWrittenAndPlain() {
    listOf("*She starts to", "\"Wait, I", "“Wait").forEach { written ->
      val shown = highlighted(written, Colours)

      assertEquals(written, shown.text)
      assertEquals(emptyList(), shown.spanStyles)
    }
  }

  @Test
  fun aMarkClosedOnlyAfterABlankLineStaysAsWritten() {
    listOf("*one\n\ntwo*", "*one\r\n\r\ntwo*", "*one\n \ntwo*", "\"one\n\t\ntwo\"").forEach { written ->
      val shown = highlighted(written, Colours)

      assertEquals(written, shown.text)
      assertEquals(emptyList(), shown.spanStyles, "spans in ${written.replace("\n", "\\n")}")
    }
  }

  @Test
  fun aHighlightAcrossAnImageKeepsItsLookOnEitherSide() {
    val message = splitMessage("*She holds up ![a map](map.png) and smiles.*")
    val parts = message.parts.filterIsInstance<MessagePart.Words>()

    val before = message.highlightedWords(parts.first().range, Colours)
    val after = message.highlightedWords(parts.last().range, Colours)

    assertEquals("She holds up", before.text)
    assertLook(before, "She holds up", Narration, italic = true)
    assertEquals("and smiles.", after.text)
    assertLook(after, "and smiles.", Narration, italic = true)
  }

  @Test
  fun marksInsideImageMarkupPairWithNothing() {
    val text = "*waves* ![](https://h/a*b.png) She *smiles* softly. <img src=\"u.png\" alt='a \"b'> \"Hi,\" she says."
    val message = splitMessage(text)
    val parts = message.parts.filterIsInstance<MessagePart.Words>()

    val between = message.highlightedWords(parts[1].range, Colours)
    val last = message.highlightedWords(parts.last().range, Colours)

    assertEquals("She smiles softly.", between.text)
    assertLook(between, "She", null, italic = false)
    assertLook(between, "smiles", Narration, italic = true)
    assertEquals("\"Hi,\" she says.", last.text)
    assertLook(last, "\"Hi,\"", Dialogue, italic = false)
    assertLook(last, "she says.", null, italic = false)
  }

  @Test
  fun doubleAsterisksAreNotNarration() {
    val shown = highlighted("**loud** and *soft*", Colours)

    assertEquals("**loud** and soft", shown.text)
    assertLook(shown, "**loud**", null, italic = false)
    assertLook(shown, "soft", Narration, italic = true)
  }
}
