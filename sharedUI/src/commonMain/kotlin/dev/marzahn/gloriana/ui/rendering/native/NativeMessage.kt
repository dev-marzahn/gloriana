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
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.chats.StreamingCursor
import dev.marzahn.gloriana.ui.images.WrittenImage
import dev.marzahn.gloriana.ui.rendering.blocks.BlockStates
import dev.marzahn.gloriana.ui.rendering.blocks.rememberLocalBlockStates
import dev.marzahn.gloriana.ui.rendering.tree.RenderTree
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.Highlights

private const val CODE_BLOCK_SCALE = 0.9f
private val QuoteBar = 2.dp
private val QuoteInset = 12.dp

internal data class NativeRenderContext(
  val baseStyle: TextStyle,
  val baseColor: Color,
  val surface: Color,
  val highlights: Highlights,
  val onLinkClick: (String) -> Unit,
  val defaultAlign: TextAlign? = null,
  val blockStates: BlockStates,
  val sectionStyle: TextStyle,
  val summaryStyle: TextStyle,
  val listLook: ListLook = ListLook.Message,
)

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
    baseColor = color,
    surface = panel,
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
  when (block) {
    is NativeBlock.TextBlock -> TextBlockView(block, context, appendCursor)
    is NativeBlock.Container -> ContainerBlockView(block, context, appendCursor)
    is NativeBlock.Quote -> QuoteBlockView(block, context, appendCursor)
    is NativeBlock.ItemList -> ItemListBlockView(block, context, appendCursor)
    is NativeBlock.Details -> DetailsBlockView(block, context, appendCursor)
    is NativeBlock.Preformatted -> LeafBlockWithCursor(appendCursor) { PreformattedBlockView(block, context) }
    is NativeBlock.Rule -> LeafBlockWithCursor(appendCursor) {
      HorizontalDivider(
        modifier = Modifier.blockBox(block.css, GlorianaTheme.colors.border),
        thickness = 1.dp,
        color = GlorianaTheme.colors.border,
      )
    }
    is NativeBlock.Table -> LeafBlockWithCursor(appendCursor) {
      NativeTableView(block, context, Modifier.blockBox(block.css, GlorianaTheme.colors.border))
    }
    is NativeBlock.Image -> LeafBlockWithCursor(appendCursor) { ImageBlockView(block) }
    is NativeBlock.AsWritten -> LeafBlockWithCursor(appendCursor) {
      Text(block.text, style = context.baseStyle, color = GlorianaTheme.colors.textMuted)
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
  val base = roleStyle(block.role, context.baseStyle)
  val styled = applyInlineCssToTextStyle(base, block.css.inline)
  val blockBg = block.css.inline.background
  val surface = blockBg ?: context.surface
  val textColor = textColorOn(block.css.inline, blockBg ?: Color.Unspecified, surface, context.baseColor)
  val align = block.css.textAlign ?: context.defaultAlign
  val boxModifier = Modifier
    .then(if (align != null || blockBg != null || block.css.border != null) Modifier.fillMaxWidth() else Modifier)
    .blockBox(block.css, GlorianaTheme.colors.border)
  NativeRichText(
    inlines = block.inlines,
    style = styled,
    color = textColor,
    surface = surface,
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
  val blockBg = block.css.inline.background
  val nextSurface = blockBg ?: context.surface
  val nextColor = textColorOn(block.css.inline, blockBg ?: Color.Unspecified, nextSurface, context.baseColor)
  val nextContext = context.copy(
    baseStyle = applyInlineCssToTextStyle(context.baseStyle, block.css.inline),
    summaryStyle = applyInlineCssToTextStyle(context.summaryStyle, block.css.inline),
    baseColor = nextColor,
    surface = nextSurface,
    defaultAlign = block.css.textAlign ?: context.defaultAlign,
  )
  NativeBlocksColumn(
    blocks = block.blocks,
    context = nextContext,
    appendCursor = appendCursor,
    modifier = Modifier.fillMaxWidth().blockBox(block.css, GlorianaTheme.colors.border),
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
      .blockBox(block.css, colors.border)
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
  val bg = block.css.inline.background ?: colors.surface2
  val textColor = textColorOn(block.css.inline, bg, bg, colors.text)
  val codeStyle = context.baseStyle.copy(
    fontFamily = GlorianaTheme.fonts.mono,
    fontSize = context.baseStyle.fontSize * CODE_BLOCK_SCALE,
  )
  Box(
    Modifier
      .fillMaxWidth()
      .marginOf(block.css.margin)
      .background(bg, shape)
      .border(1.dp, block.css.border?.color ?: colors.borderSubtle, shape)
      .horizontalScroll(rememberScrollState())
      .padding(GlorianaTheme.spacing.s10),
  ) {
    Text(text = block.text, style = codeStyle, color = textColor, softWrap = false)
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

@Composable
@ReadOnlyComposable
private fun roleStyle(role: TextBlockRole, base: TextStyle): TextStyle {
  val material = GlorianaTheme.type.material
  val display = GlorianaTheme.fonts.display
  return when (role) {
    TextBlockRole.Paragraph -> base
    TextBlockRole.Heading1, TextBlockRole.Heading2, TextBlockRole.Heading3 -> material.titleLarge
    TextBlockRole.Heading4, TextBlockRole.Heading5, TextBlockRole.Heading6 ->
      material.titleMedium.copy(fontFamily = display)
  }
}

private fun applyInlineCssToTextStyle(base: TextStyle, css: InlineCss): TextStyle = base.copy(
  fontWeight = css.fontWeight ?: base.fontWeight,
  fontStyle = css.fontStyle ?: base.fontStyle,
  fontSize = css.fontSizeFactor?.let { base.fontSize * it } ?: base.fontSize,
  textDecoration = combineTextDecorations(css.underline, css.lineThrough, base.textDecoration),
)
