package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.height
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_add
import dev.marzahn.gloriana.ui.resources.ic_arrow_back_tight
import dev.marzahn.gloriana.ui.resources.ic_close_20
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class IconButtonIconSizeTest {
  @Test
  fun `icons are drawn at their button's size, whatever their file's size`() = runComposeUiTest {
    var buttonSize by mutableStateOf(ButtonSize.XS)
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        Row {
          GlorianaIconButton(Res.drawable.ic_close_20, "20 dp file", {}, size = buttonSize.minHeight)
          GlorianaIconButton(Res.drawable.ic_add, "24 dp file", {}, size = buttonSize.minHeight)
          GlorianaIconToggle(Res.drawable.ic_close_20, "toggle", false, {}, size = buttonSize.minHeight)
          GlorianaIconButton(Res.drawable.ic_arrow_back_tight, "cropped file", {}, size = buttonSize.minHeight)
        }
      }
    }
    fun iconHeight(description: String) =
      onNodeWithContentDescription(description, useUnmergedTree = true).getBoundsInRoot().height

    val heights = listOf(ButtonSize.XS, ButtonSize.S).map { candidateSize ->
      buttonSize = candidateSize
      waitForIdle()
      val height = iconHeight("20 dp file")
      listOf("24 dp file", "toggle", "cropped file").forEach { other ->
        assertEquals(height, iconHeight(other), "$other at $candidateSize")
      }
      height
    }
    assertTrue(heights[0] < heights[1])
  }
}
