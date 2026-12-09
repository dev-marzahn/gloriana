package dev.marzahn.gloriana.ui.rendering.native

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.rendering.storage.BlockKind
import dev.marzahn.gloriana.ui.chats.StreamingCursor
import dev.marzahn.gloriana.ui.rendering.blocks.CollapsibleBlock
import dev.marzahn.gloriana.ui.rendering.blocks.collapsibleBodyStyle
import dev.marzahn.gloriana.ui.rendering.blocks.detailsSummaryKey
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.details_summary
import dev.marzahn.gloriana.ui.resources.ic_check_box
import dev.marzahn.gloriana.ui.resources.ic_check_box_outline_blank
import dev.marzahn.gloriana.ui.resources.task_done
import dev.marzahn.gloriana.ui.resources.task_not_done
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.Highlights
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private val TaskCheckboxSize = 18.dp
private val TaskIconTopOffset = 2.dp

@Composable
internal fun ItemListBlockView(
  list: NativeBlock.ItemList,
  context: NativeRenderContext,
  appendCursor: Boolean,
) {
  val spacing = GlorianaTheme.spacing
  val colors = GlorianaTheme.colors
  var nextNumber = list.start
  Column(
    Modifier.fillMaxWidth().blockBox(list.css, colors.border),
    verticalArrangement = Arrangement.spacedBy(spacing.s6),
  ) {
    list.items.forEachIndexed { index, item ->
      val currentNumber = item.markerValue ?: nextNumber
      nextNumber = currentNumber + 1
      ListItemRow(
        item = item,
        ordered = list.ordered,
        number = currentNumber,
        type = list.listType,
        context = context,
        appendCursor = appendCursor && index == list.items.lastIndex,
      )
    }
    if (appendCursor && list.items.isEmpty()) StreamingCursor()
  }
}

@Composable
private fun ListItemRow(
  item: ListItem,
  ordered: Boolean,
  number: Int,
  type: OrderedListType,
  context: NativeRenderContext,
  appendCursor: Boolean,
) {
  val task = item.task
  if (task != null) {
    TaskItemRow(task, item.blocks, context, appendCursor)
    return
  }
  val marker = if (ordered) formatOrderedMarker(number, type) else "•"
  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8)) {
    Text(marker, style = context.baseStyle, color = GlorianaTheme.colors.textMuted)
    NativeBlocksColumn(item.blocks, context, appendCursor = appendCursor, modifier = Modifier.weight(1f))
  }
}

@Composable
private fun TaskItemRow(
  task: TaskCheckbox,
  blocks: List<NativeBlock>,
  context: NativeRenderContext,
  appendCursor: Boolean,
) {
  val checked = task == TaskCheckbox.Checked
  val spoken = stringResource(if (checked) Res.string.task_done else Res.string.task_not_done)
  val icon = if (checked) Res.drawable.ic_check_box else Res.drawable.ic_check_box_outline_blank
  Row(
    Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
    horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8),
    verticalAlignment = Alignment.Top,
  ) {
    Icon(
      painter = painterResource(icon),
      contentDescription = spoken,
      modifier = Modifier.padding(top = TaskIconTopOffset).size(TaskCheckboxSize),
      tint = GlorianaTheme.colors.textMuted,
    )
    NativeBlocksColumn(blocks, context, appendCursor = appendCursor, modifier = Modifier.weight(1f))
  }
}

@Composable
internal fun DetailsBlockView(
  details: NativeBlock.Details,
  context: NativeRenderContext,
  appendCursor: Boolean,
) {
  val kind = BlockKind.Html(detailsSummaryKey(details.summary))
  val open = context.blockStates.isOpen(kind, details.openByDefault)
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val labelStyle = GlorianaTheme.type.material.labelLarge
  CollapsibleBlock(
    open = open,
    onToggle = { context.blockStates.toggle(kind, details.openByDefault) },
    header = {
      if (details.summary.isEmpty()) {
        Text(stringResource(Res.string.details_summary), style = labelStyle, color = colors.textMuted)
      } else {
        NativeRichText(
          inlines = details.summary,
          style = labelStyle,
          color = colors.textMuted,
          surface = colors.canvas,
          highlights = Highlights(colors.textMuted, colors.textMuted),
          textAlign = null,
          onLinkClick = context.onLinkClick,
          appendCursor = false,
        )
      }
    },
    modifier = Modifier.marginOf(details.css.margin),
  ) {
    val bodyContext = context.copy(
      baseStyle = collapsibleBodyStyle(),
      baseColor = colors.textMuted,
      surface = colors.canvas,
    )
    NativeBlocksColumn(
      blocks = details.blocks,
      context = bodyContext,
      appendCursor = appendCursor,
      modifier = Modifier.padding(spacing.s10),
    )
  }
  if (appendCursor && !open) StreamingCursor()
}
