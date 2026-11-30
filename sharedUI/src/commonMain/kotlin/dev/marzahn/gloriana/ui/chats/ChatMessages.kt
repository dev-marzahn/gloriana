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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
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
import dev.marzahn.gloriana.ui.resources.message_image
import dev.marzahn.gloriana.ui.resources.message_speaker_you
import dev.marzahn.gloriana.ui.resources.message_spoken
import dev.marzahn.gloriana.ui.resources.reply_writing
import dev.marzahn.gloriana.ui.theme.Bubble
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.lookShadow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

private const val BUBBLE_WIDTH_SHARE = 0.85f
private val PartGap = 4.dp
private val SkeletonBubbleHeight = 56.dp

class MessageActions(val onRetry: () -> Unit, val onOpenConnection: (Uuid) -> Unit)

internal class BubbleContext(
  val speakerName: String,
  val retryable: Uuid?,
  val connection: Connection?,
  val maxWidth: Dp,
  val actions: MessageActions,
)

@Composable
internal fun ChatMessages(page: ChatPage, actions: MessageActions, modifier: Modifier = Modifier) {
  val list = rememberLazyListState()
  val atLatest by remember { derivedStateOf { !list.canScrollBackward } }
  val newestFirst = remember(page.messages) { page.messages.asReversed() }
  StayAtLatestAsMessagesArrive(list, atLatest, newestKey = newestFirst.firstOrNull()?.id)
  val spacing = GlorianaTheme.spacing
  BoxWithConstraints(modifier) {
    val context = BubbleContext(
      speakerName = page.speakerName(),
      retryable = page.retryable,
      connection = page.connection,
      maxWidth = maxWidth * BUBBLE_WIDTH_SHARE,
      actions = actions,
    )
    LazyColumn(
      Modifier.fillMaxSize(),
      state = list,
      contentPadding = PaddingValues(horizontal = GlorianaTheme.gutter, vertical = spacing.s16),
      reverseLayout = true,
      verticalArrangement = Arrangement.spacedBy(spacing.s16, Alignment.Top),
    ) {
      items(newestFirst, key = { it.id.toString() }) { MessageBubble(it, context) }
      if (newestFirst.isEmpty()) item(key = "no-greeting") { NoGreeting(context.speakerName) }
    }
    if (!atLatest) JumpToLatest(list, Modifier.align(Alignment.BottomCenter).padding(bottom = spacing.s8))
  }
}

@Composable
private fun StayAtLatestAsMessagesArrive(list: LazyListState, atLatest: Boolean, newestKey: Uuid?) {
  DisposableEffect(newestKey) {
    if (atLatest) list.requestScrollToItem(0)
    onDispose {}
  }
}

@Composable
private fun JumpToLatest(list: LazyListState, modifier: Modifier = Modifier) {
  val scope = rememberCoroutineScope()
  val reducedMotion = GlorianaTheme.reducedMotion
  GlorianaButton(
    stringResource(Res.string.jump_to_latest),
    onClick = {
      scope.launch { if (reducedMotion) list.scrollToItem(0) else list.animateScrollToItem(0) }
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
      verticalArrangement = Arrangement.spacedBy(PartGap),
    ) {
      MessageText(message, frame.content, context.speakerName)
      MessageEnd(message, context)
    }
  }
}

@Composable
private fun MessageText(message: ShownMessage, color: Color, speakerName: String) {
  val writing = message.look == MessageLook.Writing
  if (message.text.isEmpty() && !writing) return
  val speaker = if (message.byUser) stringResource(Res.string.message_speaker_you) else speakerName
  val highlights = GlorianaTheme.chat.highlights
  val imageWithoutAlt = stringResource(Res.string.message_image)
  val split = remember(message.text) { splitMessage(message.text) }
  val words = remember(split, highlights, imageWithoutAlt) { split.spokenText(highlights, imageWithoutAlt) }
  val spoken = stringResource(Res.string.message_spoken, speaker, words)
  MessageBody(
    split,
    GlorianaTheme.type.message,
    color,
    Modifier.clearAndSetSemantics { contentDescription = spoken },
    writing = writing,
  )
}

@Composable
internal fun MessageSkeletons(modifier: Modifier = Modifier) {
  val spacing = GlorianaTheme.spacing
  Skeleton(modifier) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(GlorianaTheme.gutter, spacing.s16)) {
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
