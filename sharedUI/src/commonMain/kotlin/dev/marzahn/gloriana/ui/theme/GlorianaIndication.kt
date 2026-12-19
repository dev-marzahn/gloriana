package dev.marzahn.gloriana.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.Interaction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.animation.core.snap
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.ui.theme.GlorianaIndication.Feedback
import kotlinx.coroutines.launch

data class GlorianaIndication(val shape: Shape, val feedback: Feedback = Feedback.Standard) : IndicationNodeFactory {
  enum class Feedback(val hoverFill: InteractionState?, val drawsFocusRing: Boolean) {
    Standard(InteractionState.Hovered, drawsFocusRing = true),
    RaisedFillOnly(InteractionState.Pressed, drawsFocusRing = false),
    FocusOnly(null, drawsFocusRing = true),
  }

  override fun create(interactionSource: InteractionSource): DelegatableNode =
    IndicationNode(interactionSource, shape, feedback)
}

fun Modifier.focusRing(interactionSource: InteractionSource, shape: Shape): Modifier =
  indication(interactionSource, GlorianaIndication(shape, Feedback.FocusOnly))

private val RingGap = ElizabethTokens.focusOffset
private val RingWidth = ElizabethTokens.focusWidth

private class IndicationNode(
  private val interactionSource: InteractionSource,
  private val shape: Shape,
  private val feedback: Feedback,
) : Modifier.Node(), DrawModifierNode, CompositionLocalConsumerModifierNode {
  private val hovers = mutableSetOf<HoverInteraction.Enter>()
  private val presses = mutableSetOf<PressInteraction.Press>()
  private val focuses = mutableSetOf<FocusInteraction.Focus>()
  private val hovered = Animatable(0f)
  private val pressed = Animatable(0f)

  private val look: Look get() = currentValueOf(LocalLook)

  override fun onAttach() {
    coroutineScope.launch {
      interactionSource.interactions.collect { interaction ->
        if (interaction is FocusInteraction) {
          if (feedback.drawsFocusRing) recordFocus(interaction)
        } else if (feedback.hoverFill != null) {
          recordFill(interaction)
          val spec = if (look.reducedMotion) snap() else look.tokens.motion.fade { fast }
          launch { hovered.animateTo(if (hovers.isEmpty()) 0f else 1f, spec) }
          launch { pressed.animateTo(if (presses.isEmpty()) 0f else 1f, spec) }
        }
      }
    }
  }

  private fun recordFocus(interaction: FocusInteraction) {
    when (interaction) {
      is FocusInteraction.Focus -> focuses += interaction
      is FocusInteraction.Unfocus -> focuses -= interaction.focus
    }
    invalidateDraw()
  }

  private fun recordFill(interaction: Interaction) {
    when (interaction) {
      is HoverInteraction.Enter -> hovers += interaction
      is HoverInteraction.Exit -> hovers -= interaction.enter
      is PressInteraction.Press -> presses += interaction
      is PressInteraction.Release -> presses -= interaction.press
      is PressInteraction.Cancel -> presses -= interaction.press
    }
  }

  override fun ContentDrawScope.draw() {
    val colors = look.set.colors
    feedback.hoverFill?.let { hover ->
      val outline = shape.createOutline(size, layoutDirection, this)
      drawOutline(outline, colors.fillFor(hover), alpha = hovered.value)
      drawOutline(outline, colors.fillFor(InteractionState.Pressed), alpha = pressed.value)
    }
    drawContent()
    if (focuses.isNotEmpty()) {
      val inset = (RingGap + RingWidth / 2).toPx()
      val ringSize = Size(size.width + inset * 2, size.height + inset * 2)
      translate(-inset, -inset) {
        val ring = shape.createOutline(ringSize, layoutDirection, this)
        drawOutline(ring, colors.accent, style = Stroke(RingWidth.toPx()))
      }
    }
  }
}
