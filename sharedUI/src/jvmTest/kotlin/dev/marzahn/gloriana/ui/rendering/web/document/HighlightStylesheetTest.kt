package dev.marzahn.gloriana.ui.rendering.web.document

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import dev.marzahn.gloriana.ui.theme.Highlights
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HighlightStylesheetTest {
  private val look = HighlightLook(dialogueArgb = 0xFF9E1F58.toInt(), narrationArgb = 0xFF5A524C.toInt())
  private val css = HighlightStylesheet.css(look)

  private fun rules(): List<Pair<String, String>> = css.split('}')
    .filter { it.isNotBlank() }
    .map { it.substringBefore('{') to it.substringAfter('{') }

  @Test
  fun `every highlight rule has zero specificity so a message's own css wins`() {
    val selectors = rules().map { it.first }

    assertTrue(selectors.isNotEmpty())
    selectors.forEach { selector -> assertTrue(selector.startsWith(":where("), selector) }
  }

  @Test
  fun `narration is italic in its colour and dialogue takes the dialogue colour`() {
    val bySelector = rules().toMap()

    assertEquals("color:rgb(90,82,76);font-style:italic;", bySelector.getValue(":where(.gl-narration)"))
    assertEquals("color:rgb(158,31,88);", bySelector.getValue(":where(.gl-dialogue)"))
  }

  @Test
  fun `dialogue comes after narration so a quote inside narration takes the dialogue colour`() {
    val selectors = rules().map { it.first }

    assertTrue(selectors.indexOf(":where(.gl-dialogue)") > selectors.indexOf(":where(.gl-narration)"))
  }

  @Test
  fun `an author colour comes last and inherits so the author's colour wins over the highlight`() {
    val (selector, body) = rules().last()

    assertEquals(":where(.gl-authored)", selector)
    assertEquals("color:inherit;", body)
  }

  @Test
  fun `a highlight colour below 3 to 1 on the surface falls back to the text colour`() {
    val surface = Color.White
    val text = Color(0xFF1B1B1B)
    val faint = Highlights(dialogue = Color(0xFFFAFAFA), narration = Color(0xFF5A524C))

    val resolved = HighlightLook.of(faint, surface, text)

    assertEquals(text.toArgb(), resolved.dialogueArgb)
    assertEquals(Color(0xFF5A524C).toArgb(), resolved.narrationArgb)
  }
}
