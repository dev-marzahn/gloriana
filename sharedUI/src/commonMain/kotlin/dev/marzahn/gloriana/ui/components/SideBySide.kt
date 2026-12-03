package dev.marzahn.gloriana.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Dp
import dev.marzahn.gloriana.ui.theme.GlorianaTheme

@Composable
fun SideBySideWhereBothFit(
  firstReadableWidth: Dp,
  first: @Composable () -> Unit,
  second: @Composable () -> Unit,
  modifier: Modifier = Modifier,
) {
  val gap = GlorianaTheme.spacing.s12
  Layout(listOf(first, second), modifier) { (firsts, seconds), constraints ->
    val gapPx = gap.roundToPx()
    val firstLeast = firsts.maxOf { it.minIntrinsicWidth(constraints.maxHeight) }
    val firstWidth = maxOf(firstLeast, firstReadableWidth.roundToPx())
    val secondWidth = seconds.maxOf { it.maxIntrinsicWidth(constraints.maxHeight) }
    val sideBySide = constraints.maxWidth >= firstWidth + gapPx + secondWidth
    val free = constraints.copy(minWidth = 0, minHeight = 0)
    if (sideBySide) {
      val left = firsts.map { it.measure(free.copy(maxWidth = constraints.maxWidth - gapPx - secondWidth)) }
      val right = seconds.map { it.measure(free.copy(maxWidth = secondWidth)) }
      layout(constraints.maxWidth, (left + right).maxOf { it.height }) {
        left.forEach { it.place(0, 0) }
        right.forEach { it.place(constraints.maxWidth - secondWidth, 0) }
      }
    } else {
      val stacked = (firsts + seconds).map { it.measure(free) }
      layout(constraints.maxWidth, stacked.sumOf { it.height } + gapPx * (stacked.size - 1)) {
        var top = 0
        stacked.forEach { placeable ->
          placeable.place(0, top)
          top += placeable.height + gapPx
        }
      }
    }
  }
}
