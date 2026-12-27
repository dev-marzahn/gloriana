package dev.marzahn.gloriana.ui.theme

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.marzahn.elizabeth.ElizabethTokens as Tokens
import dev.marzahn.gloriana.ui.resources.inter_semibold
import dev.marzahn.gloriana.ui.resources.jetbrains_mono_regular
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.inter_medium
import dev.marzahn.gloriana.ui.resources.inter_regular
import dev.marzahn.gloriana.ui.resources.literata_bold
import dev.marzahn.gloriana.ui.resources.literata_bold_italic
import dev.marzahn.gloriana.ui.resources.literata_italic
import dev.marzahn.gloriana.ui.resources.literata_regular
import org.jetbrains.compose.resources.Font

private val DefaultSpacing = Spacing(
  s4 = Tokens.space4,
  s6 = Tokens.space6,
  s8 = Tokens.space8,
  s10 = Tokens.space10,
  s12 = Tokens.space12,
  s14 = Tokens.space14,
  s16 = Tokens.space16,
  s18 = 18.dp,
  s20 = Tokens.space20,
  s24 = Tokens.space24,
  gutter = Tokens.gutterTouch,
  expandedGutter = Tokens.gutterDetail,
)

private val DefaultMotion = LookMotion(
  spatial = MotionSprings(
    fast = spatial(Tokens.motionSpatialFastDampingRatio, Tokens.motionSpatialFastStiffness),
    default = spatial(Tokens.motionSpatialDefaultDampingRatio, Tokens.motionSpatialDefaultStiffness),
    slow = spatial(Tokens.motionSpatialSlowDampingRatio, Tokens.motionSpatialSlowStiffness),
  ),
  effects = MotionSprings(
    fast = effects(Tokens.motionEffectsFastDampingRatio, Tokens.motionEffectsFastStiffness),
    default = effects(Tokens.motionEffectsDefaultDampingRatio, Tokens.motionEffectsDefaultStiffness),
    slow = effects(Tokens.motionEffectsSlowDampingRatio, Tokens.motionEffectsSlowStiffness),
  ),
  settleBounds = Tokens.motionSettleBounds,
  settleAlpha = Tokens.motionSettleAlpha,
  snackbarTimeout = Tokens.motionSnackbarTimeout,
)

private val DefaultSizes = LookSizes(
  iconStroke = Tokens.iconStroke,
  listRowTouch = Tokens.listRowTouch,
  listRowDense = Tokens.listRowDense,
  listPane = Tokens.listPane,
  avatarTouch = Tokens.avatarTouch,
  avatarDense = Tokens.avatarDense,
  imageTile = Tokens.imageTile,
  switchWidth = Tokens.switchWidth,
  switchHeight = Tokens.switchHeight,
  switchThumbOff = Tokens.switchThumbOff,
  switchThumbOn = Tokens.switchThumbOn,
  switchThumbPressed = Tokens.switchThumbPressed,
  choiceSize = Tokens.choiceSize,
  choiceRadio = Tokens.choiceRadio,
  choiceDot = Tokens.choiceDot,
  sliderGrooveTouch = Tokens.sliderGrooveTouch,
  sliderGrooveDense = Tokens.sliderGrooveDense,
  sliderHandleTouch = Tokens.sliderHandleTouch,
  sliderHandleDense = Tokens.sliderHandleDense,
  sliderHandleWidth = Tokens.sliderHandleWidth,
  sliderHandlePressedWidth = Tokens.sliderHandlePressedWidth,
  sliderHandleGap = Tokens.sliderHandleGap,
  sliderStop = Tokens.sliderStop,
)

private val DefaultStates = LookStates(
  disabledAlpha = Tokens.disabledAlpha,
  disabledContainerAlpha = Tokens.disabledContainerAlpha,
  stateLayerHover = Tokens.stateLayerHover,
  stateLayerFocus = Tokens.stateLayerFocus,
  stateLayerPressed = Tokens.stateLayerPressed,
)

private fun spatial(dampingRatio: Float, stiffness: Float) = MotionSpring(dampingRatio, stiffness, mayOvershoot = true)

private fun effects(dampingRatio: Float, stiffness: Float) = MotionSpring(dampingRatio, stiffness, mayOvershoot = false)

private const val LITERATA_CAP_HEIGHT_SHARE = 0.7f

@Composable
fun bundledLookFonts(): LookFonts = LookFonts(
  display = FontFamily(
    Font(Res.font.literata_regular, FontWeight.Normal, FontStyle.Normal),
    Font(Res.font.literata_italic, FontWeight.Normal, FontStyle.Italic),
    Font(Res.font.literata_bold, FontWeight.Bold, FontStyle.Normal),
    Font(Res.font.literata_bold_italic, FontWeight.Bold, FontStyle.Italic),
  ),
  displayCapHeightShare = LITERATA_CAP_HEIGHT_SHARE,
  ui = FontFamily(
    Font(Res.font.inter_regular, FontWeight.Normal),
    Font(Res.font.inter_medium, FontWeight.Medium),
    Font(Res.font.inter_semibold, FontWeight.SemiBold),
  ),
  mono = FontFamily(Font(Res.font.jetbrains_mono_regular)),
)

@Composable
fun rememberDefaultLookTokens(): LookTokens {
  val fonts = bundledLookFonts()
  return remember(fonts) { defaultLookTokens(fonts) }
}

fun defaultLookTokens(fonts: LookFonts): LookTokens = LookTokens(
  light = defaultLookSet(LightLookColors, LIGHT_SOFT_SHADOW_ALPHA),
  dark = defaultLookSet(DarkLookColors, DARK_SOFT_SHADOW_ALPHA),
  fonts = fonts,
  baseRadius = Tokens.radiusBrandLg,
  spacing = DefaultSpacing,
  motion = DefaultMotion,
  sizes = DefaultSizes,
  states = DefaultStates,
)

private const val LIGHT_SOFT_SHADOW_ALPHA = 0.15f
private const val DARK_SOFT_SHADOW_ALPHA = 1f

private fun defaultLookSet(colors: LookColors, softShadowAlpha: Float): LookSet {
  val scheme = colors.scheme
  val bubbleShape = RoundedCornerShape(Tokens.radiusBrandLg)
  val bubblePadding = PaddingValues(horizontal = Tokens.space16, vertical = Tokens.space12)
  return LookSet(
    colors = colors,
    shadows = LookShadows(
      soft = LookShadow(Tokens.elevationSoft, scheme.shadowInk.copy(alpha = softShadowAlpha)),
      overlay = LookShadow(Tokens.elevationElev, scheme.shadowInk),
      popupElevation = Tokens.elevationElevPopup,
    ),
    chat = ChatLook(
      background = ChatBackground.Plain(colors.canvas),
      containerAlpha = 1f,
      blurRadius = Tokens.space0,
      characterBubble = Bubble(colors.raised, colors.text, colors.border, bubbleShape, bubblePadding),
      userBubble = Bubble(colors.accentSoft, colors.text, colors.accentRing, bubbleShape, bubblePadding),
      highlights = Highlights(dialogue = colors.accentText, narration = colors.textMuted),
    ),
  )
}
