package dev.marzahn.gloriana.ui.components

import androidx.compose.ui.text.AnnotatedString
import dev.marzahn.gloriana.ui.testing.SentinelMono
import dev.marzahn.gloriana.ui.testing.assertCodeAlone
import kotlin.test.Test
import kotlin.test.assertEquals

class CodeInCopyTest {
  private fun code(text: String) = code(text, SentinelMono)

  @Test
  fun theCodeAloneIsSetInMonospace() {
    val template = "Sends ${slot(0)}. Turn it off if the host refuses it."
    val text = spliced(template, listOf(code("stream_options.include_usage")))

    assertEquals("Sends stream_options.include_usage. Turn it off if the host refuses it.", text.text)
    assertCodeAlone(text, "stream_options.include_usage", SentinelMono)
  }

  @Test
  fun aTranslationThatMovesTheCodeKeepsItWhole() {
    val text = spliced("${slot(0)} entfernt einen Schlüssel.", listOf(code("null")))

    assertEquals("null entfernt einen Schlüssel.", text.text)
    assertEquals(0 until 4, text.spanStyles.single().let { it.start until it.end })
  }

  @Test
  fun aSentenceCarriesTheCodeOfThePartsItWraps() {
    val reason = spliced("${slot(0)} in the custom body isn't true or false", listOf(code("stream")))
    val sentence = spliced("${slot(0)} ${slot(1)}", listOf(reason, AnnotatedString("Fix it, then try again.")))

    assertEquals("stream in the custom body isn't true or false Fix it, then try again.", sentence.text)
    assertEquals(0 until 6, sentence.spanStyles.single().let { it.start until it.end })
  }
}
