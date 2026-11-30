package dev.marzahn.gloriana.ui.testing

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import kotlin.test.assertEquals

fun assertCodeAlone(text: AnnotatedString, code: String) {
  val span = text.spanStyles.single()
  assertEquals(FontFamily.Monospace, span.item.fontFamily)
  assertEquals(code, text.text.substring(span.start, span.end))
}
