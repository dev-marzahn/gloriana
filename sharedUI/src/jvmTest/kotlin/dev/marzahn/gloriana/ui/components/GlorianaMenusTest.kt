package dev.marzahn.gloriana.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_add_20
import dev.marzahn.gloriana.ui.resources.ic_delete
import dev.marzahn.gloriana.ui.testing.containsNear
import dev.marzahn.gloriana.ui.testing.near
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val ITEM = "Rename"
private const val PLACEHOLDER = "Pick one"
private val DividerSpace = 9.dp

@OptIn(ExperimentalTestApi::class)
class GlorianaMenusTest {
  @Test
  fun aMenuIsOutlinedInBorderStrongInLight() = runComposeUiTest { assertOutlined(dark = false) }

  @Test
  fun aMenuIsOutlinedInBorderStrongInDark() = runComposeUiTest { assertOutlined(dark = true) }

  @Test
  fun aDropdownFieldsMenuIsOutlinedInBorderStrongInLight() = runComposeUiTest { assertFieldOutlined(dark = false) }

  @Test
  fun aDropdownFieldsMenuIsOutlinedInBorderStrongInDark() = runComposeUiTest { assertFieldOutlined(dark = true) }

  @Test
  fun groupedMenusPlaceOneDividerBetweenNonEmptyGroupsAndSkipEmptyOnes() = runComposeUiTest {
    showInTheme(dark = false) {
      GlorianaGroupedMenu(
        expanded = true,
        onDismiss = {},
        groups = listOf(
          MenuGroup(emptyList()),
          MenuGroup(
            listOf(
              MenuItem("First", Res.drawable.ic_add_20, {}),
              MenuItem("Second", Res.drawable.ic_add_20, {}),
            ),
          ),
          MenuGroup(emptyList()),
          MenuGroup(listOf(MenuItem("Third", Res.drawable.ic_delete, {}, danger = true))),
          MenuGroup(emptyList()),
        ),
      )
    }
    val first = onNode(hasText("First") and hasClickAction()).getBoundsInRoot()
    val second = onNode(hasText("Second") and hasClickAction()).getBoundsInRoot()
    val third = onNode(hasText("Third") and hasClickAction()).getBoundsInRoot()

    assertEquals(0.dp, second.top - first.bottom)
    assertEquals(DividerSpace, third.top - second.bottom)
  }

  @Test
  fun aDangerMenuItemDrawsInDangerTextInLight() = runComposeUiTest { assertDangerColored(dark = false) }

  @Test
  fun aDangerMenuItemDrawsInDangerTextInDark() = runComposeUiTest { assertDangerColored(dark = true) }

  private fun ComposeUiTest.assertDangerColored(dark: Boolean) {
    var danger = Color.Unspecified
    setContent {
      GlorianaTheme(WidthClass.of(400.dp), dark = dark) {
        danger = GlorianaTheme.colors.dangerText
        GlorianaMenu(
          expanded = true,
          onDismiss = {},
          items = listOf(MenuItem("Delete", Res.drawable.ic_delete, {}, danger = true)),
        )
      }
    }
    waitForIdle()
    val pixels = onNode(hasText("Delete") and hasClickAction()).captureToImage().toPixelMap()
    assertTrue(pixels.containsNear(danger), "expected dangerText $danger pixels in Delete menu row")
  }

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
}
