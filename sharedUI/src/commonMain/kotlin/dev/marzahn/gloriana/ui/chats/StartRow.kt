package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.marzahn.gloriana.ui.components.DefaultMark
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.RowTile
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_chevron_right
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import kotlin.math.roundToInt

private val StartRowHeight = 64.dp
private val ChevronSize = 20.dp
private const val PICKER_LINE_MAX_LINES = 2
internal const val START_ROW_TILE_TAG = "start_row_tile"
internal const val START_ROW_CHEVRON_TAG = "start_row_chevron"

private enum class StartRowSlot { Tile, Text, Chevron }

@Composable
internal fun StartRow(
  icon: DrawableResource,
  kind: String,
  value: String,
  line: String?,
  enabled: Boolean,
  onClick: () -> Unit,
  lineMaxLines: Int = PICKER_LINE_MAX_LINES,
  showDefaultMark: Boolean = false,
  valueMuted: Boolean = false,
) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val type = GlorianaTheme.type.material
  val hasLine = !line.isNullOrBlank()
  val anchorLinesHeight = firstThreeLinesHeight(type, hasLine)
  val measurePolicy = remember(spacing.s12, anchorLinesHeight) {
    startRowMeasurePolicy(spacing.s12, anchorLinesHeight)
  }
  Layout(
    content = {
      RowTile(icon, ListDensity.Screen, Modifier.layoutId(StartRowSlot.Tile).testTag(START_ROW_TILE_TAG))
      Column(Modifier.layoutId(StartRowSlot.Text)) {
        Text(kind, style = type.labelMedium, color = colors.textSubtle)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.s6)) {
          Text(
            value,
            Modifier.weight(1f, fill = false),
            style = type.bodyLarge,
            color = if (valueMuted) colors.textSubtle else colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          DefaultMark(showDefaultMark)
        }
        if (hasLine) {
          Text(
            line,
            style = type.bodyMedium,
            color = colors.textMuted,
            maxLines = lineMaxLines,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
      Icon(
        painterResource(Res.drawable.ic_chevron_right),
        null,
        Modifier.layoutId(StartRowSlot.Chevron).size(ChevronSize).testTag(START_ROW_CHEVRON_TAG),
        tint = colors.textSubtle,
      )
    },
    modifier = Modifier
      .fillMaxWidth()
      .tappable(GlorianaTheme.shapes.control, enabled = enabled, onClick = onClick)
      .heightIn(min = StartRowHeight)
      .padding(horizontal = spacing.s8, vertical = spacing.s8),
    measurePolicy = measurePolicy,
  )
}

private fun firstThreeLinesHeight(type: Typography, hasLine: Boolean): TextUnit = (
  type.labelMedium.lineHeight.value +
    type.bodyLarge.lineHeight.value +
    if (hasLine) type.bodyMedium.lineHeight.value else 0f
  ).sp

private fun startRowMeasurePolicy(gap: Dp, anchorLinesHeight: TextUnit) =
  MeasurePolicy { measurables, constraints ->
    val gapPx = gap.roundToPx()
    val loose = constraints.copy(minWidth = 0, minHeight = 0)
    val tile = measurables.first { it.layoutId == StartRowSlot.Tile }.measure(loose)
    val chevron = measurables.first { it.layoutId == StartRowSlot.Chevron }.measure(loose)
    val textWidth = (constraints.maxWidth - tile.width - chevron.width - gapPx * 2).coerceAtLeast(0)
    val text = measurables.first { it.layoutId == StartRowSlot.Text }
      .measure(loose.copy(minWidth = textWidth, maxWidth = textWidth))
    val tileOffset = ((anchorLinesHeight.toPx() - tile.height) / 2f).coerceAtLeast(0f).roundToInt()
    val height = maxOf(text.height, constraints.minHeight)
    val textTop = (height - text.height) / 2
    val tileTop = textTop + tileOffset
    val chevronTop = tileTop + (tile.height - chevron.height) / 2
    layout(constraints.maxWidth, height) {
      tile.placeRelative(0, tileTop)
      text.placeRelative(tile.width + gapPx, textTop)
      chevron.placeRelative(constraints.maxWidth - chevron.width, chevronTop)
    }
  }
