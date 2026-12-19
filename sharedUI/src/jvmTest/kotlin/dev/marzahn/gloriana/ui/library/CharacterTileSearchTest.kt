package dev.marzahn.gloriana.ui.library

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class CharacterTileSearchTest {
  @Test
  fun theMatchedPartOfANameKeepsThePictureLabelColourAndIsStillMarked() = runComposeUiTest {
    val tile = CharacterTile(Uuid.random(), "Aria Moonwhisper", avatarPath = null)
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        CharacterTileView(tile, selected = false, PhoneTile, onClick = {}, Modifier.width(160.dp), searchQuery = "moon")
      }
    }

    val shown = onNodeWithText(tile.name, useUnmergedTree = true).fetchSemanticsNode()
      .config[SemanticsProperties.Text].single()
    val match = shown.spanStyles.single()
    assertEquals("Moon", shown.text.substring(match.start, match.end))
    assertEquals(Color.Unspecified, match.item.color, "the match must keep the label's on-picture colour")
    assertEquals(FontWeight.Bold, match.item.fontWeight, "the match must stay bold")
    assertEquals(TextDecoration.Underline, match.item.textDecoration, "the match must stay underlined")
  }
}
