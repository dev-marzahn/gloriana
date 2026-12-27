package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import dev.marzahn.gloriana.ui.theme.GlorianaIndication
import dev.marzahn.gloriana.ui.theme.GlorianaTheme

fun Modifier.tappable(
  shape: Shape,
  role: Role? = Role.Button,
  onClickLabel: String? = null,
  enabled: Boolean = true,
  onClick: () -> Unit,
): Modifier = clickable(
  interactionSource = null,
  indication = GlorianaIndication(shape),
  enabled = enabled,
  onClickLabel = onClickLabel,
  role = role,
  onClick = onClick,
)

@Composable
internal fun Modifier.tappablePanelRow(onClick: () -> Unit): Modifier =
  padsItselfInPanel().tappable(GlorianaTheme.shapes.panelRow, onClick = onClick).panelRowPadding()
