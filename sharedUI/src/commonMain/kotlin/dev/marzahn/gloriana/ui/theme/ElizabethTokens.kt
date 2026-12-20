package dev.marzahn.elizabeth

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

@Immutable
data class ElizabethShadow(
  val color: Color,
  val offsetX: Dp,
  val offsetY: Dp,
  val blur: Dp,
  val spread: Dp,
  val inset: Boolean,
)

object ElizabethTokens {
  val fontUi: List<String> = listOf("Inter", "sans-serif")
  val fontDisplay: List<String> = listOf("Literata", "serif")
  val fontMono: List<String> = listOf("JetBrains Mono", "monospace")
  val typeDisplayLargeFamily: List<String> = listOf("Literata", "serif")
  val typeDisplayLargeWeight: FontWeight = FontWeight(400)
  val typeDisplayLargeTracking: TextUnit = (-0.25).sp
  val typeDisplayLargeTouchSize: TextUnit = 57.sp
  val typeDisplayLargeTouchLineHeight: TextUnit = 64.sp
  val typeDisplayLargeDenseSize: TextUnit = 57.sp
  val typeDisplayLargeDenseLineHeight: TextUnit = 64.sp
  val typeDisplayMediumFamily: List<String> = listOf("Literata", "serif")
  val typeDisplayMediumWeight: FontWeight = FontWeight(400)
  val typeDisplayMediumTracking: TextUnit = 0.sp
  val typeDisplayMediumTouchSize: TextUnit = 45.sp
  val typeDisplayMediumTouchLineHeight: TextUnit = 52.sp
  val typeDisplayMediumDenseSize: TextUnit = 45.sp
  val typeDisplayMediumDenseLineHeight: TextUnit = 52.sp
  val typeDisplaySmallFamily: List<String> = listOf("Literata", "serif")
  val typeDisplaySmallWeight: FontWeight = FontWeight(400)
  val typeDisplaySmallTracking: TextUnit = 0.sp
  val typeDisplaySmallTouchSize: TextUnit = 36.sp
  val typeDisplaySmallTouchLineHeight: TextUnit = 44.sp
  val typeDisplaySmallDenseSize: TextUnit = 36.sp
  val typeDisplaySmallDenseLineHeight: TextUnit = 44.sp
  val typeHeadlineLargeFamily: List<String> = listOf("Literata", "serif")
  val typeHeadlineLargeWeight: FontWeight = FontWeight(400)
  val typeHeadlineLargeTracking: TextUnit = (-0.6).sp
  val typeHeadlineLargeTouchSize: TextUnit = 30.sp
  val typeHeadlineLargeTouchLineHeight: TextUnit = 36.sp
  val typeHeadlineLargeDenseSize: TextUnit = 30.sp
  val typeHeadlineLargeDenseLineHeight: TextUnit = 36.sp
  val typeHeadlineMediumFamily: List<String> = listOf("Literata", "serif")
  val typeHeadlineMediumWeight: FontWeight = FontWeight(400)
  val typeHeadlineMediumTracking: TextUnit = (-0.56).sp
  val typeHeadlineMediumTouchSize: TextUnit = 28.sp
  val typeHeadlineMediumTouchLineHeight: TextUnit = 34.sp
  val typeHeadlineMediumDenseSize: TextUnit = 28.sp
  val typeHeadlineMediumDenseLineHeight: TextUnit = 34.sp
  val typeHeadlineSmallFamily: List<String> = listOf("Literata", "serif")
  val typeHeadlineSmallWeight: FontWeight = FontWeight(400)
  val typeHeadlineSmallTracking: TextUnit = (-0.36).sp
  val typeHeadlineSmallTouchSize: TextUnit = 24.sp
  val typeHeadlineSmallTouchLineHeight: TextUnit = 32.sp
  val typeHeadlineSmallDenseSize: TextUnit = 24.sp
  val typeHeadlineSmallDenseLineHeight: TextUnit = 32.sp
  val typeTitleLargeFamily: List<String> = listOf("Literata", "serif")
  val typeTitleLargeWeight: FontWeight = FontWeight(400)
  val typeTitleLargeTracking: TextUnit = (-0.2).sp
  val typeTitleLargeTouchSize: TextUnit = 20.sp
  val typeTitleLargeTouchLineHeight: TextUnit = 28.sp
  val typeTitleLargeDenseSize: TextUnit = 20.sp
  val typeTitleLargeDenseLineHeight: TextUnit = 28.sp
  val typeTitleMediumFamily: List<String> = listOf("Inter", "sans-serif")
  val typeTitleMediumWeight: FontWeight = FontWeight(500)
  val typeTitleMediumTracking: TextUnit = 0.sp
  val typeTitleMediumTouchSize: TextUnit = 16.sp
  val typeTitleMediumTouchLineHeight: TextUnit = 24.sp
  val typeTitleMediumDenseSize: TextUnit = 13.sp
  val typeTitleMediumDenseLineHeight: TextUnit = 18.sp
  val typeTitleSmallFamily: List<String> = listOf("Inter", "sans-serif")
  val typeTitleSmallWeight: FontWeight = FontWeight(500)
  val typeTitleSmallTracking: TextUnit = 0.sp
  val typeTitleSmallTouchSize: TextUnit = 14.sp
  val typeTitleSmallTouchLineHeight: TextUnit = 20.sp
  val typeTitleSmallDenseSize: TextUnit = 13.sp
  val typeTitleSmallDenseLineHeight: TextUnit = 18.sp
  val typeBodyLargeFamily: List<String> = listOf("Inter", "sans-serif")
  val typeBodyLargeWeight: FontWeight = FontWeight(400)
  val typeBodyLargeTracking: TextUnit = 0.sp
  val typeBodyLargeTouchSize: TextUnit = 16.sp
  val typeBodyLargeTouchLineHeight: TextUnit = 24.sp
  val typeBodyLargeDenseSize: TextUnit = 13.sp
  val typeBodyLargeDenseLineHeight: TextUnit = 18.sp
  val typeBodyMediumFamily: List<String> = listOf("Inter", "sans-serif")
  val typeBodyMediumWeight: FontWeight = FontWeight(400)
  val typeBodyMediumTracking: TextUnit = 0.sp
  val typeBodyMediumTouchSize: TextUnit = 14.sp
  val typeBodyMediumTouchLineHeight: TextUnit = 20.sp
  val typeBodyMediumDenseSize: TextUnit = 12.sp
  val typeBodyMediumDenseLineHeight: TextUnit = 16.sp
  val typeBodySmallFamily: List<String> = listOf("Inter", "sans-serif")
  val typeBodySmallWeight: FontWeight = FontWeight(400)
  val typeBodySmallTracking: TextUnit = 0.sp
  val typeBodySmallTouchSize: TextUnit = 12.sp
  val typeBodySmallTouchLineHeight: TextUnit = 16.sp
  val typeBodySmallDenseSize: TextUnit = 11.sp
  val typeBodySmallDenseLineHeight: TextUnit = 14.sp
  val typeLabelLargeFamily: List<String> = listOf("Inter", "sans-serif")
  val typeLabelLargeWeight: FontWeight = FontWeight(500)
  val typeLabelLargeTracking: TextUnit = 0.sp
  val typeLabelLargeTouchSize: TextUnit = 14.sp
  val typeLabelLargeTouchLineHeight: TextUnit = 20.sp
  val typeLabelLargeDenseSize: TextUnit = 13.sp
  val typeLabelLargeDenseLineHeight: TextUnit = 18.sp
  val typeLabelMediumFamily: List<String> = listOf("Inter", "sans-serif")
  val typeLabelMediumWeight: FontWeight = FontWeight(500)
  val typeLabelMediumTracking: TextUnit = 0.sp
  val typeLabelMediumTouchSize: TextUnit = 12.sp
  val typeLabelMediumTouchLineHeight: TextUnit = 16.sp
  val typeLabelMediumDenseSize: TextUnit = 12.sp
  val typeLabelMediumDenseLineHeight: TextUnit = 16.sp
  val typeLabelSmallFamily: List<String> = listOf("Inter", "sans-serif")
  val typeLabelSmallWeight: FontWeight = FontWeight(400)
  val typeLabelSmallTracking: TextUnit = 0.sp
  val typeLabelSmallTouchSize: TextUnit = 12.sp
  val typeLabelSmallTouchLineHeight: TextUnit = 16.sp
  val typeLabelSmallDenseSize: TextUnit = 11.sp
  val typeLabelSmallDenseLineHeight: TextUnit = 14.sp
  val typeMessageFamily: List<String> = listOf("Literata", "serif")
  val typeMessageWeight: FontWeight = FontWeight(400)
  val typeMessageTracking: TextUnit = 0.sp
  val typeMessageTouchSize: TextUnit = 15.sp
  val typeMessageTouchLineHeight: TextUnit = 24.sp
  val typeMessageDenseSize: TextUnit = 15.sp
  val typeMessageDenseLineHeight: TextUnit = 24.sp
  val typeMessageDetailFamily: List<String> = listOf("Literata", "serif")
  val typeMessageDetailWeight: FontWeight = FontWeight(400)
  val typeMessageDetailTracking: TextUnit = 0.sp
  val typeMessageDetailTouchSize: TextUnit = 14.sp
  val typeMessageDetailTouchLineHeight: TextUnit = 22.sp
  val typeMessageDetailDenseSize: TextUnit = 14.sp
  val typeMessageDetailDenseLineHeight: TextUnit = 22.sp
  val typeReadingFamily: List<String> = listOf("Literata", "serif")
  val typeReadingWeight: FontWeight = FontWeight(400)
  val typeReadingTracking: TextUnit = 0.sp
  val typeReadingTouchSize: TextUnit = 16.sp
  val typeReadingTouchLineHeight: TextUnit = 25.sp
  val typeReadingDenseSize: TextUnit = 16.sp
  val typeReadingDenseLineHeight: TextUnit = 25.sp
  val typeCodeFamily: List<String> = listOf("JetBrains Mono", "monospace")
  val typeCodeWeight: FontWeight = FontWeight(400)
  val typeCodeTracking: TextUnit = 0.sp
  val typeCodeTouchSize: TextUnit = 14.sp
  val typeCodeTouchLineHeight: TextUnit = 20.sp
  val typeCodeDenseSize: TextUnit = 12.sp
  val typeCodeDenseLineHeight: TextUnit = 18.sp
  val space0: Dp = 0.dp
  val space2: Dp = 2.dp
  val space4: Dp = 4.dp
  val space6: Dp = 6.dp
  val space8: Dp = 8.dp
  val space10: Dp = 10.dp
  val space12: Dp = 12.dp
  val space14: Dp = 14.dp
  val space16: Dp = 16.dp
  val space20: Dp = 20.dp
  val space24: Dp = 24.dp
  val space32: Dp = 32.dp
  val hairline: Dp = 1.dp
  val gutterTouch: Dp = 16.dp
  val gutterDetail: Dp = 20.dp
  val gutterListHeader: Dp = 12.dp
  val iconDefault: Dp = 24.dp
  val iconSmall: Dp = 20.dp
  val iconInline: Dp = 16.dp
  val iconStroke: Dp = 2.dp
  val targetTouch: Dp = 48.dp
  val targetDense: Dp = 32.dp
  val listRowTouch: Dp = 72.dp
  val listRowDense: Dp = 56.dp
  val listPane: Dp = 330.dp
  val avatarTouch: Dp = 48.dp
  val avatarDense: Dp = 36.dp
  val imageTile: Dp = 56.dp
  val switchWidth: Dp = 40.dp
  val switchHeight: Dp = 24.dp
  val switchThumbOff: Dp = 12.dp
  val switchThumbOn: Dp = 16.dp
  val switchThumbPressed: Dp = 20.dp
  val choiceSize: Dp = 18.dp
  val choiceRadio: Dp = 20.dp
  val choiceDot: Dp = 10.dp
  val sliderGrooveTouch: Dp = 16.dp
  val sliderGrooveDense: Dp = 12.dp
  val sliderHandleTouch: Dp = 44.dp
  val sliderHandleDense: Dp = 32.dp
  val sliderHandleWidth: Dp = 4.dp
  val sliderHandlePressedWidth: Dp = 2.dp
  val sliderHandleGap: Dp = 6.dp
  val sliderStop: Dp = 4.dp
  val radiusNone: Dp = 0.dp
  val radiusTag: Dp = 4.dp
  val radiusSmall: Dp = 8.dp
  val radiusMedium: Dp = 12.dp
  val radiusBrand: Dp = 10.dp
  val radiusBrandLg: Dp = 16.dp
  val radiusPill: Dp = 9999.dp
  val segmentInset: Dp = 4.dp
  val segmentRadius: Dp = 8.dp
  val disabledAlpha: Float = 0.38f
  val disabledContainerAlpha: Float = 0.12f
  val stateLayerHover: Float = 0.08f
  val stateLayerFocus: Float = 0.1f
  val stateLayerPressed: Float = 0.1f
  val focusWidth: Dp = 2.dp
  val focusOffset: Dp = 2.dp
  val elevationSoft: Dp = 1.dp
  val elevationElev: Dp = 12.dp
  val elevationElevPopup: Dp = 6.dp
  val motionSkeletonDelay: Duration = 300.milliseconds
  val motionCopyFeedback: Duration = 1200.milliseconds
  val motionSnackbarTimeout: Duration = 4000.milliseconds
  val motionCursorHalfPeriod: Duration = 500.milliseconds
  val motionSpatialFastDampingRatio: Float = 0.6f
  val motionSpatialFastStiffness: Float = 800f
  val motionSpatialDefaultDampingRatio: Float = 0.8f
  val motionSpatialDefaultStiffness: Float = 380f
  val motionSpatialSlowDampingRatio: Float = 0.8f
  val motionSpatialSlowStiffness: Float = 200f
  val motionEffectsFastDampingRatio: Float = 1f
  val motionEffectsFastStiffness: Float = 3800f
  val motionEffectsDefaultDampingRatio: Float = 1f
  val motionEffectsDefaultStiffness: Float = 1600f
  val motionEffectsSlowDampingRatio: Float = 1f
  val motionEffectsSlowStiffness: Float = 800f
  val motionSettleBounds: Dp = 1.dp
  val motionSettleAlpha: Float = 0.01f
}

@Immutable
class ElizabethScheme(
  val secondaryFixed: Color,
  val secondaryFixedDim: Color,
  val onSecondaryFixed: Color,
  val onSecondaryFixedVariant: Color,
  val tertiaryFixed: Color,
  val tertiaryFixedDim: Color,
  val onTertiaryFixed: Color,
  val onTertiaryFixedVariant: Color,
  val bg: Color,
  val bgAlt: Color,
  val pane: Color,
  val surface: Color,
  val surface2: Color,
  val surface3: Color,
  val text: Color,
  val textMuted: Color,
  val textSubtle: Color,
  val onNeutral: Color,
  val borderStrong: Color,
  val border: Color,
  val borderSubtle: Color,
  val inverse: Color,
  val inverseFg: Color,
  val scrim: Color,
  val paused: Color,
  val shadowInk: Color,
  val onAvatar: Color,
  val pictureShade: Color,
  val success: Color,
  val successText: Color,
  val warning: Color,
  val warningText: Color,
  val info: Color,
  val infoText: Color,
  val pausedText: Color,
  val successSoft: Color,
  val warningSoft: Color,
  val infoSoft: Color,
  val pausedSoft: Color,
  val danger: Color,
  val onDanger: Color,
  val dangerContainer: Color,
  val onDangerContainer: Color,
  val dangerText: Color,
  val dangerSoft: Color,
  val dangerBorder: Color,
  val containerLowest: Color,
  val containerLow: Color,
  val containerMiddle: Color,
  val containerHigh: Color,
  val containerHighest: Color,
  val containerDim: Color,
  val containerBright: Color,
  val shadowSoft: List<ElizabethShadow>,
  val shadowElev: List<ElizabethShadow>,
  val accent: Color,
  val accentHover: Color,
  val accentFg: Color,
  val accentSoft: Color,
  val accentRing: Color,
  val accentText: Color,
  val accentChip: Color,
  val accentContainer: Color,
  val onAccentContainer: Color,
  val inverseAccent: Color,
  val primaryFixed: Color,
  val primaryFixedDim: Color,
  val onPrimaryFixed: Color,
  val onPrimaryFixedVariant: Color,
)

val ElizabethLight: ElizabethScheme = ElizabethScheme(
  secondaryFixed = Color(0xFFE7E4DF),
  secondaryFixedDim = Color(0xFFD2CFC9),
  onSecondaryFixed = Color(0xFF1B1918),
  onSecondaryFixedVariant = Color(0xFF4D4B48),
  tertiaryFixed = Color(0xFFE7E4DF),
  tertiaryFixedDim = Color(0xFFD2CFC9),
  onTertiaryFixed = Color(0xFF1B1918),
  onTertiaryFixedVariant = Color(0xFF4D4B48),
  bg = Color(0xFFFAF8F7),
  bgAlt = Color(0xFFF3F0ED),
  pane = Color(0xFFFCFBFA),
  surface = Color(0xFFFFFFFF),
  surface2 = Color(0xFFF2EFEC),
  surface3 = Color(0xFFE7E4DF),
  text = Color(0xFF1B1918),
  textMuted = Color(0xFF4D4B48),
  textSubtle = Color(0xFF676462),
  onNeutral = Color(0xFFFFFFFF),
  borderStrong = Color(0xFFD2CFC9),
  border = Color(0xFFE4E1DC),
  borderSubtle = Color(0xFFECE9E6),
  inverse = Color(0xFF1B1918),
  inverseFg = Color(0xFFFFFFFF),
  scrim = Color(0x661B1918),
  paused = Color(0xFFA5A3A1),
  shadowInk = Color(0xFF383331),
  onAvatar = Color(0xFFFFFFFF),
  pictureShade = Color(0x8C000000),
  success = Color(0xFF10B981),
  successText = Color(0xFF046847),
  warning = Color(0xFFF59E0B),
  warningText = Color(0xFFA3480C),
  info = Color(0xFF0EA5E9),
  infoText = Color(0xFF0369A1),
  pausedText = Color(0xFF4D4B48),
  successSoft = Color(0xFFE4F3EC),
  warningSoft = Color(0xFFFCEFDD),
  infoSoft = Color(0xFFE3F0F8),
  pausedSoft = Color(0xFFE7E4DF),
  danger = Color(0xFFB2403D),
  onDanger = Color(0xFFFFFFFF),
  dangerContainer = Color(0xFFFFDFDC),
  onDangerContainer = Color(0xFF521615),
  dangerText = Color(0xFF9D3533),
  dangerSoft = Color(0xFFFCEEEC),
  dangerBorder = Color(0xFFFECACA),
  containerLowest = Color(0xFFFFFFFF),
  containerLow = Color(0xFFFCFBFA),
  containerMiddle = Color(0xFFF3F0ED),
  containerHigh = Color(0xFFF2EFEC),
  containerHighest = Color(0xFFE7E4DF),
  containerDim = Color(0xFFE7E4DF),
  containerBright = Color(0xFFFFFFFF),
  shadowSoft = listOf(ElizabethShadow(Color(0x0A383331), 0.dp, 1.dp, 2.dp, 0.dp, inset = false)),
  shadowElev = listOf(ElizabethShadow(Color(0xCCFFFFFF), 0.dp, 1.dp, 0.dp, 0.dp, inset = true), ElizabethShadow(Color(0x0A383331), 0.dp, 1.dp, 2.dp, 0.dp, inset = false), ElizabethShadow(Color(0x1F383331), 0.dp, 12.dp, 36.dp, (-8).dp, inset = false)),
  accent = Color(0xFF5B4A9E),
  accentHover = Color(0xFF493886),
  accentFg = Color(0xFFFFFFFF),
  accentSoft = Color(0xFFEBE7F1),
  accentRing = Color(0x595B4A9E),
  accentText = Color(0xFF493886),
  accentChip = Color(0x2EFFFFFF),
  accentContainer = Color(0xFFE4DDFF),
  onAccentContainer = Color(0xFF1C123D),
  inverseAccent = Color(0xFFBFB0FF),
  primaryFixed = Color(0xFFE4DDFF),
  primaryFixedDim = Color(0xFFBFB0FF),
  onPrimaryFixed = Color(0xFF1C123D),
  onPrimaryFixedVariant = Color(0xFF493886),
)

val ElizabethDark: ElizabethScheme = ElizabethScheme(
  secondaryFixed = Color(0xFFE7E4DF),
  secondaryFixedDim = Color(0xFFD2CFC9),
  onSecondaryFixed = Color(0xFF1B1918),
  onSecondaryFixedVariant = Color(0xFF4D4B48),
  tertiaryFixed = Color(0xFFE7E4DF),
  tertiaryFixedDim = Color(0xFFD2CFC9),
  onTertiaryFixed = Color(0xFF1B1918),
  onTertiaryFixedVariant = Color(0xFF4D4B48),
  bg = Color(0xFF121111),
  bgAlt = Color(0xFF0E0D0D),
  pane = Color(0xFF151413),
  surface = Color(0xFF191817),
  surface2 = Color(0xFF22201F),
  surface3 = Color(0xFF2B2928),
  text = Color(0xFFE6E5E5),
  textMuted = Color(0xFFB5B3B0),
  textSubtle = Color(0xFF999592),
  onNeutral = Color(0xFF121111),
  borderStrong = Color(0xFF343231),
  border = Color(0xFF242322),
  borderSubtle = Color(0xFF1D1C1C),
  inverse = Color(0xFFF5F5F4),
  inverseFg = Color(0xFF1B1918),
  scrim = Color(0x99000000),
  paused = Color(0xFF555351),
  shadowInk = Color(0xFF000000),
  onAvatar = Color(0xFFFFFFFF),
  pictureShade = Color(0x8C000000),
  success = Color(0xFF10B981),
  successText = Color(0xFF34D399),
  warning = Color(0xFFF59E0B),
  warningText = Color(0xFFFBBF24),
  info = Color(0xFF0EA5E9),
  infoText = Color(0xFF38BDF8),
  pausedText = Color(0xFFB5B3B0),
  successSoft = Color(0xFF15291F),
  warningSoft = Color(0xFF2E2412),
  infoSoft = Color(0xFF13252F),
  pausedSoft = Color(0xFF2B2928),
  danger = Color(0xFFF2A7A1),
  onDanger = Color(0xFF461211),
  dangerContainer = Color(0xFF642724),
  onDangerContainer = Color(0xFFFBDCD9),
  dangerText = Color(0xFFF2A7A1),
  dangerSoft = Color(0xFF2A1514),
  dangerBorder = Color(0xFF4B1E1C),
  containerLowest = Color(0xFF0E0D0D),
  containerLow = Color(0xFF151413),
  containerMiddle = Color(0xFF191817),
  containerHigh = Color(0xFF22201F),
  containerHighest = Color(0xFF2B2928),
  containerDim = Color(0xFF0E0D0D),
  containerBright = Color(0xFF2B2928),
  shadowSoft = listOf(ElizabethShadow(Color(0x4D000000), 0.dp, 1.dp, 2.dp, 0.dp, inset = false)),
  shadowElev = listOf(ElizabethShadow(Color(0x0DFFFFFF), 0.dp, 1.dp, 0.dp, 0.dp, inset = true), ElizabethShadow(Color(0x66000000), 0.dp, 1.dp, 2.dp, 0.dp, inset = false), ElizabethShadow(Color(0x8C000000), 0.dp, 16.dp, 48.dp, (-8).dp, inset = false)),
  accent = Color(0xFFBFB0FF),
  accentHover = Color(0xFFD1C6FF),
  accentFg = Color(0xFF1C123D),
  accentSoft = Color(0xFF2A2730),
  accentRing = Color(0x66BFB0FF),
  accentText = Color(0xFFD1C6FF),
  accentChip = Color(0x241C123D),
  accentContainer = Color(0xFF493886),
  onAccentContainer = Color(0xFFE4DDFF),
  inverseAccent = Color(0xFF5B4A9E),
  primaryFixed = Color(0xFFE4DDFF),
  primaryFixedDim = Color(0xFFBFB0FF),
  onPrimaryFixed = Color(0xFF1C123D),
  onPrimaryFixedVariant = Color(0xFF493886),
)
