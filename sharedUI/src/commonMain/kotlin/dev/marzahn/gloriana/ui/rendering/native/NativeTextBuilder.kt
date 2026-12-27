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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isUnspecified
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
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import dev.marzahn.gloriana.ui.chats.StreamingCursor
import dev.marzahn.gloriana.ui.chats.dialogueSpans
import dev.marzahn.gloriana.ui.chats.hiddenNarrationMarks
import dev.marzahn.gloriana.ui.chats.narrationSpans
import dev.marzahn.gloriana.ui.components.TextDecorationKind
import dev.marzahn.gloriana.ui.components.TextDecorationSpan
import dev.marzahn.gloriana.ui.components.drawTextDecorations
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
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private const val CODE_EM = 0.9f
private const val LINK_ICON_EM = 0.875f
private const val CHECKBOX_ICON_EM = 1.125f
private const val OBJECT_REPLACEMENT = '\uFFFC'
private const val CURSOR_ID = "native-cursor"
private val CursorPlaceholderWidth = 4.dp

internal enum class InlineIcon(val drawable: DrawableResource, val em: Float) {
  Link(Res.drawable.ic_open_in_new_20, LINK_ICON_EM),
  Checked(Res.drawable.ic_check_box, CHECKBOX_ICON_EM),
  Unchecked(Res.drawable.ic_check_box_outline_blank, CHECKBOX_ICON_EM),
}

internal data class TintedIcon(val icon: InlineIcon, val tint: Color) {
  val id: String get() = "native-$icon-${tint.value}"
}

internal data class BuiltNativeText(
  val text: AnnotatedString,
  val decorations: List<TextDecorationSpan>,
  val icons: Set<TintedIcon>,
)

internal data class NativeTextConfig(
  val colors: LookColors,
  val paint: TextPaint,
  val messageFontSize: TextUnit,
  val highlights: Highlights,
  val opensInBrowser: String,
  val taskDone: String,
  val taskNotDone: String,
  val onLinkClick: (String) -> Unit,
  val mono: FontFamily,
  val appendCursor: Boolean = false,
)

private data class TextRun(val start: Int, val end: Int, val paint: TextPaint, val takesHighlights: Boolean)

private data class InheritedStyle(
  val paint: TextPaint,
  val inNarration: Boolean = false,
  val insideFilledSpan: Boolean = false,
)

internal fun buildNativeText(inlines: List<NativeInline>, config: NativeTextConfig): BuiltNativeText {
  val scan = buildScanText(inlines)
  val narration = narrationSpans(scan)
  val dialogue = dialogueSpans(scan)
  val hiddenScan = hiddenNarrationMarks(narration)
  val builder = NativeAnnotatedBuilder(config, scan.length, hiddenScan)
  builder.appendAll(inlines, InheritedStyle(config.paint))
  return builder.finish(narration, dialogue)
}

private class NativeAnnotatedBuilder(
  private val config: NativeTextConfig,
  scanLength: Int,
  private val hiddenScan: Set<Int>,
) {
  private val out = AnnotatedString.Builder()
  private val decorations = mutableListOf<TextDecorationSpan>()
  private val narrationRanges = mutableListOf<IntRange>()
  private val runs = mutableListOf<TextRun>()
  private val icons = mutableSetOf<TintedIcon>()
  private val scanToOut = IntArray(scanLength + 1)
  private var scanPos = 0

  fun appendAll(inlines: List<NativeInline>, inherited: InheritedStyle) {
    inlines.forEach { appendInline(it, inherited) }
  }

  fun finish(narration: List<IntRange>, dialogue: List<IntRange>): BuiltNativeText {
    scanToOut[scanPos] = out.length
    runs.filter { it.start < it.end && it.paint != config.paint }.forEach { run ->
      out.addStyle(SpanStyle(color = run.paint.drawn), run.start, run.end)
    }
    (narrationRanges + narration.map { scanToOut[it.first]..scanToOut[it.last] }).forEach { range ->
      if (range.first < range.last) out.addStyle(SpanStyle(fontStyle = FontStyle.Italic), range.first, range.last)
      highlight(range, config.highlights.narration)
    }
    dialogue.forEach { highlight(scanToOut[it.first]..scanToOut[it.last + 1], config.highlights.dialogue) }
    if (config.appendCursor) out.appendInlineContent(CURSOR_ID)
    return BuiltNativeText(out.toAnnotatedString(), decorations.toList(), icons)
  }

  private fun highlight(range: IntRange, color: Color) {
    runs.filter { it.takesHighlights && it.paint.written.isUnspecified }.forEach { run ->
      val start = maxOf(range.first, run.start)
      val end = minOf(range.last, run.end)
      if (start < end) out.addStyle(SpanStyle(color = run.paint.appColor(color)), start, end)
    }
  }

  private fun appendInline(inline: NativeInline, inherited: InheritedStyle) {
    val paint = inherited.paint
    when (inline) {
      is NativeInline.Text -> appendText(inline.text, inherited)
      NativeInline.LineBreak -> {
        scanToOut[scanPos++] = out.length
        out.append('\n')
      }
      is NativeInline.Code -> appendCode(inline.text, inherited)
      is NativeInline.Checkbox -> {
        scanToOut[scanPos++] = out.length
        val icon = if (inline.checked) InlineIcon.Checked else InlineIcon.Unchecked
        val spoken = if (inline.checked) config.taskDone else config.taskNotDone
        appendIcon(TintedIcon(icon, paint.appColor(config.colors.textMuted)), spoken)
      }
      is NativeInline.AsWritten -> {
        scanToOut[scanPos++] = out.length
        val start = out.length
        out.append(inline.text)
        val muted = paint.copy(drawn = paint.appColor(config.colors.textMuted))
        addRun(start, muted, takesHighlights = false)
      }
      is NativeInline.Span -> appendSpan(inline, inherited)
    }
  }

  private fun appendText(text: String, inherited: InheritedStyle) {
    val start = out.length
    text.forEach { ch ->
      scanToOut[scanPos] = out.length
      if (scanPos !in hiddenScan) out.append(ch)
      scanPos++
    }
    addRun(start, inherited.paint, takesHighlights = true)
    if (inherited.inNarration && start < out.length) narrationRanges += start..out.length
  }

  private fun addRun(start: Int, paint: TextPaint, takesHighlights: Boolean) {
    val run = TextRun(start, out.length, paint, takesHighlights)
    val last = runs.lastOrNull()
    if (last != null && last.copy(start = start, end = run.end) == run && last.end == start) {
      runs[runs.lastIndex] = last.copy(end = run.end)
    } else {
      runs += run
    }
  }

  private fun appendCode(text: String, inherited: InheritedStyle) {
    scanToOut[scanPos++] = out.length
    val start = out.length
    val codePaint = inherited.paint.inside(InlineCss.Empty, appFill = config.colors.surface2)
    out.withStyle(
      SpanStyle(
        fontFamily = config.mono,
        fontSize = CODE_EM.em,
        fontStyle = FontStyle.Normal,
        background = if (inherited.insideFilledSpan) codePaint.surface else Color.Unspecified,
      ),
    ) {
      append("\u2009$text\u2009")
    }
    addRun(start, codePaint, takesHighlights = false)
    decorations += TextDecorationSpan(TextDecorationKind.Code, start, out.length)
  }

  private fun appendIcon(icon: TintedIcon, spoken: String) {
    icons += icon
    out.appendInlineContent(icon.id, spoken)
  }

  private fun appendSpan(span: NativeInline.Span, around: InheritedStyle) {
    val style = span.style
    val paint = around.paint.inside(style.css, appFill = if (style.mark) config.colors.surface3 else Color.Transparent)
    val filled = paint.fill.alpha > 0f
    val background = if (filled) paint.surface else Color.Unspecified
    val spanStyle = toSpanStyle(style, config, background)
    val start = out.length
    val inner = InheritedStyle(
      paint = paint,
      inNarration = around.inNarration || style.isNarration,
      insideFilledSpan = around.insideFilledSpan || filled,
    )

    fun emitBody() {
      if (style.quoted) appendText("“", inner)
      appendAll(span.children, inner)
      if (style.quoted) appendText("”", inner)
    }

    val linkUrl = style.linkUrl
    if (linkUrl != null) {
      val linkStyles = TextLinkStyles(SpanStyle(color = config.paint.drawn))
      val annotation = LinkAnnotation.Clickable(tag = linkUrl, styles = linkStyles) {
        config.onLinkClick(linkUrl)
      }
      out.withLink(annotation) { out.withStyle(spanStyle) { emitBody() } }
      decorations += TextDecorationSpan(TextDecorationKind.Link, start, out.length)
      out.append('\u00A0')
      appendIcon(TintedIcon(InlineIcon.Link, around.paint.appColor(config.colors.textSubtle)), config.opensInBrowser)
    } else {
      out.withStyle(spanStyle) { emitBody() }
    }
  }
}

private fun toSpanStyle(style: NativeInlineStyle, config: NativeTextConfig, background: Color): SpanStyle {
  val css = style.css
  return SpanStyle(
    fontWeight = css.fontWeight,
    fontStyle = css.fontStyle,
    fontSize = css.fontSize?.inSpan(config.messageFontSize) ?: TextUnit.Unspecified,
    baselineShift = style.baselineShift?.let(::BaselineShift),
    fontFamily = style.fontFamily,
    textDecoration = css.textDecoration,
    background = background,
  )
}

private fun FontSize.inSpan(message: TextUnit): TextUnit = when (start) {
  FontSizeStart.Element, FontSizeStart.Parent -> factor.em
  FontSizeStart.Message -> message * factor
}

private fun buildScanText(inlines: List<NativeInline>): String = flattenInlines(
  inlines = inlines,
  lineBreak = "\n",
  includeQuotes = true,
  onCheckbox = { OBJECT_REPLACEMENT.toString() },
  onVerbatim = { OBJECT_REPLACEMENT.toString() },
)

@Composable
internal fun NativeRichText(
  inlines: List<NativeInline>,
  style: TextStyle,
  messageFontSize: TextUnit,
  paint: TextPaint,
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
    paint,
    messageFontSize,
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
        paint = paint,
        messageFontSize = messageFontSize,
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
  val inlineContent = nativeInlineContent(style, built.icons, appendCursor)
  Text(
    text = built.text,
    modifier = modifier.drawBehind { layout?.let { drawTextDecorations(it, built.decorations, colors) } },
    style = style.copy(color = paint.drawn, textAlign = textAlign ?: style.textAlign),
    inlineContent = inlineContent,
    onTextLayout = { layout = it },
  )
}

@Composable
private fun nativeInlineContent(
  style: TextStyle,
  icons: Set<TintedIcon>,
  appendCursor: Boolean,
): Map<String, InlineTextContent> {
  val density = LocalDensity.current
  val base = icons.associate { tinted ->
    val size = tinted.icon.em.em
    tinted.id to InlineTextContent(Placeholder(size, size, PlaceholderVerticalAlign.Center)) {
      Icon(painterResource(tinted.icon.drawable), null, Modifier.fillMaxSize(), tint = tinted.tint)
    }
  }
  if (!appendCursor) return base
  val cursorPlaceholder = with(density) {
    Placeholder(CursorPlaceholderWidth.toPx().toSp(), style.lineHeight, PlaceholderVerticalAlign.TextCenter)
  }
  return base + (CURSOR_ID to InlineTextContent(cursorPlaceholder) { StreamingCursor() })
}
