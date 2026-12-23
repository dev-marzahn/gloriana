package dev.marzahn.gloriana.ui.chats

import kotlin.test.Test
import kotlin.test.assertEquals

class MessagePartsTest {
  private fun partsOf(text: String): List<Any> = splitMessage(text).parts.map { part ->
    when (part) {
      is MessagePart.Words -> text.substring(part.range)
      is MessagePart.Image -> part
    }
  }

  private fun image(url: String, alt: String) = MessagePart.Image(url, alt)

  @Test
  fun aMarkdownImageSplitsTheWordsAroundIt() {
    val text = listOf(
      "She shows a map.",
      """![The old map](https://maps.example/old.png "Map")""",
      "It is torn.",
    ).joinToString("\n\n")
    assertEquals(
      listOf("She shows a map.", image("https://maps.example/old.png", "The old map"), "It is torn."),
      partsOf(text),
    )
  }

  @Test
  fun anImgTagGivesItsSourceAndAltInEitherQuoteOrNone() {
    assertEquals(
      listOf(image("https://a.example/x.png", "A fox")),
      partsOf("""<img src="https://a.example/x.png" alt="A fox">"""),
    )
    assertEquals(
      listOf(image("data:image/png;base64,AAAA", "")),
      partsOf("<IMG alt='' src='data:image/png;base64,AAAA' />"),
    )
    assertEquals(listOf(image("b.png", "")), partsOf("<img src=b.png>"))
  }

  @Test
  fun anAltHoldingACloseAngleStaysOneImage() {
    assertEquals(
      listOf("Before", image("https://a.example/x.png", "a>b"), "after."),
      partsOf("""Before <img alt="a>b" src="https://a.example/x.png"> after."""),
    )
  }

  @Test
  fun imageMarkupInCodeStaysWords() {
    val text = "Write `![map](https://maps.example/a.png)` to show a map."
    assertEquals(listOf(text), partsOf(text))
  }

  @Test
  fun onlyTheWhiteSpaceBesideAnImageIsTrimmed() {
    assertEquals(
      listOf("  Indented line.", image("a.png", "A"), "Then more.\n"),
      partsOf(listOf("  Indented line.", "![A](a.png)", "Then more.\n").joinToString("\n\n")),
    )
  }

  @Test
  fun wordsWithoutImagesStayOnePart() {
    assertEquals(listOf("*Waves.* \"Hello.\""), partsOf("*Waves.* \"Hello.\""))
  }

  @Test
  fun anImageNotYetClosedStaysInTheWords() {
    assertEquals(listOf("Look: ![map](https://maps.ex"), partsOf("Look: ![map](https://maps.ex"))
  }

  @Test
  fun anEmptyMessageHasNoParts() {
    assertEquals(emptyList(), partsOf(""))
  }
}
