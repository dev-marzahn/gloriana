package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.ButtonSize
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.Skeleton
import dev.marzahn.gloriana.ui.components.SkeletonBlock
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.chat_deleted_character_name
import dev.marzahn.gloriana.ui.resources.chat_no_greeting
import dev.marzahn.gloriana.ui.resources.chat_no_greeting_hint
import dev.marzahn.gloriana.ui.resources.ic_arrow_downward_20
import dev.marzahn.gloriana.ui.resources.jump_to_latest
import dev.marzahn.gloriana.ui.resources.reply_writing
import dev.marzahn.gloriana.ui.theme.Bubble
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.lookShadow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

private const val BUBBLE_WIDTH_SHARE = 0.85f
private const val CURSOR_ID = "cursor"
private const val END_KEY = "end"
private val CursorPlaceholderWidth = 4.dp
private val NameGap = 4.dp
private val SkeletonBubbleHeight = 56.dp

class MessageActions(val onRetry: () -> Unit, val onOpenConnection: (Uuid) -> Unit)

internal class BubbleContext(
  val speakerName: String,
  val speakerDeleted: Boolean,
  val retryable: Uuid?,
  val connection: Connection?,
  val maxWidth: Dp,
  val actions: MessageActions,
)

@Composable
internal fun ChatMessages(page: ChatPage, actions: MessageActions, modifier: Modifier = Modifier) {
  val list = rememberLazyListState()
  val following by remember { derivedStateOf { !(list.lastScrolledBackward && list.canScrollForward) } }
  val messages = page.messages
  val endIndex = messages.size + if (messages.isEmpty()) 1 else 0
  val last = messages.lastOrNull()
  LaunchedEffect(messages.size, last?.text?.length, last?.look) {
    if (following) list.scrollToItem(endIndex)
  }
  val spacing = GlorianaTheme.spacing
  BoxWithConstraints(modifier) {
    val context = BubbleContext(
      speakerName = page.speakerName(),
      speakerDeleted = page.speaker == ChatSpeaker.Deleted,
      retryable = page.retryable,
      connection = page.connection,
      maxWidth = maxWidth * BUBBLE_WIDTH_SHARE,
      actions = actions,
    )
    LazyColumn(
      Modifier.fillMaxSize(),
      state = list,
      contentPadding = PaddingValues(horizontal = spacing.s16, vertical = spacing.s16),
      verticalArrangement = Arrangement.spacedBy(spacing.s16),
    ) {
      if (messages.isEmpty()) item(key = "no-greeting") { NoGreeting(context.speakerName) }
      items(messages, key = { it.id.toString() }) { MessageBubble(it, context) }
      item(key = END_KEY) { Box(Modifier.height(0.dp)) }
    }
    if (!following) JumpToLatest(list, endIndex, Modifier.align(Alignment.BottomCenter).padding(bottom = spacing.s8))
  }
}

@Composable
private fun JumpToLatest(list: LazyListState, endIndex: Int, modifier: Modifier = Modifier) {
  val scope = rememberCoroutineScope()
  val reducedMotion = GlorianaTheme.reducedMotion
  GlorianaButton(
    stringResource(Res.string.jump_to_latest),
    onClick = {
      scope.launch { if (reducedMotion) list.scrollToItem(endIndex) else list.animateScrollToItem(endIndex) }
    },
    modifier = modifier,
    kind = ButtonKind.Secondary,
    icon = Res.drawable.ic_arrow_downward_20,
    size = ButtonSize.Medium,
  )
}

@Composable
private fun ChatPage.speakerName(): String = when (speaker) {
  is ChatSpeaker.Of -> speaker.name
  ChatSpeaker.Deleted -> stringResource(Res.string.chat_deleted_character_name)
}

@Composable
private fun NoGreeting(name: String) {
  val colors = GlorianaTheme.colors
  val style = GlorianaTheme.type.material.bodyMedium
  Column(
    Modifier.fillMaxWidth().padding(vertical = GlorianaTheme.spacing.s24),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    listOf(stringResource(Res.string.chat_no_greeting, name), stringResource(Res.string.chat_no_greeting_hint))
      .forEach { line -> Text(line, style = style, color = colors.textMuted, textAlign = TextAlign.Center) }
  }
}

@Composable
private fun MessageBubble(message: ShownMessage, context: BubbleContext) {
  val chat = GlorianaTheme.chat
  val colors = GlorianaTheme.colors
  val bubble = if (message.byUser) chat.userBubble else chat.characterBubble
  val failed = message.look is MessageLook.Failed
  val frame = if (failed) {
    Bubble(colors.dangerSoft, colors.text, colors.dangerBorder, bubble.shape, bubble.padding)
  } else {
    bubble
  }
  val writing = stringResource(Res.string.reply_writing)
  Box(Modifier.fillMaxWidth(), contentAlignment = sideOf(message.byUser)) {
    Column(
      Modifier
        .widthIn(max = context.maxWidth)
        .then(if (failed) Modifier else Modifier.lookShadow(GlorianaTheme.shadows.soft, frame.shape))
        .background(frame.container.copy(alpha = frame.container.alpha * chat.containerAlpha), frame.shape)
        .border(1.dp, frame.border, frame.shape)
        .padding(frame.padding)
        .then(if (message.look == MessageLook.Writing) Modifier.semantics { stateDescription = writing } else Modifier),
      verticalArrangement = Arrangement.spacedBy(NameGap),
    ) {
      if (!message.byUser) SpeakerName(context, failed)
      MessageText(message, frame.content)
      MessageEnd(message, context)
    }
  }
}

@Composable
private fun SpeakerName(context: BubbleContext, failed: Boolean) {
  val colors = GlorianaTheme.colors
  val color = if (failed || context.speakerDeleted) colors.textMuted else colors.accentText
  Text(context.speakerName, style = GlorianaTheme.type.material.labelLarge, color = color)
}

@Composable
private fun MessageText(message: ShownMessage, color: Color) {
  val style = GlorianaTheme.type.message
  if (message.look != MessageLook.Writing) {
    if (message.text.isNotEmpty()) Text(message.text, style = style, color = color)
    return
  }
  val placeholder = with(LocalDensity.current) {
    Placeholder(CursorPlaceholderWidth.toPx().toSp(), style.lineHeight, PlaceholderVerticalAlign.TextCenter)
  }
  val cursor = mapOf(CURSOR_ID to InlineTextContent(placeholder) { StreamingCursor() })
  val text = buildAnnotatedString {
    append(message.text)
    appendInlineContent(CURSOR_ID)
  }
  Text(text, style = style, color = color, inlineContent = cursor)
}

@Composable
internal fun MessageSkeletons(modifier: Modifier = Modifier) {
  val spacing = GlorianaTheme.spacing
  Skeleton(modifier) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(spacing.s16)) {
      val width = maxWidth * BUBBLE_WIDTH_SHARE
      Column(verticalArrangement = Arrangement.spacedBy(spacing.s16)) {
        listOf(false, true, false, true).forEach { byUser ->
          Box(Modifier.fillMaxWidth(), contentAlignment = sideOf(byUser)) {
            SkeletonBlock(Modifier.width(width).height(SkeletonBubbleHeight))
          }
        }
      }
    }
  }
}

private fun sideOf(byUser: Boolean): Alignment = if (byUser) Alignment.CenterEnd else Alignment.CenterStart
