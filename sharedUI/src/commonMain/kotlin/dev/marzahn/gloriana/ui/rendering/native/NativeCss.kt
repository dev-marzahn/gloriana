package dev.marzahn.gloriana.ui.rendering.native

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import dev.marzahn.gloriana.ui.rendering.pipeline.CssDeclaration
import dev.marzahn.gloriana.ui.rendering.pipeline.CssDeclarations

private const val MIN_CONTRAST_RATIO = 3f
private const val CONTRAST_OFFSET = 0.05f

private val InlinePropertyHandlers: Map<String, (InlineCss, String) -> InlineCss> = mapOf(
  "color" to { css, value -> parseColor(value)?.let { css.copy(color = it) } ?: css },
  "background-color" to { css, value -> parseColor(value)?.let { css.copy(background = it) } ?: css },
  "font-weight" to { css, value -> parseFontWeight(value)?.let { css.copy(fontWeight = it) } ?: css },
  "font-style" to { css, value -> parseFontStyle(value)?.let { css.copy(fontStyle = it) } ?: css },
  "font-size" to { css, value -> parseRelativeFontSize(value)?.let { css.copy(fontSizeFactor = it) } ?: css },
  "text-decoration" to ::applyTextDecoration,
)

private val BlockPropertyHandlers: Map<String, (BlockCss, String) -> BlockCss> = mapOf(
  "text-align" to { css, value -> parseTextAlign(value)?.let { css.copy(textAlign = it) } ?: css },
  "padding" to { css, value -> parseEdges(value)?.let { css.copy(padding = it) } ?: css },
  "margin" to { css, value -> parseEdges(value)?.let { css.copy(margin = it) } ?: css },
  "border" to { css, value -> parseBorder(value)?.let { css.copy(border = it) } ?: css },
  "border-radius" to { css, value -> parseBoxLength(value)?.let { css.copy(borderRadius = it) } ?: css },
)

data class CssEdges(
  val top: Dp,
  val end: Dp,
  val bottom: Dp,
  val start: Dp,
)

data class CssBorder(
  val width: Dp,
  val color: Color?,
)

data class InlineCss(
  val color: Color? = null,
  val background: Color? = null,
  val fontWeight: FontWeight? = null,
  val fontStyle: FontStyle? = null,
  val fontSizeFactor: Float? = null,
  val underline: Boolean? = null,
  val lineThrough: Boolean? = null,
) {
  companion object {
    val Empty = InlineCss()
  }
}

data class BlockCss(
  val inline: InlineCss = InlineCss.Empty,
  val textAlign: TextAlign? = null,
  val padding: CssEdges? = null,
  val margin: CssEdges? = null,
  val border: CssBorder? = null,
  val borderRadius: Dp? = null,
) {
  companion object {
    val Empty = BlockCss()
  }
}

internal fun parseInlineCss(style: String): InlineCss {
  val declarations = style.takeIf(String::isNotBlank)?.let(CssDeclarations::parse) ?: return InlineCss.Empty
  return applyInlineDeclarations(declarations)
}

internal fun parseBlockCss(style: String, alignAttribute: String? = null): BlockCss {
  val fromAttr = parseTextAlign(alignAttribute)
  val declarations = style.takeIf(String::isNotBlank)?.let(CssDeclarations::parse)
  return if (declarations == null) {
    if (fromAttr == null) BlockCss.Empty else BlockCss(textAlign = fromAttr)
  } else {
    declarations.fold(BlockCss(inline = applyInlineDeclarations(declarations), textAlign = fromAttr)) { acc, decl ->
      BlockPropertyHandlers[decl.property]?.invoke(acc, decl.value) ?: acc
    }
  }
}

internal fun contrastRatio(foreground: Color, background: Color): Float {
  val lighter = maxOf(foreground.luminance(), background.luminance())
  val darker = minOf(foreground.luminance(), background.luminance())
  return (lighter + CONTRAST_OFFSET) / (darker + CONTRAST_OFFSET)
}

internal fun resolveTextColor(requested: Color?, surface: Color, fallback: Color): Color =
  if (requested != null && contrastRatio(requested, surface) >= MIN_CONTRAST_RATIO) requested else fallback

internal fun resolveBlockTextColor(requested: Color?, blockBackground: Color): Color {
  val blackContrast = contrastRatio(Color.Black, blockBackground)
  val whiteContrast = contrastRatio(Color.White, blockBackground)
  val fallback = if (whiteContrast >= blackContrast) Color.White else Color.Black
  return resolveTextColor(requested, blockBackground, fallback)
}

internal fun textColorOn(
  inline: InlineCss,
  background: Color,
  surface: Color,
  baseColor: Color,
): Color = when {
  inline.background != null -> resolveBlockTextColor(inline.color, inline.background)
  background != Color.Unspecified -> resolveTextColor(
    inline.color ?: baseColor,
    background,
    resolveBlockTextColor(inline.color, background),
  )
  inline.color != null -> resolveTextColor(inline.color, surface, baseColor)
  else -> baseColor
}

internal fun combineTextDecorations(
  underline: Boolean?,
  lineThrough: Boolean?,
  fallback: TextDecoration? = null,
): TextDecoration? {
  val list = buildList {
    if (underline == true) add(TextDecoration.Underline)
    if (lineThrough == true) add(TextDecoration.LineThrough)
  }
  return when {
    list.isEmpty() && (underline == false || lineThrough == false) -> TextDecoration.None
    list.isEmpty() -> fallback
    else -> TextDecoration.combine(list)
  }
}

private fun applyInlineDeclarations(declarations: List<CssDeclaration>): InlineCss =
  declarations.fold(InlineCss.Empty) { acc, decl ->
    InlinePropertyHandlers[decl.property]?.invoke(acc, decl.value) ?: acc
  }
