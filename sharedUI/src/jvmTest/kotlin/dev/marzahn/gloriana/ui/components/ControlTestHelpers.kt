package dev.marzahn.gloriana.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.unit.DpRect
import kotlin.math.abs

@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.onTab(label: String): SemanticsNodeInteraction =
  onNode(hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))

@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.tabBounds(label: String): DpRect = onTab(label).getBoundsInRoot()

internal fun Color.isCloseTo(other: Color, tolerance: Float = 0.04f): Boolean =
  abs(red - other.red) < tolerance &&
    abs(green - other.green) < tolerance &&
    abs(blue - other.blue) < tolerance &&
    abs(alpha - other.alpha) < tolerance
