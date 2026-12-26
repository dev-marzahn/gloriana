package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.ui.theme.GlorianaTheme

enum class ButtonSize(val minHeight: Dp) {
  XS(ElizabethTokens.targetDense),
  S(ElizabethTokens.targetDense + ElizabethTokens.space8),
  M(ElizabethTokens.targetDense + ElizabethTokens.space24),
  Shortcut(ElizabethTokens.space24),
}

internal val ButtonIconSize = 18.dp

internal class ButtonInsets(
  val side: Dp,
  val iconGap: Dp,
  val chip: Dp,
  private val vertical: Dp = 0.dp,
  val minWidth: Dp = ButtonDefaults.MinWidth,
) {
  fun padding(minHeight: Dp, chipEnded: Boolean): PaddingValues {
    val end = if (chipEnded) (minHeight - chip) / 2 else side
    return PaddingValues(start = side, top = vertical, end = end, bottom = vertical)
  }
}

internal class TighteningCorners(val rest: CornerBasedShape, val pressed: Dp)

internal class IconButtonWidths(private val narrowInset: Dp, private val wideOutset: Dp) {
  fun of(height: Dp, width: IconButtonWidth): Dp = when (width) {
    IconButtonWidth.Uniform -> height
    IconButtonWidth.Narrow -> height - narrowInset
    IconButtonWidth.Wide -> height + wideOutset
  }
}

internal class ButtonScale(
  val insets: ButtonInsets,
  val round: TighteningCorners,
  val square: TighteningCorners,
  val iconWidths: IconButtonWidths,
  val labelStyle: TextStyle,
)

@Composable
internal fun ButtonSize.scale(): ButtonScale {
  val spacing = GlorianaTheme.spacing
  val shapes = GlorianaTheme.shapes
  val type = GlorianaTheme.type.material
  return when (this) {
    ButtonSize.Shortcut -> ButtonScale(
      ButtonInsets(spacing.s8, spacing.s4, ButtonIconSize, spacing.s4, ElizabethTokens.targetTouch),
      round = TighteningCorners(shapes.pill, shapes.radiusSmall),
      square = TighteningCorners(shapes.medium, shapes.radiusSmall),
      IconButtonWidths(narrowInset = spacing.s4, wideOutset = spacing.s8),
      type.labelMedium,
    )
    ButtonSize.XS -> ButtonScale(
      ButtonInsets(spacing.s12, spacing.s4, chip = spacing.s24),
      round = TighteningCorners(shapes.pill, shapes.radiusMedium),
      square = TighteningCorners(shapes.medium, shapes.radiusSmall),
      IconButtonWidths(narrowInset = spacing.s4, wideOutset = spacing.s8),
      type.labelLarge,
    )
    ButtonSize.S -> ButtonScale(
      ButtonInsets(spacing.s16, spacing.s8, chip = ElizabethTokens.iconSmall + spacing.s8),
      round = TighteningCorners(shapes.pill, shapes.radiusMedium),
      square = TighteningCorners(shapes.medium, shapes.radiusSmall),
      IconButtonWidths(narrowInset = spacing.s8, wideOutset = spacing.s12),
      type.labelLarge,
    )
    ButtonSize.M -> ButtonScale(
      ButtonInsets(spacing.s24, spacing.s8, chip = ElizabethTokens.iconDefault + spacing.s16),
      round = TighteningCorners(shapes.pill, shapes.panelRadius),
      square = TighteningCorners(shapes.panel, shapes.radiusMedium),
      IconButtonWidths(narrowInset = spacing.s8, wideOutset = spacing.s16),
      type.labelLarge,
    )
  }
}
