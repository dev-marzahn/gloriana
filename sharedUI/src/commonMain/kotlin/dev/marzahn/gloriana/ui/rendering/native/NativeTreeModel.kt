package dev.marzahn.gloriana.ui.rendering.native

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp

enum class TextBlockRole {
  Paragraph,
  Heading1,
  Heading2,
  Heading3,
  Heading4,
  Heading5,
  Heading6,
}

enum class TaskCheckbox {
  Checked,
  Unchecked,
}

enum class OrderedListType {
  Decimal,
  LowerAlpha,
  UpperAlpha,
  LowerRoman,
  UpperRoman,
}

data class ListItem(
  val markerValue: Int?,
  val task: TaskCheckbox?,
  val blocks: List<NativeBlock>,
  val css: BlockCss = BlockCss.Empty,
)

data class TableCell(
  val header: Boolean,
  val blocks: List<NativeBlock>,
  val css: BlockCss = BlockCss.Empty,
)

data class TableRow(
  val cells: List<TableCell>,
)

sealed interface NativeBlock {
  val css: BlockCss

  data class TextBlock(
    val inlines: List<NativeInline>,
    val role: TextBlockRole = TextBlockRole.Paragraph,
    override val css: BlockCss = BlockCss.Empty,
  ) : NativeBlock

  data class Container(
    val blocks: List<NativeBlock>,
    override val css: BlockCss = BlockCss.Empty,
  ) : NativeBlock

  data class Quote(
    val blocks: List<NativeBlock>,
    override val css: BlockCss = BlockCss.Empty,
  ) : NativeBlock

  data class Preformatted(
    val text: String,
    override val css: BlockCss = BlockCss.Empty,
  ) : NativeBlock

  data class Rule(
    override val css: BlockCss = BlockCss.Empty,
  ) : NativeBlock

  data class ItemList(
    val ordered: Boolean,
    val start: Int = 1,
    val listType: OrderedListType = OrderedListType.Decimal,
    val items: List<ListItem>,
    override val css: BlockCss = BlockCss.Empty,
  ) : NativeBlock

  data class Table(
    val caption: List<NativeInline>?,
    val rows: List<TableRow>,
    override val css: BlockCss = BlockCss.Empty,
  ) : NativeBlock

  data class Details(
    val summary: List<NativeInline>,
    val openByDefault: Boolean,
    val blocks: List<NativeBlock>,
    override val css: BlockCss = BlockCss.Empty,
  ) : NativeBlock

  data class Image(
    val src: String,
    val alt: String,
    val width: Dp? = null,
    val height: Dp? = null,
    override val css: BlockCss = BlockCss.Empty,
  ) : NativeBlock

  data class AsWritten(
    val text: String,
  ) : NativeBlock {
    override val css: BlockCss get() = BlockCss.Empty
  }
}

internal fun NativeBlock.containsDetails(): Boolean = when (this) {
  is NativeBlock.Details -> true
  is NativeBlock.Container -> blocks.any(NativeBlock::containsDetails)
  is NativeBlock.Quote -> blocks.any(NativeBlock::containsDetails)
  is NativeBlock.ItemList -> items.any { item -> item.blocks.any(NativeBlock::containsDetails) }
  is NativeBlock.Table -> rows.any { row -> row.cells.any { cell -> cell.blocks.any(NativeBlock::containsDetails) } }
  is NativeBlock.TextBlock, is NativeBlock.Preformatted, is NativeBlock.Rule,
  is NativeBlock.Image, is NativeBlock.AsWritten -> false
}

data class NativeInlineStyle(
  val css: InlineCss = InlineCss.Empty,
  val isNarration: Boolean = false,
  val mark: Boolean = false,
  val baselineShift: Float? = null,
  val fontFamily: FontFamily? = null,
  val quoted: Boolean = false,
  val linkUrl: String? = null,
)

sealed interface NativeInline {
  data class Text(val text: String) : NativeInline

  data object LineBreak : NativeInline

  data class Span(val style: NativeInlineStyle, val children: List<NativeInline>) : NativeInline

  data class Code(val text: String) : NativeInline

  data class Checkbox(val checked: Boolean) : NativeInline

  data class AsWritten(val text: String) : NativeInline
}

internal data class NativeSpokenLabels(
  val imageWithoutAlt: String,
  val taskDone: String,
  val taskNotDone: String,
)
