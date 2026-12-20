package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import dev.marzahn.gloriana.ui.theme.GlorianaIndication

fun Modifier.tappable(
  shape: Shape,
  role: Role? = Role.Button,
  onClickLabel: String? = null,
  enabled: Boolean = true,
  busy: Boolean = false,
  busyDescription: String? = null,
  onInverse: Boolean = false,
  interactionSource: MutableInteractionSource? = null,
  onClick: () -> Unit,
): Modifier = describingState(if (busy) busyDescription else null, live = busy).clickable(
  interactionSource = interactionSource,
  indication = GlorianaIndication(shape, onInverse = onInverse),
  enabled = enabled,
  onClickLabel = onClickLabel,
  role = role,
  onClick = guardBusy(busy, onClick),
)
