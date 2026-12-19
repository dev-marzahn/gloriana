package dev.marzahn.gloriana.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.PathEasing
import androidx.compose.animation.core.Spring
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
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
  s20 = Tokens.space20,
  s24 = Tokens.space24,
  gutter = Tokens.gutterTouch,
  expandedGutter = Tokens.gutterDetail,
)

private val StandardEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
private val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
private val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
private val EmphasizedEasing = PathEasing(
  PathParser().parsePathString("M 0,0 C 0.05,0 0.133333,0.06 0.166666,0.4 C 0.208333,0.82 0.25,1 1,1").toPath(),
)

private val DefaultMotion = LookMotion(
  standard = MotionToken(durationMillis = 150, easing = StandardEasing),
  enter = MotionToken(durationMillis = 300, easing = EmphasizedDecelerate),
  exit = MotionToken(durationMillis = 200, easing = EmphasizedAccelerate),
  emphasized = MotionToken(durationMillis = 300, easing = EmphasizedEasing),
  scheme = MotionScheme.expressive(),
  screen = SpringToken(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 550f),
)

@Composable
fun bundledLookFonts(): LookFonts = LookFonts(
  display = FontFamily(
    Font(Res.font.literata_regular, FontWeight.Normal, FontStyle.Normal),
    Font(Res.font.literata_italic, FontWeight.Normal, FontStyle.Italic),
    Font(Res.font.literata_bold, FontWeight.Bold, FontStyle.Normal),
    Font(Res.font.literata_bold_italic, FontWeight.Bold, FontStyle.Italic),
  ),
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
  light = defaultLookSet(LightLookColors),
  dark = defaultLookSet(DarkLookColors),
  fonts = fonts,
  baseRadius = Tokens.radiusBrandLg,
  spacing = DefaultSpacing,
  motion = DefaultMotion,
)

private fun defaultLookSet(colors: LookColors): LookSet {
  val scheme = colors.scheme
  val bubbleShape = RoundedCornerShape(Tokens.radiusBrandLg)
  val bubblePadding = PaddingValues(horizontal = Tokens.space16, vertical = Tokens.space12)
  return LookSet(
    colors = colors,
    shadows = LookShadows(
      soft = LookShadow(Tokens.elevationSoft, scheme.shadowSoft.single().color),
      elevated = LookShadow(Tokens.elevationElevated, scheme.shadowElevated.single().color),
      overlay = LookShadow(Tokens.elevationElev, scheme.shadowElev.last().color),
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
