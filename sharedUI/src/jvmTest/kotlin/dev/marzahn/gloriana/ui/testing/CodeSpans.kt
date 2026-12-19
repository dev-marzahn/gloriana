package dev.marzahn.gloriana.ui.testing

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.platform.SystemFont
import kotlin.test.assertEquals

@OptIn(ExperimentalTextApi::class)
val SentinelMono: FontFamily = FontFamily(SystemFont("Gloriana Sentinel Mono"))

fun assertCodeAlone(text: AnnotatedString, code: String, mono: FontFamily) {
  val span = text.spanStyles.single()
  assertEquals(mono, span.item.fontFamily)
  assertEquals(code, text.text.substring(span.start, span.end))
}
