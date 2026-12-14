package dev.marzahn.gloriana.ui.janitor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.SubcomposeMeasureScope
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.janitor_tags_more
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource

private val TagVerticalPadding = 2.dp
private const val MAX_TAG_ROWS = 2
private const val HEIGHT_SAMPLE = "A"

@Composable
internal fun JanitorTwoRowTags(tags: List<String>, modifier: Modifier = Modifier) {
  val gap = GlorianaTheme.spacing.s6
  SubcomposeLayout(modifier) { constraints ->
    val gapPx = gap.roundToPx()
    val maxWidth = constraints.maxWidth
    val rows = if (tags.isEmpty()) emptyList() else measureTwoRowTags(tags, constraints, gapPx)
    val rowHeight = rows.asSequence().flatten().maxOfOrNull { it.height }
      ?: subcompose("tag-height-sample") { JanitorTagChip(HEIGHT_SAMPLE) }.first().measure(Constraints()).height
    val totalHeight = rowHeight * MAX_TAG_ROWS + gapPx
    layout(constraints.constrainWidth(maxWidth), constraints.constrainHeight(totalHeight)) {
      rows.forEachIndexed { rowIndex, row ->
        var x = 0
        val y = rowIndex * (rowHeight + gapPx)
        row.forEach { placeable ->
          placeable.placeRelative(x, y + (rowHeight - placeable.height) / 2)
          x += placeable.width + gapPx
        }
      }
    }
  }
}

private fun SubcomposeMeasureScope.measureTwoRowTags(
  tags: List<String>,
  constraints: Constraints,
  gapPx: Int,
): List<List<Placeable>> {
  val maxWidth = constraints.maxWidth
  val loose = Constraints(maxWidth = maxWidth, maxHeight = constraints.maxHeight)
  val natural = tags.mapIndexed { index, tag ->
    subcompose("tag-$index") { JanitorTagChip(tag) }.first().measure(Constraints())
  }
  val row0 = mutableListOf<Placeable>()
  val row1 = mutableListOf<Placeable>()
  var nextIndex = fillFirstRow(tags, natural, row0, maxWidth, gapPx, loose)
  var row1Width = 0
  while (nextIndex < natural.size) {
    val item = natural[nextIndex]
    val needed = if (row1.isEmpty()) item.width else gapPx + item.width
    if (row1Width + needed <= maxWidth) {
      row1.add(item)
      row1Width += needed
      nextIndex += 1
    } else {
      break
    }
  }
  if (nextIndex < tags.size) {
    appendOverflowBadge(row1, row1Width, tags.size - nextIndex, maxWidth, gapPx, loose)
  }
  return listOf(row0, row1)
}

private fun SubcomposeMeasureScope.fillFirstRow(
  tags: List<String>,
  natural: List<Placeable>,
  row0: MutableList<Placeable>,
  maxWidth: Int,
  gapPx: Int,
  loose: Constraints,
): Int {
  if (natural.first().width > maxWidth) {
    val ellipsized = subcompose("tag-0-ellipsized") { JanitorTagChip(tags.first()) }.first().measure(loose)
    row0.add(ellipsized)
    return 1
  }
  var width = 0
  var index = 0
  while (index < natural.size) {
    val item = natural[index]
    val needed = if (row0.isEmpty()) item.width else gapPx + item.width
    if (width + needed <= maxWidth) {
      row0.add(item)
      width += needed
      index += 1
    } else {
      break
    }
  }
  return index
}

private fun SubcomposeMeasureScope.appendOverflowBadge(
  row1: MutableList<Placeable>,
  initialWidth: Int,
  initialRemaining: Int,
  maxWidth: Int,
  gapPx: Int,
  loose: Constraints,
) {
  var width = initialWidth
  var remaining = initialRemaining
  var probe = 0
  var badge = measureMoreBadge("more-${probe++}", remaining, loose)
  while (row1.isNotEmpty() && width + gapPx + badge.width > maxWidth) {
    val removed = row1.removeAt(row1.lastIndex)
    width -= if (row1.isEmpty()) removed.width else gapPx + removed.width
    remaining += 1
    badge = measureMoreBadge("more-${probe++}", remaining, loose)
  }
  val fits = if (row1.isEmpty()) badge.width <= maxWidth else width + gapPx + badge.width <= maxWidth
  if (fits) row1.add(badge)
}

private fun SubcomposeMeasureScope.measureMoreBadge(
  slotId: String,
  count: Int,
  constraints: Constraints,
): Placeable = subcompose(slotId) {
  JanitorTagChip(stringResource(Res.string.janitor_tags_more, count))
}.first().measure(constraints)

@Composable
internal fun JanitorWrappedTags(tags: List<String>, modifier: Modifier = Modifier) {
  if (tags.isEmpty()) return
  val spacing = GlorianaTheme.spacing
  FlowRow(
    modifier,
    horizontalArrangement = Arrangement.spacedBy(spacing.s6),
    verticalArrangement = Arrangement.spacedBy(spacing.s6),
  ) {
    tags.forEach { tag -> JanitorTagChip(tag) }
  }
}

@Composable
private fun JanitorTagChip(label: String, modifier: Modifier = Modifier) {
  val colors = GlorianaTheme.colors
  val shape = GlorianaTheme.shapes.tag
  val spacing = GlorianaTheme.spacing
  Text(
    label,
    modifier
      .background(colors.surface2, shape)
      .border(1.dp, colors.borderSubtle, shape)
      .padding(horizontal = spacing.s8, vertical = TagVerticalPadding),
    style = GlorianaTheme.type.material.labelSmall,
    color = colors.textMuted,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
  )
}
