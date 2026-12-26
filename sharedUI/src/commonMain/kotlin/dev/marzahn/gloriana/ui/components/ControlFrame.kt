package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import dev.marzahn.gloriana.ui.theme.GlorianaIndication
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.animateControlAlpha

@Composable
fun Modifier.fadeWhenDisabled(enabled: Boolean): Modifier {
  val alpha by animateControlAlpha(if (enabled) 1f else GlorianaTheme.states.disabledAlpha, label = "disabled-alpha")
  return graphicsLayer { this.alpha = alpha }
}

internal fun Modifier.describingState(description: String?, live: Boolean = false): Modifier =
  if (description == null) {
    this
  } else {
    semantics {
      stateDescription = description
      if (live) liveRegion = LiveRegionMode.Polite
    }
  }

internal fun Modifier.pressTarget(
  interactionSource: MutableInteractionSource,
  enabled: Boolean,
  takesFocus: Boolean,
  onClick: () -> Unit,
): Modifier = unfocusableUnless(takesFocus)
  .clickable(
    interactionSource,
    indication = null,
    enabled = enabled,
    role = Role.Button,
    onClick = onClick,
  )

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
