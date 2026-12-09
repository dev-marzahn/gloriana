package dev.marzahn.gloriana.ui.rendering.native

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.chats.StreamingCursor
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.details_collapsed
import dev.marzahn.gloriana.ui.resources.details_expanded
import dev.marzahn.gloriana.ui.resources.details_summary
import dev.marzahn.gloriana.ui.resources.ic_check_box
import dev.marzahn.gloriana.ui.resources.ic_check_box_outline_blank
import dev.marzahn.gloriana.ui.resources.ic_chevron_right
import dev.marzahn.gloriana.ui.resources.ic_expand_more
import dev.marzahn.gloriana.ui.resources.task_done
import dev.marzahn.gloriana.ui.resources.task_not_done
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.Highlights
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private val TaskCheckboxSize = 18.dp
private val TaskIconTopOffset = 2.dp
private val DetailsChevronSize = 18.dp
private val DetailsRowMinHeight = 40.dp
private val DetailsRowTouchHeight = 48.dp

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
  val summaryKey = plainSummaryText(details.summary)
  var open by rememberSaveable(summaryKey) { mutableStateOf(details.openByDefault) }
  val colors = GlorianaTheme.colors
  val shape = GlorianaTheme.shapes.control
  val spacing = GlorianaTheme.spacing
  val containerModifier = Modifier
    .fillMaxWidth()
    .marginOf(details.css.margin)
    .clip(shape)
    .background(colors.canvas, shape)
    .border(1.dp, colors.border, shape)
    .then(
      if (GlorianaTheme.reducedMotion) {
        Modifier
      } else {
        Modifier.animateContentSize(GlorianaTheme.motion.standard.tween())
      },
    )
  Column(containerModifier) {
    DetailsSummaryRow(details.summary, open, context.onLinkClick) { open = !open }
    if (open) {
      HorizontalDivider(thickness = 1.dp, color = colors.borderSubtle)
      val bodyContext = context.copy(
        baseStyle = GlorianaTheme.type.reading,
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
  }
  if (appendCursor && !open) StreamingCursor()
}

@Composable
private fun DetailsSummaryRow(
  summary: List<NativeInline>,
  open: Boolean,
  onLinkClick: (String) -> Unit,
  onToggle: () -> Unit,
) {
  val colors = GlorianaTheme.colors
  val shape = GlorianaTheme.shapes.control
  val spacing = GlorianaTheme.spacing
  val minRowHeight = if (GlorianaTheme.widthClass.pointerDense) DetailsRowMinHeight else DetailsRowTouchHeight
  val stateText = stringResource(if (open) Res.string.details_expanded else Res.string.details_collapsed)
  Row(
    Modifier
      .fillMaxWidth()
      .defaultMinSize(minHeight = minRowHeight)
      .tappable(shape, onClick = onToggle)
      .semantics {
        role = Role.Button
        stateDescription = stateText
      }
      .padding(horizontal = spacing.s10, vertical = spacing.s8),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing.s6),
  ) {
    val icon = if (open) Res.drawable.ic_expand_more else Res.drawable.ic_chevron_right
    Icon(painterResource(icon), null, Modifier.size(DetailsChevronSize), tint = colors.textMuted)
    val labelStyle = GlorianaTheme.type.material.labelLarge
    if (summary.isEmpty()) {
      Text(stringResource(Res.string.details_summary), style = labelStyle, color = colors.textMuted)
    } else {
      NativeRichText(
        inlines = summary,
        style = labelStyle,
        color = colors.textMuted,
        surface = colors.canvas,
        highlights = Highlights(colors.textMuted, colors.textMuted),
        textAlign = null,
        onLinkClick = onLinkClick,
        appendCursor = false,
      )
    }
  }
}
