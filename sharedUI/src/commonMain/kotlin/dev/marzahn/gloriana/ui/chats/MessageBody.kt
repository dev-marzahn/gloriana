package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.images.WrittenImage
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.Highlights

private const val CURSOR_ID = "cursor"
private val CursorPlaceholderWidth = 4.dp

@Composable
internal fun MessageBody(
  text: String,
  style: TextStyle,
  color: Color,
  modifier: Modifier = Modifier,
  writing: Boolean = false,
) {
  MessageBody(remember(text) { splitMessage(text) }, style, color, modifier, writing)
}

@Composable
internal fun MessageBody(
  message: SplitMessage,
  style: TextStyle,
  color: Color,
  modifier: Modifier = Modifier,
  writing: Boolean = false,
  highlights: Highlights = GlorianaTheme.chat.highlights,
) {
  val parts = message.parts
  val endsInWords = parts.lastOrNull() is MessagePart.Words
  val shown = if (writing && !endsInWords) parts + MessagePart.Words(IntRange.EMPTY) else parts
  Column(modifier, verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8)) {
    shown.forEachIndexed { index, part ->
      when (part) {
        is MessagePart.Words ->
          Words(message, part.range, style, color, highlights, cursor = writing && index == shown.lastIndex)
        is MessagePart.Image -> WrittenImage(part.url, part.alt)
      }
    }
  }
}

@Composable
private fun Words(
  message: SplitMessage,
  range: IntRange,
  style: TextStyle,
  color: Color,
  highlights: Highlights,
  cursor: Boolean,
) {
  val words = remember(message, range, highlights) { message.highlightedWords(range, highlights) }
  if (!cursor) return Text(words, style = style, color = color)
  val placeholder = with(LocalDensity.current) {
    Placeholder(CursorPlaceholderWidth.toPx().toSp(), style.lineHeight, PlaceholderVerticalAlign.TextCenter)
  }
  val withCursor = buildAnnotatedString {
    append(words)
    appendInlineContent(CURSOR_ID)
  }
  val cursor = mapOf(CURSOR_ID to InlineTextContent(placeholder) { StreamingCursor() })
  Text(withCursor, style = style, color = color, inlineContent = cursor)
}
