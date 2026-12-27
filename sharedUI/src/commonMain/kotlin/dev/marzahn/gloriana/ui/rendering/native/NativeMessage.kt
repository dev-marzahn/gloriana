package dev.marzahn.gloriana.ui.rendering.native

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.chats.StreamingCursor
import dev.marzahn.gloriana.ui.images.WrittenImage
import dev.marzahn.gloriana.ui.rendering.blocks.BlockStates
import dev.marzahn.gloriana.ui.rendering.blocks.rememberLocalBlockStates
import dev.marzahn.gloriana.ui.rendering.tree.RenderTree
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.Highlights

private val QuoteBar = 2.dp
private val QuoteInset = 12.dp

internal data class NativeRenderContext(
  val baseStyle: TextStyle,
  val paint: TextPaint,
  val messageFontSize: TextUnit,
  val highlights: Highlights,
  val onLinkClick: (String) -> Unit,
  val defaultAlign: TextAlign? = null,
  val blockStates: BlockStates,
  val sectionStyle: TextStyle,
  val summaryStyle: TextStyle,
  val listLook: ListLook = ListLook.Message,
) {
  fun inside(
    css: InlineCss,
    tagStyle: TextStyle = baseStyle,
    appFill: Color = Color.Transparent,
  ): NativeRenderContext = copy(
    baseStyle = tagStyle.inside(css, parent = baseStyle),
    paint = paint.inside(css, appFill),
    defaultAlign = css.textAlign ?: defaultAlign,
    sectionStyle = sectionStyle.inside(css, parent = sectionStyle),
    summaryStyle = summaryStyle.inside(css, parent = summaryStyle),
  )

  private fun TextStyle.inside(css: InlineCss, parent: TextStyle): TextStyle =
    startingFontSize(css, messageFontSize, parent).styledBy(css)
}

internal enum class ListLook { Message, Section }

@Composable
fun NativeMessage(
  tree: RenderTree,
  onLinkClick: (String) -> Unit,
  modifier: Modifier = Modifier,
  style: TextStyle = GlorianaTheme.type.message,
  color: Color = GlorianaTheme.colors.text,
  panel: Color = GlorianaTheme.chat.characterBubble.container,
  highlights: Highlights = GlorianaTheme.chat.highlights,
  writing: Boolean = false,
  blockStates: BlockStates = rememberLocalBlockStates(),
) {
  val blocks = remember(tree) { walkNativeTree(tree) }
  val context = NativeRenderContext(
    baseStyle = style,
    paint = TextPaint(color, panel),
    messageFontSize = style.fontSize,
    highlights = highlights,
    onLinkClick = onLinkClick,
    blockStates = blockStates,
    sectionStyle = GlorianaTheme.type.readingSmall,
    summaryStyle = style,
  )
  if (blocks.isEmpty()) {
    if (writing) Box(modifier) { StreamingCursor() }
    return
  }
  NativeBlocksColumn(blocks, context, appendCursor = writing, modifier = modifier)
}

@Composable
internal fun NativeBlocksColumn(
  blocks: List<NativeBlock>,
  context: NativeRenderContext,
  appendCursor: Boolean,
  modifier: Modifier = Modifier,
) {
  Column(modifier, verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8)) {
    blocks.forEachIndexed { index, block ->
      NativeBlockView(block, context, appendCursor = appendCursor && index == blocks.lastIndex)
    }
    if (appendCursor && blocks.isEmpty()) StreamingCursor()
  }
}

@Composable
private fun NativeBlockView(
  block: NativeBlock,
  context: NativeRenderContext,
  appendCursor: Boolean,
) {
  val onAppFill = block is NativeBlock.Preformatted || block is NativeBlock.Details
  val appFill = if (onAppFill) GlorianaTheme.colors.surface2 else Color.Transparent
  val blockContext = context.inside(block.css.inline, tagStyle(block, context.baseStyle), appFill)
  val paint = blockContext.paint
  when (block) {
    is NativeBlock.TextBlock -> TextBlockView(block, blockContext, appendCursor)
    is NativeBlock.Container -> ContainerBlockView(block, blockContext, appendCursor)
    is NativeBlock.Quote -> QuoteBlockView(block, blockContext, appendCursor)
    is NativeBlock.ItemList -> ItemListBlockView(block, blockContext, appendCursor)
    is NativeBlock.Details -> DetailsBlockView(block, blockContext, appendCursor)
    is NativeBlock.Preformatted -> LeafBlockWithCursor(appendCursor) { PreformattedBlockView(block, blockContext) }
    is NativeBlock.Rule -> LeafBlockWithCursor(appendCursor) {
      HorizontalDivider(
        modifier = Modifier.blockBox(block.css, paint.fill, GlorianaTheme.colors.border),
        thickness = 1.dp,
        color = GlorianaTheme.colors.border,
      )
    }
    is NativeBlock.Table -> LeafBlockWithCursor(appendCursor) {
      NativeTableView(block, blockContext, Modifier.blockBox(block.css, paint.fill, GlorianaTheme.colors.border))
    }
    is NativeBlock.Image -> LeafBlockWithCursor(appendCursor) { ImageBlockView(block) }
    is NativeBlock.AsWritten -> LeafBlockWithCursor(appendCursor) {
      Text(block.text, style = blockContext.baseStyle, color = paint.appColor(GlorianaTheme.colors.textMuted))
    }
  }
}

@Composable
private fun LeafBlockWithCursor(appendCursor: Boolean, content: @Composable () -> Unit) {
  content()
  if (appendCursor) StreamingCursor()
}

@Composable
private fun TextBlockView(
  block: NativeBlock.TextBlock,
  context: NativeRenderContext,
  appendCursor: Boolean,
) {
  val fill = context.paint.fill
  val align = context.defaultAlign
  val boxModifier = Modifier
    .then(if (align != null || fill.alpha > 0f || block.css.border != null) Modifier.fillMaxWidth() else Modifier)
    .blockBox(block.css, fill, GlorianaTheme.colors.border)
  NativeRichText(
    inlines = block.inlines,
    style = context.baseStyle,
    messageFontSize = context.messageFontSize,
    paint = context.paint,
    highlights = context.highlights,
    textAlign = align,
    onLinkClick = context.onLinkClick,
    appendCursor = appendCursor,
    modifier = boxModifier,
  )
}

@Composable
private fun ContainerBlockView(
  block: NativeBlock.Container,
  context: NativeRenderContext,
  appendCursor: Boolean,
) {
  NativeBlocksColumn(
    blocks = block.blocks,
    context = context,
    appendCursor = appendCursor,
    modifier = Modifier.fillMaxWidth().blockBox(block.css, context.paint.fill, GlorianaTheme.colors.border),
  )
}

@Composable
private fun QuoteBlockView(
  block: NativeBlock.Quote,
  context: NativeRenderContext,
  appendCursor: Boolean,
) {
  val colors = GlorianaTheme.colors
  val bar = Modifier.drawBehind { drawRect(colors.borderStrong, size = size.copy(width = QuoteBar.toPx())) }
  NativeBlocksColumn(
    blocks = block.blocks,
    context = context,
    appendCursor = appendCursor,
    modifier = Modifier
      .fillMaxWidth()
      .blockBox(block.css, context.paint.fill, colors.border)
      .then(bar)
      .padding(start = QuoteInset),
  )
}

@Composable
private fun PreformattedBlockView(
  block: NativeBlock.Preformatted,
  context: NativeRenderContext,
) {
  val colors = GlorianaTheme.colors
  val shape = block.css.borderRadius?.let(::RoundedCornerShape) ?: GlorianaTheme.shapes.tag
  Box(
    Modifier
      .fillMaxWidth()
      .marginOf(block.css.margin)
      .background(context.paint.fill, shape)
      .border(1.dp, block.css.border?.color ?: colors.borderSubtle, shape)
      .horizontalScroll(rememberScrollState())
      .padding(GlorianaTheme.spacing.s10),
  ) {
    Text(text = block.text, style = context.baseStyle, color = context.paint.drawn, softWrap = false)
  }
}

@Composable
private fun ImageBlockView(image: NativeBlock.Image) {
  val sizeModifier = Modifier
    .marginOf(image.css.margin)
    .then(image.width?.let { Modifier.widthIn(max = it) } ?: Modifier)
    .then(image.height?.let { Modifier.heightIn(max = it) } ?: Modifier)
  WrittenImage(image.src, image.alt, sizeModifier)
}
