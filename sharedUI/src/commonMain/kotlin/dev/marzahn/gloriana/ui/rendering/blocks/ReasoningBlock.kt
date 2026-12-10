package dev.marzahn.gloriana.ui.rendering.blocks

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.rendering.storage.BlockKind
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_psychology
import dev.marzahn.gloriana.ui.resources.reasoning_streaming
import dev.marzahn.gloriana.ui.resources.reasoning_title
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private val ReasoningIconSize = 16.dp

@Composable
fun ReasoningBlock(
  reasoning: String,
  streaming: Boolean,
  blockStates: BlockStates,
  modifier: Modifier = Modifier,
) {
  val open = blockStates.isOpen(BlockKind.Reasoning, defaultOpen = false)
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val label = stringResource(if (streaming) Res.string.reasoning_streaming else Res.string.reasoning_title)
  CollapsibleBlock(
    open = open,
    onToggle = { blockStates.toggle(BlockKind.Reasoning, defaultOpen = false) },
    header = {
      Icon(
        painter = painterResource(Res.drawable.ic_psychology),
        contentDescription = null,
        modifier = Modifier.size(ReasoningIconSize),
        tint = colors.textMuted,
      )
      Text(
        text = label,
        style = GlorianaTheme.type.material.labelLarge,
        color = colors.textMuted,
      )
    },
    modifier = modifier,
  ) {
    Text(
      text = reasoning,
      style = collapsibleBodyStyle(),
      color = colors.textMuted,
      modifier = Modifier.padding(spacing.s10),
    )
  }
}
