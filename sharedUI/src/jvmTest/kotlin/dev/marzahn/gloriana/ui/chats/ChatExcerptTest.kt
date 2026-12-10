package dev.marzahn.gloriana.ui.chats

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val IMAGE = "Image"

class ChatExcerptTest {
  private fun excerpt(text: String) = excerptOf(text).joinToString(" ") { part ->
    when (part) {
      is ExcerptPart.Words -> part.text
      ExcerptPart.Image -> IMAGE
    }
  }

  private val almostFull = "a".repeat(EXCERPT_GRAPHEME_CLUSTERS - 1)

  @Test
  fun textOfOnlyUnicodeSpacesOrLoneNarrationMarksHasNoExcerpt() {
    assertTrue(excerptOf(" 　 ").isEmpty())
    assertTrue(excerptOf("* *").isEmpty())
    assertTrue(excerptOf("* *\n\n* *").isEmpty())
  }

  @Test
  fun anImageCountsAsOneGraphemeClusterOfTheCut() {
    val parts = excerptOf("a".repeat(EXCERPT_GRAPHEME_CLUSTERS - 2) + " ![x](x.png) after")

    assertEquals(
      listOf(ExcerptPart.Words("a".repeat(EXCERPT_GRAPHEME_CLUSTERS - 2)), ExcerptPart.Image),
      parts,
    )
  }

  @Test
  fun narrationLosesItsAsterisksAndDialogueKeepsItsQuotes() {
    assertEquals("She smiles. \"Hello,\" she says.", excerpt("*She smiles.* \"Hello,\" she says."))
  }

  @Test
  fun otherMarkupReadsAsWritten() {
    assertEquals("A **bold** move and a lone * star", excerpt("A **bold** move and a lone * star"))
  }

  @Test
  fun eachImageReadsImage() {
    assertEquals(
      "Look Image and Image here",
      excerpt("Look ![a cat](https://example.com/cat.png) and <img src=\"https://example.com/dog.png\"> here"),
    )
  }

  @Test
  fun lineBreaksAndRunsOfWhiteSpaceFoldToOneSpaceTrimmed() {
    assertEquals("Line one line two", excerpt("  \n Line one\n\n   line\ttwo \r\n"))
  }

  @Test
  fun aShortMessageIsWhole() {
    assertEquals("Hello there", excerpt("Hello there"))
  }

  @Test
  fun aLongMessageStopsAtTwoHundredGraphemeClusters() {
    val long = "b".repeat(EXCERPT_GRAPHEME_CLUSTERS * 5)

    assertEquals("b".repeat(EXCERPT_GRAPHEME_CLUSTERS), excerpt(long))
  }

  @Test
  fun theCutNeverSplitsAnEmojiSequence() {
    val family = "👨‍👩‍👧"

    assertEquals(almostFull + family, excerpt(almostFull + family + "after"))
  }

  @Test
  fun theCutNeverSplitsAFlag() {
    val germany = "🇩🇪"
    val france = "🇫🇷"

    assertEquals(almostFull + germany, excerpt(almostFull + germany + france))
  }

  @Test
  fun theCutNeverSplitsACombiningMark() {
    val accented = "é"

    assertEquals(almostFull + accented, excerpt(almostFull + accented + "x"))
  }

  @Test
  fun htmlStyledScriptedAndEjsMessagesShowOnlyTheirText() {
    val htmlAndScript =
      """<div id="js-panel" style="color:red"><p>Status: <b>Online</b></p><script>alert('x')</script></div>"""
    val styled =
      """<style>@font-face { font-family: X; }</style><div class="card"><h3>Harbour</h3><p>Fog lifts.</p></div>"""
    val ejs =
      "<% const watchLabel = 'first'; %>Welcome, User. <%= '{{' + 'char}}' %> stands watch."
    val brokenEjs = "<% if (true { %>Unclosed EJS condition in greeting."

    assertEquals("Status: Online", excerpt(htmlAndScript))
    assertEquals("Harbour Fog lifts.", excerpt(styled))
    assertEquals("Welcome, User. stands watch.", excerpt(ejs))
    assertEquals("Unclosed EJS condition in greeting.", excerpt(brokenEjs))
  }

  @Test
  fun deeplyNestedHtmlStillStripsAllTags() {
    val depth = 50
    val nested = "<div>".repeat(depth) + "Deep <b>harbour</b> text" + "</div>".repeat(depth)

    assertEquals("Deep harbour text", excerpt(nested))
  }
}
