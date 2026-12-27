package dev.marzahn.gloriana.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.Interaction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.LocalInputModeManager
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.ui.theme.GlorianaIndication.Feedback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

data class GlorianaIndication(
  val shape: Shape,
  val feedback: Feedback = Feedback.Standard,
) : IndicationNodeFactory {
  enum class Feedback(val drawsStateLayer: Boolean, val drawsFocusRing: Boolean) {
    Standard(drawsStateLayer = true, drawsFocusRing = true),
    LayerOnly(drawsStateLayer = true, drawsFocusRing = false),
    FocusOnly(drawsStateLayer = false, drawsFocusRing = true),
  }

  override fun create(interactionSource: InteractionSource): DelegatableNode =
    IndicationNode(interactionSource, shape, feedback)
}

fun Modifier.focusRing(interactionSource: InteractionSource, shape: Shape): Modifier =
  indication(interactionSource, GlorianaIndication(shape, Feedback.FocusOnly))

@Immutable
data class DisabledControlColors(
  val container: Color,
  val border: Color,
  val content: Color,
)

@Composable
fun disabledControlColors(hasContainer: Boolean = true, hasBorder: Boolean = false): DisabledControlColors {
  val colors = GlorianaTheme.colors
  val states = GlorianaTheme.states
  val containerTone = colors.text.copy(alpha = states.disabledContainerAlpha)
  return DisabledControlColors(
    container = if (hasContainer) containerTone else Color.Transparent,
    border = if (hasBorder) containerTone else Color.Transparent,
    content = colors.text.copy(alpha = states.disabledAlpha),
  )
}

@Composable
fun animateControlAlpha(target: Float, label: String = "control-alpha"): State<Float> =
  animateFloatAsState(
    targetValue = target,
    animationSpec = if (GlorianaTheme.reducedMotion) snap() else GlorianaTheme.motion.fade { fast },
    label = label,
  )

@Composable
internal fun animateLookColor(target: Color, label: String = "fill"): State<Color> =
  animateColorAsState(
    targetValue = target,
    animationSpec = if (GlorianaTheme.reducedMotion) snap() else GlorianaTheme.motion.effects.fast.spec(),
    label = label,
  )

private val RingGap = ElizabethTokens.focusOffset
private val RingWidth = ElizabethTokens.focusWidth

internal val FocusRingExtent = RingGap + RingWidth
internal val FocusRingCenterOffset = RingGap + RingWidth / 2

internal fun Outline.grownBy(distance: Float): Outline = when (this) {
  is Outline.Rounded -> {
    val growth = CornerRadius(distance)
    Outline.Rounded(
      RoundRect(
        rect = bounds.inflate(distance),
        topLeft = roundRect.topLeftCornerRadius + growth,
        topRight = roundRect.topRightCornerRadius + growth,
        bottomRight = roundRect.bottomRightCornerRadius + growth,
        bottomLeft = roundRect.bottomLeftCornerRadius + growth,
      ),
    )
  }
  is Outline.Rectangle, is Outline.Generic -> Outline.Rectangle(bounds.inflate(distance))
}

internal class InteractionAlphas(
  private val feedback: Feedback,
  private val currentLook: () -> Look,
  private val hasKeyboardFocus: () -> Boolean,
) {
  private val hovers = mutableSetOf<HoverInteraction.Enter>()
  private val presses = mutableSetOf<PressInteraction.Press>()
  private val focuses = mutableSetOf<FocusInteraction.Focus>()
  private val layerAlpha = Animatable(0f)
  private val focusAlpha = Animatable(0f)
  private var layerTarget = 0f
  private var layerJob: Job? = null
  private var focusJob: Job? = null

  val layer: Float get() = layerAlpha.value
  val focusRing: Float get() = focusAlpha.value

  private val look: Look get() = currentLook()

  fun followIn(scope: CoroutineScope, interactionSource: InteractionSource) {
    scope.launch {
      interactionSource.interactions.collect { interaction ->
        record(interaction)
        val reduced = look.reducedMotion
        val spec = look.tokens.motion.fade { fast }
        if (feedback.drawsFocusRing && interaction is FocusInteraction) {
          focusJob?.cancel()
          if (focuses.isNotEmpty()) {
            focusAlpha.snapTo(1f)
          } else if (reduced) {
            focusAlpha.snapTo(0f)
          } else {
            focusJob = launch { focusAlpha.animateTo(0f, spec) }
          }
        }
        if (feedback.drawsStateLayer) {
          val target = targetLayerAlpha()
          if (target != layerTarget) {
            layerTarget = target
            layerJob?.cancel()
            if (reduced) layerAlpha.snapTo(target) else layerJob = launch { layerAlpha.animateTo(target, spec) }
          }
        }
      }
    }
  }

  private fun record(interaction: Interaction) {
    when (interaction) {
      is HoverInteraction.Enter -> hovers += interaction
      is HoverInteraction.Exit -> hovers -= interaction.enter
      is PressInteraction.Press -> presses += interaction
      is PressInteraction.Release -> presses -= interaction.press
      is PressInteraction.Cancel -> presses -= interaction.press
      is FocusInteraction.Focus -> if (hasKeyboardFocus()) focuses += interaction
      is FocusInteraction.Unfocus -> focuses -= interaction.focus
    }
  }

  private fun targetLayerAlpha(): Float {
    val states = look.tokens.states
    return when {
      presses.isNotEmpty() -> states.stateLayerPressed
      focuses.isNotEmpty() -> states.stateLayerFocus
      hovers.isNotEmpty() -> states.stateLayerHover
      else -> 0f
    }
  }
}

private class IndicationNode(
  private val interactionSource: InteractionSource,
  private val shape: Shape,
  private val feedback: Feedback,
) : Modifier.Node(), DrawModifierNode, CompositionLocalConsumerModifierNode {
  private lateinit var alphas: InteractionAlphas

  override fun onAttach() {
    alphas = InteractionAlphas(
      feedback,
      currentLook = { currentValueOf(LocalLook) },
      hasKeyboardFocus = { currentValueOf(LocalInputModeManager).inputMode == InputMode.Keyboard },
    )
    alphas.followIn(coroutineScope, interactionSource)
  }

  override fun ContentDrawScope.draw() {
    drawContent()
    if (alphas.layer == 0f && alphas.focusRing == 0f) return
    val outline = shape.createOutline(size, layoutDirection, this)
    if (alphas.layer > 0f) {
      val tint = currentValueOf(LocalContentColor).copy(alpha = 1f)
      drawOutline(outline, tint, alpha = alphas.layer)
    }
    if (alphas.focusRing > 0f) {
      val ring = outline.grownBy(FocusRingCenterOffset.toPx())
      val accent = currentValueOf(LocalLook).set.colors.accent
      drawOutline(ring, accent, alpha = alphas.focusRing, style = Stroke(RingWidth.toPx()))
    }
  }
}
