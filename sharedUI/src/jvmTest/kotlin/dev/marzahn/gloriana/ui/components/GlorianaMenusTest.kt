package dev.marzahn.gloriana.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_add_20
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

private const val CHANNEL_TOLERANCE = 0.02f
private const val ITEM = "Rename"
private const val PLACEHOLDER = "Pick one"

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class GlorianaMenusTest {
  @Test
  fun aMenuIsOutlinedInBorderStrongInLight() = runComposeUiTest { assertOutlined(dark = false) }

  @Test
  fun aMenuIsOutlinedInBorderStrongInDark() = runComposeUiTest { assertOutlined(dark = true) }

  @Test
  fun aDropdownFieldsMenuIsOutlinedInBorderStrongInLight() = runComposeUiTest { assertFieldOutlined(dark = false) }

  @Test
  fun aDropdownFieldsMenuIsOutlinedInBorderStrongInDark() = runComposeUiTest { assertFieldOutlined(dark = true) }

  private fun ComposeUiTest.assertOutlined(dark: Boolean) {
    val outline = showInTheme(dark) {
      GlorianaMenu(expanded = true, onDismiss = {}, items = listOf(MenuItem(ITEM, Res.drawable.ic_add_20, {})))
    }
    assertSidesAre(outline)
  }

  private fun ComposeUiTest.assertFieldOutlined(dark: Boolean) {
    val outline = showInTheme(dark) {
      GlorianaDropdownField(null, listOf(ITEM), { it }, {}, placeholder = PLACEHOLDER)
    }
    onNode(hasText(PLACEHOLDER)).performClick()
    waitForIdle()
    assertSidesAre(outline)
  }

  private fun ComposeUiTest.showInTheme(dark: Boolean, content: @Composable () -> Unit): () -> Color {
    var outline = Color.Unspecified
    setContent {
      GlorianaTheme(WidthClass.of(400.dp), dark = dark) {
        outline = GlorianaTheme.colors.borderStrong
        content()
      }
    }
    waitForIdle()
    return { outline }
  }

  private fun ComposeUiTest.assertSidesAre(expected: () -> Color) {
    val outline = expected()
    val pixels = onNode(hasText(ITEM) and hasClickAction()).captureToImage().toPixelMap()
    val middle = pixels.height / 2
    val edges = listOf(pixels[0, middle], pixels[pixels.width - 1, middle])
    assertTrue(edges.all { it.near(outline) }, "the menu's sides are $edges, expected the outline $outline")
  }

  private fun Color.near(other: Color) =
    abs(red - other.red) <= CHANNEL_TOLERANCE &&
      abs(green - other.green) <= CHANNEL_TOLERANCE &&
      abs(blue - other.blue) <= CHANNEL_TOLERANCE
}
