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
private val CursorPlaceholderWidth = 4.dp

internal data class BuiltNativeText(
  val text: AnnotatedString,
  val decorations: List<TextDecorationSpan>,
)

internal data class NativeTextConfig(
  val colors: LookColors,
  val surface: Color,
  val baseColor: Color,
  val messageFontSize: TextUnit,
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
  private val decorations = mutableListOf<TextDecorationSpan>()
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
    decorations += TextDecorationSpan(TextDecorationKind.Code, start, out.length)
  }

  private fun appendCheckbox(checked: Boolean) {
    scanToOut[scanPos++] = out.length
    val id = if (checked) CHECKBOX_CHECKED_ID else CHECKBOX_UNCHECKED_ID
    val alt = if (checked) config.taskDone else config.taskNotDone
    out.appendInlineContent(id, alt)
  }

  private fun appendSpan(span: NativeInline.Span, surface: Color, inNarration: Boolean) {
    val style = span.style
    val css = style.css
    val effectiveSurface = css.background ?: surface
    val spanStyle = toSpanStyle(style, config)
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
      decorations += TextDecorationSpan(TextDecorationKind.Link, start, out.length)
      out.append('\u00A0')
      out.appendInlineContent(LINK_ICON_ID, config.opensInBrowser)
    } else {
      out.withStyle(spanStyle) { emitBody() }
    }

    val resolvedColor = when {
      css.background != null -> resolveBlockTextColor(css.color, css.background)
      style.mark -> resolveBlockTextColor(css.color, config.colors.surface3)
      css.color != null -> resolveTextColor(css.color, effectiveSurface, Color.Unspecified)
      else -> Color.Unspecified
    }
    if (resolvedColor != Color.Unspecified) {
      colorOverrides += ColorOverride(start, out.length, resolvedColor)
    }
  }
}

private fun toSpanStyle(style: NativeInlineStyle, config: NativeTextConfig): SpanStyle {
  val css = style.css
  val background = css.background ?: if (style.mark) config.colors.surface3 else Color.Unspecified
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
        surface = surface,
        baseColor = color,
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
  val inlineContent = nativeInlineContent(style, colors, appendCursor)
  Text(
    text = built.text,
    modifier = modifier.drawBehind { layout?.let { drawTextDecorations(it, built.decorations, colors) } },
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
