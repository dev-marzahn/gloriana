package dev.marzahn.gloriana.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp

@Immutable
data class Spacing(
  val s4: Dp,
  val s6: Dp,
  val s8: Dp,
  val s10: Dp,
  val s12: Dp,
  val s14: Dp,
  val s16: Dp,
  val s18: Dp,
  val s20: Dp,
  val s24: Dp,
  val gutter: Dp,
  val expandedGutter: Dp,
) {
  fun gutterFor(widthClass: WidthClass): Dp = if (widthClass == WidthClass.Expanded) expandedGutter else gutter
}
