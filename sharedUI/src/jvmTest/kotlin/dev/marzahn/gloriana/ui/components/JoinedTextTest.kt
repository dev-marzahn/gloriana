package dev.marzahn.gloriana.ui.components

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.testing.HeavyUi
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class JoinedTextTest {
  @Test
  fun listsJoinWithTheLanguagesPatterns() = runComposeUiTest {
    val expected = mapOf(
      emptyList<String>() to "",
      listOf("Ada") to "Ada",
      listOf("Ada", "Bo") to "Ada and Bo",
      listOf("Ada", "Bo", "Cy") to "Ada, Bo and Cy",
      listOf("A", "B", "C", "D") to "A, B, C and D",
    )
    val joined = mutableMapOf<List<String>, String>()
    setContent { expected.keys.forEach { parts -> joined[parts] = joinedAsList(parts) } }
    waitForIdle()

    assertEquals(expected, joined)
  }
}
