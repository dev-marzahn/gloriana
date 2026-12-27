package dev.marzahn.gloriana.ui.rendering.native

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.rendering.storage.BlockKind
import dev.marzahn.gloriana.ui.chats.StreamingCursor
import dev.marzahn.gloriana.ui.rendering.blocks.CollapsibleBlock
import dev.marzahn.gloriana.ui.rendering.blocks.detailsSummaryKey
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.details_summary
import dev.marzahn.gloriana.ui.resources.ic_check_box
import dev.marzahn.gloriana.ui.resources.ic_check_box_outline_blank
import dev.marzahn.gloriana.ui.resources.task_done
import dev.marzahn.gloriana.ui.resources.task_not_done
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private val SectionListIndent = 18.dp
private val TaskCheckboxSize = 18.dp
private val TaskIconTopOffset = 2.dp

internal fun NativeBlock.ItemList.itemNumbers(): List<Int> =
  items.runningFold(start - 1) { previous, item -> item.markerValue ?: (previous + 1) }.drop(1)

@Composable
internal fun ItemListBlockView(
  list: NativeBlock.ItemList,
  context: NativeRenderContext,
  appendCursor: Boolean,
) {
  val colors = GlorianaTheme.colors
  val numbers = list.itemNumbers()
  Column(
    Modifier.fillMaxWidth().blockBox(list.css, context.paint.fill, colors.border),
    verticalArrangement = Arrangement.spacedBy(listItemGap(context.listLook)),
  ) {
    list.items.forEachIndexed { index, item ->
      ListItemRow(
        item = item,
        ordered = list.ordered,
        number = numbers[index],
        type = list.listType,
        context = context.inside(item.css.inline),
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
  val paint = context.paint
  val markerColor = if (item.css.inline.color == null) paint.appColor(GlorianaTheme.colors.textMuted) else paint.drawn
  if (task != null) {
    TaskItemRow(task, item.blocks, context, markerColor, appendCursor)
    return
  }
  val marker = if (ordered) formatOrderedMarker(number, type) else "•"
  Row(Modifier.fillMaxWidth().background(paint.fill)) {
    ListMarker(marker, context, markerColor)
    NativeBlocksColumn(item.blocks, context, appendCursor = appendCursor, modifier = Modifier.weight(1f))
  }
}

@Composable
private fun ListMarker(marker: String, context: NativeRenderContext, color: Color) {
  val (slot, align) = when (context.listLook) {
    ListLook.Message -> Modifier.padding(end = GlorianaTheme.spacing.s8) to TextAlign.Start
    ListLook.Section -> Modifier.widthIn(min = SectionListIndent) to TextAlign.Center
  }
  Text(
    marker,
    slot,
    style = context.baseStyle,
    color = color,
    textAlign = align,
    softWrap = false,
  )
}

@Composable
@ReadOnlyComposable
private fun listItemGap(look: ListLook): Dp = when (look) {
  ListLook.Message -> GlorianaTheme.spacing.s6
  ListLook.Section -> GlorianaTheme.spacing.s4
}

@Composable
private fun TaskItemRow(
  task: TaskCheckbox,
  blocks: List<NativeBlock>,
  context: NativeRenderContext,
  color: Color,
  appendCursor: Boolean,
) {
  val checked = task == TaskCheckbox.Checked
  val spoken = stringResource(if (checked) Res.string.task_done else Res.string.task_not_done)
  val icon = if (checked) Res.drawable.ic_check_box else Res.drawable.ic_check_box_outline_blank
  Row(
    Modifier.fillMaxWidth().background(context.paint.fill).semantics(mergeDescendants = true) {},
    horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8),
    verticalAlignment = Alignment.Top,
  ) {
    Icon(
      painter = painterResource(icon),
      contentDescription = spoken,
      modifier = Modifier.padding(top = TaskIconTopOffset).size(TaskCheckboxSize),
      tint = color,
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
  CollapsibleBlock(
    open = open,
    onToggle = { context.blockStates.toggle(kind, details.openByDefault) },
    summary = {
      val summary = details.summary.ifEmpty { listOf(NativeInline.Text(stringResource(Res.string.details_summary))) }
      NativeRichText(
        inlines = summary,
        style = context.summaryStyle,
        messageFontSize = context.messageFontSize,
        paint = context.paint,
        highlights = context.highlights,
        textAlign = null,
        onLinkClick = context.onLinkClick,
        appendCursor = false,
      )
    },
    modifier = Modifier.marginOf(details.css.margin),
    fill = context.paint.fill,
    chevronTint = context.paint.appColor(GlorianaTheme.colors.textMuted),
  ) {
    NativeBlocksColumn(
      blocks = details.blocks,
      context = context.copy(baseStyle = context.sectionStyle, listLook = ListLook.Section),
      appendCursor = appendCursor,
    )
  }
  if (appendCursor && !open) StreamingCursor()
}
