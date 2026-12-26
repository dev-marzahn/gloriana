package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp

private const val ANY_LINE = "A"

@Composable
internal fun drawnLineHeightOf(style: TextStyle): Dp {
  val measured = rememberTextMeasurer(cacheSize = 1).measure(ANY_LINE, style)
  return with(LocalDensity.current) { measured.size.height.toDp() }
}

@Composable
internal fun Modifier.centredOnFirstLineOf(style: TextStyle): Modifier =
  height(drawnLineHeightOf(style)).wrapContentHeight(unbounded = true)
