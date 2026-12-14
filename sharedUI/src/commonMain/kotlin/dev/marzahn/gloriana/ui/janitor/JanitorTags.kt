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

@Composable
internal fun JanitorSingleLineTags(tags: List<String>, modifier: Modifier = Modifier) {
  if (tags.isEmpty()) return
  val gap = GlorianaTheme.spacing.s6
  SubcomposeLayout(modifier) { constraints ->
    val gapPx = gap.roundToPx()
    val shown = measureSingleLineTags(tags, constraints, gapPx)
    val height = shown.maxOfOrNull { it.height } ?: 0
    val width = shown.sumOf { it.width } + gapPx * (shown.size - 1).coerceAtLeast(0)
    layout(constraints.constrainWidth(width), constraints.constrainHeight(height)) {
      var x = 0
      shown.forEach { placeable ->
        placeable.placeRelative(x, (height - placeable.height) / 2)
        x += placeable.width + gapPx
      }
    }
  }
}

private fun SubcomposeMeasureScope.measureSingleLineTags(
  tags: List<String>,
  constraints: Constraints,
  gapPx: Int,
): List<Placeable> {
  val maxWidth = constraints.maxWidth
  val loose = Constraints(maxWidth = maxWidth, maxHeight = constraints.maxHeight)
  val natural = tags.mapIndexed { index, tag ->
    subcompose("tag-$index") { JanitorTagChip(tag) }.first().measure(Constraints())
  }
  val totalWidth = natural.sumOf { it.width } + gapPx * (natural.size - 1)
  if (totalWidth <= maxWidth) return natural

  var fitCount = 0
  var usedWidth = 0
  for (item in natural) {
    val needed = if (fitCount == 0) item.width else gapPx + item.width
    if (usedWidth + needed <= maxWidth) {
      usedWidth += needed
      fitCount += 1
    } else {
      break
    }
  }
  return buildOverflowTags(tags, natural, fitCount, usedWidth, gapPx, loose)
}

private fun SubcomposeMeasureScope.buildOverflowTags(
  tags: List<String>,
  natural: List<Placeable>,
  initialFitCount: Int,
  initialUsedWidth: Int,
  gapPx: Int,
  loose: Constraints,
): List<Placeable> {
  val maxWidth = loose.maxWidth
  val probeRemaining = (tags.size - initialFitCount).coerceAtLeast(1)
  val probeBadge = measureMoreBadge("more-probe", probeRemaining, loose)
  var count = initialFitCount
  var width = initialUsedWidth
  while (count > 0 && width + gapPx + probeBadge.width > maxWidth) {
    count -= 1
    val removed = natural[count].width
    width -= if (count == 0) removed else gapPx + removed
  }
  val shown = mutableListOf<Placeable>()
  if (count == 0) {
    val restCount = tags.size - 1
    val badge = when {
      restCount <= 0 -> null
      restCount == probeRemaining -> probeBadge
      else -> measureMoreBadge("more-final", restCount, loose)
    }
    val firstMax = (maxWidth - (badge?.let { gapPx + it.width } ?: 0)).coerceAtLeast(0)
    val first = subcompose("first-ellipsized") { JanitorTagChip(tags.first()) }
      .first()
      .measure(Constraints(maxWidth = firstMax, maxHeight = loose.maxHeight))
    shown.add(first)
    if (badge != null && first.width + gapPx + badge.width <= maxWidth) shown.add(badge)
    return shown
  }
  shown.addAll(natural.subList(0, count))
  val finalRemaining = tags.size - count
  val badge = if (finalRemaining == probeRemaining) {
    probeBadge
  } else {
    measureMoreBadge("more-final", finalRemaining, loose)
  }
  if (width + gapPx + badge.width <= maxWidth) shown.add(badge)
  return shown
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
  val shape = GlorianaTheme.shapes.control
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
