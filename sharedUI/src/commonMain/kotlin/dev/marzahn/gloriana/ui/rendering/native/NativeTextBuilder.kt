package dev.marzahn.gloriana.ui.rendering.native

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import dev.marzahn.gloriana.ui.chats.StreamingCursor
import dev.marzahn.gloriana.ui.chats.dialogueSpans
import dev.marzahn.gloriana.ui.chats.hiddenNarrationMarks
import dev.marzahn.gloriana.ui.chats.narrationSpans
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_check_box
import dev.marzahn.gloriana.ui.resources.ic_check_box_outline_blank
import dev.marzahn.gloriana.ui.resources.ic_open_in_new_20
import dev.marzahn.gloriana.ui.resources.opens_in_browser
import dev.marzahn.gloriana.ui.resources.task_done
import dev.marzahn.gloriana.ui.resources.task_not_done
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.Highlights
import dev.marzahn.gloriana.ui.theme.LookColors
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private const val CODE_EM = 0.9f
private const val LINK_ICON_EM = 0.875f
private const val CHECKBOX_ICON_EM = 1.125f
private const val OBJECT_REPLACEMENT = '\uFFFC'
private const val LINK_ICON_ID = "native-link-icon"
private const val CHECKBOX_CHECKED_ID = "native-checkbox-checked"
private const val CHECKBOX_UNCHECKED_ID = "native-checkbox-unchecked"
private const val CURSOR_ID = "native-cursor"
private val CodeRadius = 4.dp
private val UnderlineWidth = 1.dp
private val CodePadding = 2.dp
private val CursorPlaceholderWidth = 4.dp

internal enum class NativeDecorationKind { Code, Link }

internal data class NativeTextDecoration(
  val kind: NativeDecorationKind,
  val start: Int,
  val end: Int,
)

internal data class BuiltNativeText(
  val text: AnnotatedString,
  val decorations: List<NativeTextDecoration>,
)

internal data class NativeTextConfig(
  val colors: LookColors,
  val surface: Color,
  val baseColor: Color,
  val highlights: Highlights,
  val opensInBrowser: String,
  val taskDone: String,
  val taskNotDone: String,
  val onLinkClick: (String) -> Unit,
  val mono: FontFamily,
  val appendCursor: Boolean = false,
)

private data class ColorOverride(val start: Int, val end: Int, val color: Color)

internal fun buildNativeText(inlines: List<NativeInline>, config: NativeTextConfig): BuiltNativeText {
  val scan = buildScanText(inlines)
  val narration = narrationSpans(scan)
  val dialogue = dialogueSpans(scan)
  val hiddenScan = hiddenNarrationMarks(narration)
  val builder = NativeAnnotatedBuilder(config, scan.length, hiddenScan)
  builder.appendAll(inlines, surface = config.surface, inNarration = false)
  return builder.finish(narration, dialogue)
}

private class NativeAnnotatedBuilder(
  private val config: NativeTextConfig,
  scanLength: Int,
  private val hiddenScan: Set<Int>,
) {
  private val out = AnnotatedString.Builder()
  private val decorations = mutableListOf<NativeTextDecoration>()
  private val narrationRanges = mutableListOf<IntRange>()
  private val colorOverrides = mutableListOf<ColorOverride>()
  private val scanToOut = IntArray(scanLength + 1)
  private var scanPos = 0

  fun appendAll(inlines: List<NativeInline>, surface: Color, inNarration: Boolean) {
    inlines.forEach { appendInline(it, surface, inNarration) }
  }

  fun finish(narration: List<IntRange>, dialogue: List<IntRange>): BuiltNativeText {
    scanToOut[scanPos] = out.length
    val narrationColor = resolveTextColor(config.highlights.narration, config.surface, config.baseColor)
    val narrationStyle = SpanStyle(color = narrationColor, fontStyle = FontStyle.Italic)
    narrationRanges.forEach { range ->
      if (range.first < range.last) out.addStyle(narrationStyle, range.first, range.last)
    }
    narration.forEach { range ->
      val start = scanToOut[range.first]
      val end = scanToOut[range.last]
      if (start < end) out.addStyle(narrationStyle, start, end)
    }
    val dialogueColor = resolveTextColor(config.highlights.dialogue, config.surface, config.baseColor)
    val dialogueStyle = SpanStyle(color = dialogueColor)
    dialogue.forEach { range ->
      val start = scanToOut[range.first]
      val end = scanToOut[range.last + 1]
      if (start < end) out.addStyle(dialogueStyle, start, end)
    }
    colorOverrides.forEach { override ->
      if (override.start < override.end) {
        out.addStyle(SpanStyle(color = override.color), override.start, override.end)
      }
    }
    if (config.appendCursor) out.appendInlineContent(CURSOR_ID)
    return BuiltNativeText(out.toAnnotatedString(), decorations.toList())
  }

  private fun appendInline(inline: NativeInline, surface: Color, inNarration: Boolean) {
    when (inline) {
      is NativeInline.Text -> appendText(inline.text, inNarration)
      NativeInline.LineBreak -> {
        scanToOut[scanPos++] = out.length
        out.append('\n')
      }
      is NativeInline.Code -> appendCode(inline.text)
      is NativeInline.Checkbox -> appendCheckbox(inline.checked)
      is NativeInline.AsWritten -> {
        scanToOut[scanPos++] = out.length
        val start = out.length
        out.append(inline.text)
        colorOverrides += ColorOverride(start, out.length, config.colors.textMuted)
      }
      is NativeInline.Span -> appendSpan(inline, surface, inNarration)
    }
  }

  private fun appendText(text: String, inNarration: Boolean) {
    val start = out.length
    text.forEach { ch ->
      scanToOut[scanPos] = out.length
      if (scanPos !in hiddenScan) out.append(ch)
      scanPos++
    }
    if (inNarration && start < out.length) narrationRanges += start..out.length
  }

  private fun appendCode(text: String) {
    scanToOut[scanPos++] = out.length
    val start = out.length
    out.withStyle(
      SpanStyle(
        fontFamily = config.mono,
        fontSize = CODE_EM.em,
        fontStyle = FontStyle.Normal,
      ),
    ) {
      append("\u2009$text\u2009")
    }
    colorOverrides += ColorOverride(start, out.length, config.colors.text)
    decorations += NativeTextDecoration(NativeDecorationKind.Code, start, out.length)
  }

  private fun appendCheckbox(checked: Boolean) {
    scanToOut[scanPos++] = out.length
    val id = if (checked) CHECKBOX_CHECKED_ID else CHECKBOX_UNCHECKED_ID
    val alt = if (checked) config.taskDone else config.taskNotDone
    out.appendInlineContent(id, alt)
  }

  private fun appendSpan(span: NativeInline.Span, surface: Color, inNarration: Boolean) {
    val style = span.style
    val effectiveSurface = style.background ?: surface
    val spanStyle = toSpanStyle(style, config.colors)
    val start = out.length
    val nextNarration = inNarration || style.isNarration

    fun emitBody() {
      if (style.quoted) {
        scanToOut[scanPos++] = out.length
        out.append('“')
      }
      appendAll(span.children, effectiveSurface, nextNarration)
      if (style.quoted) {
        scanToOut[scanPos++] = out.length
        out.append('”')
      }
    }

    val linkUrl = style.linkUrl
    if (linkUrl != null) {
      val linkStyles = TextLinkStyles(SpanStyle(color = config.baseColor))
      val annotation = LinkAnnotation.Clickable(tag = linkUrl, styles = linkStyles) {
        config.onLinkClick(linkUrl)
      }
      out.withLink(annotation) { out.withStyle(spanStyle) { emitBody() } }
      decorations += NativeTextDecoration(NativeDecorationKind.Link, start, out.length)
      out.append('\u00A0')
      out.appendInlineContent(LINK_ICON_ID, config.opensInBrowser)
    } else {
      out.withStyle(spanStyle) { emitBody() }
    }

    val resolvedColor = when {
      style.background != null -> resolveBlockTextColor(style.color, style.background)
      style.mark -> resolveBlockTextColor(style.color, config.colors.surface3)
      style.color != null -> resolveTextColor(style.color, effectiveSurface, Color.Unspecified)
      else -> Color.Unspecified
    }
    if (resolvedColor != Color.Unspecified) {
      colorOverrides += ColorOverride(start, out.length, resolvedColor)
    }
  }
}

private fun toSpanStyle(style: NativeInlineStyle, colors: LookColors): SpanStyle {
  val decoration = combineTextDecorations(style.underline, style.lineThrough)
  val background = style.background ?: if (style.mark) colors.surface3 else Color.Unspecified
  return SpanStyle(
    fontWeight = style.fontWeight,
    fontStyle = style.fontStyle,
    fontSize = style.fontSizeFactor?.em ?: TextUnit.Unspecified,
    baselineShift = style.baselineShift?.let(::BaselineShift),
    fontFamily = style.fontFamily,
    textDecoration = decoration,
    background = background,
  )
}

private fun buildScanText(inlines: List<NativeInline>): String = flattenInlines(
  inlines = inlines,
  lineBreak = "\n",
  includeQuotes = true,
  onCode = { OBJECT_REPLACEMENT.toString() },
  onCheckbox = { OBJECT_REPLACEMENT.toString() },
  onAsWritten = { OBJECT_REPLACEMENT.toString() },
)

@Composable
internal fun NativeRichText(
  inlines: List<NativeInline>,
  style: TextStyle,
  color: Color,
  surface: Color,
  highlights: Highlights,
  textAlign: TextAlign?,
  onLinkClick: (String) -> Unit,
  appendCursor: Boolean,
  modifier: Modifier = Modifier,
) {
  val colors = GlorianaTheme.colors
  val opensInBrowser = stringResource(Res.string.opens_in_browser)
  val taskDone = stringResource(Res.string.task_done)
  val taskNotDone = stringResource(Res.string.task_not_done)
  val mono = GlorianaTheme.fonts.mono
  val built = remember(
    mono,
    inlines,
    colors,
    surface,
    color,
    highlights,
    opensInBrowser,
    taskDone,
    taskNotDone,
    onLinkClick,
    appendCursor,
  ) {
    buildNativeText(
      inlines,
      NativeTextConfig(
        mono = mono,
        colors = colors,
        surface = surface,
        baseColor = color,
        highlights = highlights,
        opensInBrowser = opensInBrowser,
        taskDone = taskDone,
        taskNotDone = taskNotDone,
        onLinkClick = onLinkClick,
        appendCursor = appendCursor,
      ),
    )
  }
  var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
  val inlineContent = nativeInlineContent(style, colors, appendCursor)
  Text(
    text = built.text,
    modifier = modifier.drawBehind { layout?.let { drawNativeDecorations(it, built.decorations, colors) } },
    style = style.copy(color = color, textAlign = textAlign ?: style.textAlign),
    inlineContent = inlineContent,
    onTextLayout = { layout = it },
  )
}

@Composable
private fun nativeInlineContent(
  style: TextStyle,
  colors: LookColors,
  appendCursor: Boolean,
): Map<String, InlineTextContent> {
  val density = LocalDensity.current
  val base = mapOf(
    LINK_ICON_ID to InlineTextContent(Placeholder(LINK_ICON_EM.em, LINK_ICON_EM.em, PlaceholderVerticalAlign.Center)) {
      Icon(painterResource(Res.drawable.ic_open_in_new_20), null, Modifier.fillMaxSize(), tint = colors.textSubtle)
    },
    CHECKBOX_CHECKED_ID to InlineTextContent(
      Placeholder(CHECKBOX_ICON_EM.em, CHECKBOX_ICON_EM.em, PlaceholderVerticalAlign.Center),
    ) {
      Icon(painterResource(Res.drawable.ic_check_box), null, Modifier.fillMaxSize(), tint = colors.textMuted)
    },
    CHECKBOX_UNCHECKED_ID to InlineTextContent(
      Placeholder(CHECKBOX_ICON_EM.em, CHECKBOX_ICON_EM.em, PlaceholderVerticalAlign.Center),
    ) {
      Icon(
        painterResource(Res.drawable.ic_check_box_outline_blank),
        null,
        Modifier.fillMaxSize(),
        tint = colors.textMuted,
      )
    },
  )
  if (!appendCursor) return base
  val cursorPlaceholder = with(density) {
    Placeholder(CursorPlaceholderWidth.toPx().toSp(), style.lineHeight, PlaceholderVerticalAlign.TextCenter)
  }
  return base + (CURSOR_ID to InlineTextContent(cursorPlaceholder) { StreamingCursor() })
}

private fun DrawScope.drawNativeDecorations(
  layout: TextLayoutResult,
  decorations: List<NativeTextDecoration>,
  colors: LookColors,
) {
  decorations.forEach { decoration ->
    val end = decoration.end.coerceAtMost(layout.layoutInput.text.length)
    if (decoration.start >= end) return@forEach
    val firstLine = layout.getLineForOffset(decoration.start)
    val lastLine = layout.getLineForOffset(end - 1)
    for (line in firstLine..lastLine) {
      val left = if (line == firstLine) {
        layout.getHorizontalPosition(decoration.start, true)
      } else {
        layout.getLineLeft(line)
      }
      val right = if (line == lastLine) {
        layout.getHorizontalPosition(end, true)
      } else {
        layout.getLineRight(line)
      }
      val top = layout.getLineTop(line)
      val bottom = layout.getLineBottom(line)
      val baseline = layout.getLineBaseline(line)
      when (decoration.kind) {
        NativeDecorationKind.Link -> {
          val y = baseline + UnderlineWidth.toPx() * 2
          drawLine(colors.textSubtle, Offset(left, y), Offset(right, y), strokeWidth = UnderlineWidth.toPx())
        }
        NativeDecorationKind.Code -> {
          val inset = CodePadding.toPx()
          val topLeft = Offset(left, top + inset)
          val size = Size((right - left).coerceAtLeast(0f), (bottom - top - inset * 2).coerceAtLeast(0f))
          val radius = CornerRadius(CodeRadius.toPx())
          drawRoundRect(colors.surface2, topLeft, size, radius)
          drawRoundRect(colors.borderSubtle, topLeft, size, radius, style = Stroke(UnderlineWidth.toPx()))
        }
      }
    }
  }
}
