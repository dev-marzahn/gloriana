package dev.marzahn.gloriana.ui.components

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import dev.marzahn.gloriana.ui.theme.GlorianaIndication
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.animateControlAlpha
import kotlin.math.roundToInt

@Composable
fun Modifier.fadeWhenDisabled(enabled: Boolean): Modifier {
  val alpha by animateControlAlpha(if (enabled) 1f else GlorianaTheme.states.disabledAlpha, label = "disabled-alpha")
  return graphicsLayer { this.alpha = alpha }
}

internal fun guardBusy(busy: Boolean, onClick: () -> Unit): () -> Unit =
  if (busy) ({}) else onClick

internal fun Modifier.describingState(description: String?, live: Boolean = false): Modifier =
  if (description == null) {
    this
  } else {
    semantics {
      stateDescription = description
      if (live) liveRegion = LiveRegionMode.Polite
    }
  }

internal fun Modifier.paddedTarget(
  interactionSource: MutableInteractionSource,
  padding: PaddingValues,
  enabled: Boolean,
  takesFocus: Boolean,
  onClick: () -> Unit,
  busy: Boolean = false,
  busyDescription: String? = null,
): Modifier = unfocusableUnless(takesFocus)
  .describingState(if (busy) busyDescription else null, live = busy)
  .clickable(
    interactionSource,
    indication = null,
    enabled = enabled,
    role = Role.Button,
    onClick = guardBusy(busy, onClick),
  )
  .padding(padding)

@Composable
fun BusyContent(
  busy: Boolean,
  modifier: Modifier = Modifier,
  trailing: (@Composable () -> Unit)? = null,
  spacing: Dp = GlorianaTheme.spacing.s8,
  indicator: @Composable () -> Unit = { RunningDot(color = LocalContentColor.current) },
  content: @Composable () -> Unit,
) {
  val reduced = GlorianaTheme.reducedMotion
  val fadeSpec = GlorianaTheme.motion.fade { fast }
  val transition = updateTransition(busy, label = "busy")
  val progress = transition.animateFloat(
    transitionSpec = { if (reduced) snap() else fadeSpec },
    label = "busy-progress",
  ) { if (it) 1f else 0f }
  val trailingHidden = transition.currentState && transition.targetState
  val indicatorHidden = !transition.currentState && !transition.targetState
  Layout(
    content = {
      Box { content() }
      Box(Modifier.hiddenSemantics(trailingHidden).graphicsLayer { alpha = 1f - progress.value }) {
        trailing?.invoke()
      }
      Box(Modifier.hiddenSemantics(indicatorHidden).graphicsLayer { alpha = progress.value }) {
        indicator()
      }
    },
    modifier = modifier,
  ) { measurables, constraints ->
    val (labelMeasurable, trailingMeasurable, indicatorMeasurable) = measurables
    val loose = constraints.copy(minWidth = 0, minHeight = 0)
    val trailingPlaceable = trailingMeasurable.measure(loose)
    val indicatorPlaceable = indicatorMeasurable.measure(loose)
    val slotWidth = maxOf(trailingPlaceable.width, indicatorPlaceable.width)
    val gapPx = spacing.roundToPx()
    val labelMaxWidth = if (constraints.hasBoundedWidth) {
      (constraints.maxWidth - gapPx - slotWidth).coerceAtLeast(0)
    } else {
      Constraints.Infinity
    }
    val labelPlaceable = labelMeasurable.measure(loose.copy(maxWidth = labelMaxWidth))
    val rowWidth = labelPlaceable.width + gapPx + slotWidth
    val width = rowWidth.coerceIn(constraints.minWidth, constraints.maxWidth)
    val height = maxOf(labelPlaceable.height, trailingPlaceable.height, indicatorPlaceable.height)
      .coerceIn(constraints.minHeight, constraints.maxHeight)
    val busyStart = (width - rowWidth) / 2
    val restStart = if (trailing == null) (width - labelPlaceable.width) / 2 else busyStart
    val slotStart = busyStart + labelPlaceable.width + gapPx
    layout(width, height) {
      val labelX = (restStart + (busyStart - restStart) * progress.value).roundToInt()
      labelPlaceable.placeRelative(labelX, (height - labelPlaceable.height) / 2)
      trailingPlaceable.placeRelative(
        slotStart + (slotWidth - trailingPlaceable.width) / 2,
        (height - trailingPlaceable.height) / 2,
      )
      indicatorPlaceable.placeRelative(
        slotStart + (slotWidth - indicatorPlaceable.width) / 2,
        (height - indicatorPlaceable.height) / 2,
      )
    }
  }
}

private fun Modifier.hiddenSemantics(hidden: Boolean): Modifier =
  if (hidden) clearAndSetSemantics {} else this

@Composable
internal fun ControlFrame(
  interactionSource: MutableInteractionSource,
  shape: Shape,
  modifier: Modifier = Modifier,
  feedback: GlorianaIndication.Feedback = GlorianaIndication.Feedback.FocusOnly,
  contentColor: Color = Color.Unspecified,
  onInverse: Boolean = false,
  content: @Composable () -> Unit,
) {
  Box(modifier.minimumInteractiveComponentSize(), contentAlignment = Alignment.Center, propagateMinConstraints = true) {
    val resolvedContentColor = if (contentColor.isSpecified) contentColor else LocalContentColor.current
    CompositionLocalProvider(
      LocalMinimumInteractiveComponentSize provides Dp.Unspecified,
      LocalContentColor provides resolvedContentColor,
    ) {
      Box(
        Modifier.indication(interactionSource, GlorianaIndication(shape, feedback, onInverse)),
        propagateMinConstraints = true,
      ) {
        content()
      }
    }
  }
}
