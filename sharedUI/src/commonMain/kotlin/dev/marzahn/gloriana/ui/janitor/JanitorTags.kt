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
  val firstRow = TagRow(maxWidth, gapPx)
  val secondRow = TagRow(maxWidth, gapPx)
  val inFirstRow = if (natural.first().width > maxWidth) {
    val ellipsized = subcompose("tag-0-ellipsized") { JanitorTagChip(tags.first()) }.first().measure(loose)
    firstRow.addWhileFitting(listOf(ellipsized))
  } else {
    firstRow.addWhileFitting(natural)
  }
  val shown = inFirstRow + secondRow.addWhileFitting(natural.drop(inFirstRow))
  if (shown < tags.size) addOverflowBadge(secondRow, tags.size - shown, loose)
  return listOf(firstRow.chips, secondRow.chips)
}

private class TagRow(private val maxWidth: Int, private val gapPx: Int) {
  private val fitted = mutableListOf<Placeable>()
  private var width = 0
  val chips: List<Placeable> get() = fitted

  fun addWhileFitting(chips: List<Placeable>): Int = chips.takeWhile(::addIfFitting).size

  fun addIfFitting(chip: Placeable): Boolean {
    val needed = spaceFor(chip)
    val fits = width + needed <= maxWidth
    if (fits) {
      fitted += chip
      width += needed
    }
    return fits
  }

  fun removeLast() {
    val removed = fitted.removeAt(fitted.lastIndex)
    width -= spaceFor(removed)
  }

  private fun spaceFor(chip: Placeable): Int = if (fitted.isEmpty()) chip.width else gapPx + chip.width
}

private fun SubcomposeMeasureScope.addOverflowBadge(row: TagRow, leftOut: Int, constraints: Constraints) {
  var count = leftOut
  while (!row.addIfFitting(measureMoreBadge(count, constraints)) && row.chips.isNotEmpty()) {
    row.removeLast()
    count += 1
  }
}

private fun SubcomposeMeasureScope.measureMoreBadge(
  count: Int,
  constraints: Constraints,
): Placeable = subcompose("more-$count") {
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
