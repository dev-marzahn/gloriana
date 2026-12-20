package dev.marzahn.gloriana.ui.theme

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp

@Immutable
data class LookTokens(
  val light: LookSet,
  val dark: LookSet,
  val fonts: LookFonts,
  val baseRadius: Dp,
  val pressedRadii: PressedRadii,
  val spacing: Spacing,
  val motion: LookMotion,
  val sizes: LookSizes,
  val states: LookStates,
) {
  val shapes: LookShapes = LookShapes(baseRadius, pressedRadii)

  fun forMode(dark: Boolean): LookSet = if (dark) this.dark else light
}

@Immutable
data class LookSizes(
  val iconStroke: Dp,
  val listRowTouch: Dp,
  val listRowDense: Dp,
  val listPane: Dp,
  val avatarTouch: Dp,
  val avatarDense: Dp,
  val imageTile: Dp,
  val switchWidth: Dp,
  val switchHeight: Dp,
  val switchThumbOff: Dp,
  val switchThumbOn: Dp,
  val switchThumbPressed: Dp,
  val choiceSize: Dp,
  val choiceRadio: Dp,
  val choiceDot: Dp,
  val sliderGrooveTouch: Dp,
  val sliderGrooveDense: Dp,
  val sliderHandleTouch: Dp,
  val sliderHandleDense: Dp,
  val sliderHandleWidth: Dp,
  val sliderHandlePressedWidth: Dp,
  val sliderHandleGap: Dp,
  val sliderStop: Dp,
)

@Immutable
data class LookStates(
  val disabledAlpha: Float,
  val disabledContainerAlpha: Float,
  val stateLayerHover: Float,
  val stateLayerFocus: Float,
  val stateLayerPressed: Float,
)

@Immutable
data class PressedRadii(val control: Dp, val circle: Dp, val smallCircle: Dp, val pill: Dp)

@Immutable
data class LookSet(val colors: LookColors, val shadows: LookShadows, val chat: ChatLook)

@Immutable
data class LookFonts(val display: FontFamily, val ui: FontFamily, val mono: FontFamily)

@Immutable
sealed interface ChatBackground {
  data class Plain(val color: Color) : ChatBackground

  data class Picture(val image: ImageBitmap) : ChatBackground
}

@Immutable
data class Bubble(
  val container: Color,
  val content: Color,
  val border: Color,
  val shape: Shape,
  val padding: PaddingValues,
)

@Immutable
data class Highlights(val dialogue: Color, val narration: Color)

@Immutable
data class ChatLook(
  val background: ChatBackground,
  val containerAlpha: Float,
  val blurRadius: Dp,
  val characterBubble: Bubble,
  val userBubble: Bubble,
  val highlights: Highlights,
)
