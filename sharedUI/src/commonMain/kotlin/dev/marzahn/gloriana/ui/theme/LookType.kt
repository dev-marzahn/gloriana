package dev.marzahn.gloriana.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.TextUnit
import dev.marzahn.elizabeth.ElizabethTokens

@Immutable
data class LookType(
  val material: Typography,
  val message: TextStyle,
  val reading: TextStyle,
  val readingSmall: TextStyle,
  val code: TextStyle,
)

fun TextStyle.withTabularFigures(): TextStyle = copy(fontFeatureSettings = "tnum")

private val UntrimmedCentredLine = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

fun TextStyle.withFullLineHeight(): TextStyle = copy(lineHeightStyle = UntrimmedCentredLine)

fun lookType(fonts: LookFonts, widthClass: WidthClass): LookType = TypeScale(fonts, widthClass.pointerDense).type

private class TypeScale(private val fonts: LookFonts, private val pointerDense: Boolean) {
  private fun metric(touch: TextUnit, dense: TextUnit) = if (pointerDense) dense else touch

  private fun style(
    family: List<String>, weight: FontWeight, tracking: TextUnit, size: TextUnit, line: TextUnit,
  ) = TextStyle(
    fontFamily = when (family) {
      ElizabethTokens.fontDisplay -> fonts.display
      ElizabethTokens.fontUi -> fonts.ui
      ElizabethTokens.fontMono -> fonts.mono
      else -> error("Unbundled type family: $family")
    },
    fontWeight = weight,
    letterSpacing = tracking,
    fontSize = size,
    lineHeight = line,
  )

  private val material = with(ElizabethTokens) {
    Typography(
      displayLarge = style(
        typeDisplayLargeFamily, typeDisplayLargeWeight, typeDisplayLargeTracking,
        metric(typeDisplayLargeTouchSize, typeDisplayLargeDenseSize),
        metric(typeDisplayLargeTouchLineHeight, typeDisplayLargeDenseLineHeight),
      ),
      displayMedium = style(
        typeDisplayMediumFamily, typeDisplayMediumWeight, typeDisplayMediumTracking,
        metric(typeDisplayMediumTouchSize, typeDisplayMediumDenseSize),
        metric(typeDisplayMediumTouchLineHeight, typeDisplayMediumDenseLineHeight),
      ),
      displaySmall = style(
        typeDisplaySmallFamily, typeDisplaySmallWeight, typeDisplaySmallTracking,
        metric(typeDisplaySmallTouchSize, typeDisplaySmallDenseSize),
        metric(typeDisplaySmallTouchLineHeight, typeDisplaySmallDenseLineHeight),
      ),
      headlineLarge = style(
        typeHeadlineLargeFamily, typeHeadlineLargeWeight, typeHeadlineLargeTracking,
        metric(typeHeadlineLargeTouchSize, typeHeadlineLargeDenseSize),
        metric(typeHeadlineLargeTouchLineHeight, typeHeadlineLargeDenseLineHeight),
      ),
      headlineMedium = style(
        typeHeadlineMediumFamily, typeHeadlineMediumWeight, typeHeadlineMediumTracking,
        metric(typeHeadlineMediumTouchSize, typeHeadlineMediumDenseSize),
        metric(typeHeadlineMediumTouchLineHeight, typeHeadlineMediumDenseLineHeight),
      ),
      headlineSmall = style(
        typeHeadlineSmallFamily, typeHeadlineSmallWeight, typeHeadlineSmallTracking,
        metric(typeHeadlineSmallTouchSize, typeHeadlineSmallDenseSize),
        metric(typeHeadlineSmallTouchLineHeight, typeHeadlineSmallDenseLineHeight),
      ),
      titleLarge = style(
        typeTitleLargeFamily, typeTitleLargeWeight, typeTitleLargeTracking,
        metric(typeTitleLargeTouchSize, typeTitleLargeDenseSize),
        metric(typeTitleLargeTouchLineHeight, typeTitleLargeDenseLineHeight),
      ),
      titleMedium = style(
        typeTitleMediumFamily, typeTitleMediumWeight, typeTitleMediumTracking,
        metric(typeTitleMediumTouchSize, typeTitleMediumDenseSize),
        metric(typeTitleMediumTouchLineHeight, typeTitleMediumDenseLineHeight),
      ),
      titleSmall = style(
        typeTitleSmallFamily, typeTitleSmallWeight, typeTitleSmallTracking,
        metric(typeTitleSmallTouchSize, typeTitleSmallDenseSize),
        metric(typeTitleSmallTouchLineHeight, typeTitleSmallDenseLineHeight),
      ),
      bodyLarge = style(
        typeBodyLargeFamily, typeBodyLargeWeight, typeBodyLargeTracking,
        metric(typeBodyLargeTouchSize, typeBodyLargeDenseSize),
        metric(typeBodyLargeTouchLineHeight, typeBodyLargeDenseLineHeight),
      ),
      bodyMedium = style(
        typeBodyMediumFamily, typeBodyMediumWeight, typeBodyMediumTracking,
        metric(typeBodyMediumTouchSize, typeBodyMediumDenseSize),
        metric(typeBodyMediumTouchLineHeight, typeBodyMediumDenseLineHeight),
      ),
      bodySmall = style(
        typeBodySmallFamily, typeBodySmallWeight, typeBodySmallTracking,
        metric(typeBodySmallTouchSize, typeBodySmallDenseSize),
        metric(typeBodySmallTouchLineHeight, typeBodySmallDenseLineHeight),
      ),
      labelLarge = style(
        typeLabelLargeFamily, typeLabelLargeWeight, typeLabelLargeTracking,
        metric(typeLabelLargeTouchSize, typeLabelLargeDenseSize),
        metric(typeLabelLargeTouchLineHeight, typeLabelLargeDenseLineHeight),
      ),
      labelMedium = style(
        typeLabelMediumFamily, typeLabelMediumWeight, typeLabelMediumTracking,
        metric(typeLabelMediumTouchSize, typeLabelMediumDenseSize),
        metric(typeLabelMediumTouchLineHeight, typeLabelMediumDenseLineHeight),
      ),
      labelSmall = style(
        typeLabelSmallFamily, typeLabelSmallWeight, typeLabelSmallTracking,
        metric(typeLabelSmallTouchSize, typeLabelSmallDenseSize),
        metric(typeLabelSmallTouchLineHeight, typeLabelSmallDenseLineHeight),
      ),
    )
  }

  val type = with(ElizabethTokens) {
    LookType(
      material = material,
      message = style(
        typeMessageFamily, typeMessageWeight, typeMessageTracking,
        metric(typeMessageTouchSize, typeMessageDenseSize),
        metric(typeMessageTouchLineHeight, typeMessageDenseLineHeight),
      ),
      reading = style(
        typeReadingFamily, typeReadingWeight, typeReadingTracking,
        metric(typeReadingTouchSize, typeReadingDenseSize),
        metric(typeReadingTouchLineHeight, typeReadingDenseLineHeight),
      ),
      readingSmall = style(
        typeMessageDetailFamily, typeMessageDetailWeight, typeMessageDetailTracking,
        metric(typeMessageDetailTouchSize, typeMessageDetailDenseSize),
        metric(typeMessageDetailTouchLineHeight, typeMessageDetailDenseLineHeight),
      ),
      code = style(
        typeCodeFamily, typeCodeWeight, typeCodeTracking,
        metric(typeCodeTouchSize, typeCodeDenseSize), metric(typeCodeTouchLineHeight, typeCodeDenseLineHeight),
      ),
    )
  }
}
