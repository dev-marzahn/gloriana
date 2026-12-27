package dev.marzahn.gloriana.ui.rendering.blocks

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.rendering.storage.BlockKind
import dev.marzahn.gloriana.ui.chats.StreamingCursor
import dev.marzahn.gloriana.ui.rendering.native.NativeInline
import dev.marzahn.gloriana.ui.rendering.native.NativeRichText
import dev.marzahn.gloriana.ui.rendering.native.TextPaint
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_psychology
import dev.marzahn.gloriana.ui.resources.reasoning_streaming
import dev.marzahn.gloriana.ui.resources.reasoning_title
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.Highlights
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private val ReasoningIconSize = 18.dp

@Composable
fun ReasoningBlock(
  reasoning: String,
  streaming: Boolean,
  blockStates: BlockStates,
  modifier: Modifier = Modifier,
  color: Color = GlorianaTheme.colors.text,
  highlights: Highlights = GlorianaTheme.chat.highlights,
) {
  val open = blockStates.isOpen(BlockKind.Reasoning, defaultOpen = false)
  val colors = GlorianaTheme.colors
  val label = stringResource(if (streaming) Res.string.reasoning_streaming else Res.string.reasoning_title)
  val inlines = remember(reasoning) { listOf(NativeInline.Text(reasoning)) }
  CollapsibleBlock(
    open = open,
    onToggle = { blockStates.toggle(BlockKind.Reasoning, defaultOpen = false) },
    summary = {
      Icon(
        painter = painterResource(Res.drawable.ic_psychology),
        contentDescription = null,
        modifier = Modifier.size(ReasoningIconSize),
        tint = colors.textMuted,
      )
      Text(label, Modifier.weight(1f, fill = false), style = GlorianaTheme.type.message, color = color)
      if (streaming && !open) StreamingCursor()
    },
    modifier = modifier,
  ) {
    NativeRichText(
      inlines = inlines,
      style = GlorianaTheme.type.readingSmall,
      messageFontSize = GlorianaTheme.type.readingSmall.fontSize,
      paint = TextPaint(color, colors.surface2),
      highlights = highlights,
      textAlign = null,
      onLinkClick = {},
      appendCursor = streaming,
    )
  }
}
