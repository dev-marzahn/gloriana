package dev.marzahn.gloriana.ui.rendering.native

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import kotlin.math.roundToInt

private val TableBorderWidth = 1.dp
private val CellPaddingVertical = 6.dp
private val CellPaddingHorizontal = 8.dp
private val MinColumnWidth = 48.dp
private val MaxAutoColumnWidth = 240.dp

@Composable
internal fun NativeTableView(
  table: NativeBlock.Table,
  context: NativeRenderContext,
  modifier: Modifier = Modifier,
) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing.s6)) {
    table.caption?.let { caption ->
      NativeRichText(
        inlines = caption,
        style = GlorianaTheme.type.material.labelMedium,
        messageFontSize = context.messageFontSize,
        color = colors.textMuted,
        surface = context.surface,
        highlights = context.highlights,
        textAlign = TextAlign.Center,
        onLinkClick = context.onLinkClick,
        appendCursor = false,
        modifier = Modifier.fillMaxWidth(),
      )
    }
    val columnCount = table.rows.maxOfOrNull { it.cells.size } ?: 0
    if (table.rows.isEmpty() || columnCount == 0) return@Column
    Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
      TableGrid(rowCount = table.rows.size, columnCount = columnCount, borderColor = colors.border) {
        table.rows.forEach { row ->
          for (col in 0 until columnCount) {
            TableCellView(cell = row.cells.getOrNull(col), context = context)
          }
        }
      }
    }
  }
}

@Composable
private fun TableCellView(
  cell: TableCell?,
  context: NativeRenderContext,
) {
  val colors = GlorianaTheme.colors
  val css = cell?.css ?: BlockCss.Empty
  val isHeader = cell?.header == true
  val background = css.inline.background ?: if (isHeader) colors.surface2 else Color.Unspecified
  val surface = if (background != Color.Unspecified) background else context.surface
  val textColor = textColorOn(css.inline, background, surface, context.baseColor)
  val cellContext = context.startingFontSize(css.inline, tagStyle = context.baseStyle)
  val cellStyle = cellContext.baseStyle.copy(
    fontWeight = css.inline.fontWeight ?: if (isHeader) FontWeight.SemiBold else FontWeight.Normal,
    fontStyle = css.inline.fontStyle ?: context.baseStyle.fontStyle,
    textAlign = css.inline.textAlign ?: TextAlign.Start,
  )
  val cellModifier = Modifier
    .then(if (background != Color.Unspecified) Modifier.background(background) else Modifier)
    .padding(horizontal = CellPaddingHorizontal, vertical = CellPaddingVertical)
  Box(cellModifier) {
    if (cell != null && cell.blocks.isNotEmpty()) {
      NativeBlocksColumn(
        blocks = cell.blocks,
        context = cellContext.copy(
          baseStyle = cellStyle,
          baseColor = textColor,
          surface = surface,
          defaultAlign = css.inline.textAlign,
        ),
        appendCursor = false,
      )
    }
  }
}

private class TableGridMetrics {
  var columnOffsets: IntArray = IntArray(0)
  var rowOffsets: IntArray = IntArray(0)
}

@Composable
private fun TableGrid(
  rowCount: Int,
  columnCount: Int,
  borderColor: Color,
  content: @Composable () -> Unit,
) {
  val metrics = remember { TableGridMetrics() }
  Layout(
    content = content,
    modifier = Modifier.drawBehind { drawTableGrid(metrics.columnOffsets, metrics.rowOffsets, borderColor) },
  ) { measurables, constraints ->
    val colWidths = measureColumnWidths(
      measurables = measurables,
      columnCount = columnCount,
      minColPx = MinColumnWidth.roundToPx(),
      maxColPx = MaxAutoColumnWidth.roundToPx(),
      minTotalWidth = constraints.minWidth,
    )
    val rowHeights = measureRowHeights(measurables, rowCount, columnCount, colWidths)
    val finalPlaceables = measurables.mapIndexed { index, measurable ->
      measurable.measure(Constraints.fixed(colWidths[index % columnCount], rowHeights[index / columnCount]))
    }
    val xOffsets = cumulativeOffsets(colWidths)
    val yOffsets = cumulativeOffsets(rowHeights)
    metrics.columnOffsets = xOffsets
    metrics.rowOffsets = yOffsets
    layout(xOffsets.last(), yOffsets.last()) {
      finalPlaceables.forEachIndexed { index, placeable ->
        placeable.placeRelative(xOffsets[index % columnCount], yOffsets[index / columnCount])
      }
    }
  }
}

private fun measureColumnWidths(
  measurables: List<Measurable>,
  columnCount: Int,
  minColPx: Int,
  maxColPx: Int,
  minTotalWidth: Int,
): IntArray {
  val colWidths = IntArray(columnCount) { minColPx }
  measurables.forEachIndexed { index, measurable ->
    val col = index % columnCount
    val natural = measurable.maxIntrinsicWidth(Constraints.Infinity).coerceIn(minColPx, maxColPx)
    if (natural > colWidths[col]) colWidths[col] = natural
  }
  val total = colWidths.sum()
  if (total in 1 until minTotalWidth) {
    val perCol = ((minTotalWidth - total).toFloat() / columnCount).roundToInt()
    for (col in 0 until columnCount) colWidths[col] += perCol
  }
  return colWidths
}

private fun measureRowHeights(
  measurables: List<Measurable>,
  rowCount: Int,
  columnCount: Int,
  colWidths: IntArray,
): IntArray {
  val rowHeights = IntArray(rowCount)
  measurables.forEachIndexed { index, measurable ->
    val col = index % columnCount
    val row = index / columnCount
    val height = measurable.maxIntrinsicHeight(colWidths[col])
    if (height > rowHeights[row]) rowHeights[row] = height
  }
  return rowHeights
}

private fun cumulativeOffsets(sizes: IntArray): IntArray {
  val offsets = IntArray(sizes.size + 1)
  for (i in sizes.indices) offsets[i + 1] = offsets[i] + sizes[i]
  return offsets
}

private fun DrawScope.drawTableGrid(columnOffsets: IntArray, rowOffsets: IntArray, borderColor: Color) {
  if (columnOffsets.size < 2 || rowOffsets.size < 2) return
  val stroke = TableBorderWidth.toPx()
  val half = stroke / 2f
  columnOffsets.forEachIndexed { index, x ->
    val pos = when (index) {
      0 -> half
      columnOffsets.lastIndex -> size.width - half
      else -> x.toFloat()
    }
    drawLine(borderColor, Offset(pos, 0f), Offset(pos, size.height), strokeWidth = stroke)
  }
  rowOffsets.forEachIndexed { index, y ->
    val pos = when (index) {
      0 -> half
      rowOffsets.lastIndex -> size.height - half
      else -> y.toFloat()
    }
    drawLine(borderColor, Offset(0f, pos), Offset(size.width, pos), strokeWidth = stroke)
  }
}
