package dev.marzahn.gloriana.ui.characters.fields

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import dev.marzahn.gloriana.ui.testing.SentinelMono
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CodeBlockStyleTest {
  @Test
  fun `a code block is sized in sp from the reading size, never in em that Android resolves against its own default`() {
    val reading = TextStyle(fontSize = 16.sp, lineHeight = 25.sp)
    val style = codeBlockStyle(reading, SentinelMono)
    assertTrue(style.fontSize.isSp)
    assertTrue(style.fontSize < reading.fontSize, "code at ${style.fontSize}, reading text at ${reading.fontSize}")
    assertEquals(reading.lineHeight, style.lineHeight)
    assertEquals(SentinelMono, style.fontFamily)
  }
}
