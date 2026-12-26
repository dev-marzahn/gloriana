package dev.marzahn.gloriana.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import dev.marzahn.gloriana.ui.theme.FocusRingExtent
import kotlin.math.abs
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.onTab(label: String): SemanticsNodeInteraction =
  onNode(hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))

@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.tabBounds(label: String): DpRect = onTab(label).getBoundsInRoot()

@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.assertFocusShowsWholeOutline(control: SemanticsNodeInteraction, viewportWidth: Dp) {
  control.requestFocus()
  waitForIdle()
  val bounds = control.getUnclippedBoundsInRoot()
  assertTrue(
    bounds.left >= FocusRingExtent && bounds.right <= viewportWidth - FocusRingExtent,
    "The outline around $bounds is cut by the edges of its $viewportWidth row",
  )
}

internal fun Color.isCloseTo(other: Color, tolerance: Float = 0.04f): Boolean =
  abs(red - other.red) < tolerance &&
    abs(green - other.green) < tolerance &&
    abs(blue - other.blue) < tolerance &&
    abs(alpha - other.alpha) < tolerance
