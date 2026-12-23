package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.components.GlorianaIconButton
import dev.marzahn.gloriana.ui.components.GlorianaTooltip
import dev.marzahn.gloriana.ui.components.IconButtonKind
import dev.marzahn.gloriana.ui.components.Skeleton
import dev.marzahn.gloriana.ui.components.SkeletonBlock
import dev.marzahn.gloriana.ui.components.iconButtonInset
import dev.marzahn.gloriana.ui.rendering.blocks.BlockStates
import dev.marzahn.gloriana.ui.rendering.pipeline.MessagePipeline
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebCoordinator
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

private const val BUBBLE_WIDTH_SHARE = 0.85f
private val PartGap = 4.dp
private val SkeletonBubbleHeight = 56.dp

private fun bubbleMaxWidth(listWidth: Dp, gutter: Dp): Dp = (listWidth - gutter * 2) * BUBBLE_WIDTH_SHARE

class BubbleActions(
  val onRetry: () -> Unit,
  val onOpenConnection: (Uuid) -> Unit,
  val on: (MessageIntent) -> Unit,
  val onOpenLog: (Uuid) -> Unit,
  val onOpenSummary: () -> Unit,
  val onRunChatScripts: (onComplete: (Boolean) -> Unit) -> Unit,
  val onSetBlockOpen: (ChatIntent.SetBlockOpen) -> Unit,
) {
  fun beforeEveryMessageChange(first: () -> Unit) = BubbleActions(
    onRetry = {
      first()
      onRetry()
    },
    onOpenConnection,
    on = { intent ->
      first()
      on(intent)
    },
    onOpenLog,
    onOpenSummary,
    onRunChatScripts,
    onSetBlockOpen,
  )
}

internal class MessageRendering(
  val pipeline: MessagePipeline = MessagePipeline(dispatcher = Dispatchers.Unconfined),
  val liveCoordinator: LiveWebCoordinator = LiveWebCoordinator(),
)

internal class BubbleContext(
  val speakerName: String,
  val page: ChatPage,
  val work: MessageWorkUi,
  val maxWidth: Dp,
  val latestCharacterMessageId: Uuid?,
  val actions: BubbleActions,
  val copy: (ShownMessage) -> Unit,
  val rendering: MessageRendering = MessageRendering(),
  val blockStates: BlockStates = BlockStates(page.display.blockStates) { kind, open ->
    actions.onSetBlockOpen(ChatIntent.SetBlockOpen(kind, open))
  },
  val webBlockStates: BlockStates = blockStates,
  val onTextLaidOut: (Uuid) -> Unit = {},
)

@OptIn(ExperimentalFoundationApi::class)
internal val OneScreenEitherWay = LazyLayoutCacheWindow(aheadFraction = 1f, behindFraction = 1f)

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ChatMessages(
  page: ChatPage,
  work: MessageWorkUi,
  actions: BubbleActions,
  list: LazyListState,
  modifier: Modifier = Modifier,
  rendering: MessageRendering = MessageRendering(),
) {
  val atLatest by remember(list) { derivedStateOf { list.atLatest } }
  val rows = remember(page.messages, page.summary) { page.rowsNewestFirst() }
  PinLatestBeforeNextMeasureWhenOneArrives(list, atLatest, newestKey = page.messages.lastOrNull()?.id)
  val spacing = GlorianaTheme.spacing
  val copier = rememberMessageCopier { actions.on(MessageIntent.Copied(it)) }
  val reducedMotion = GlorianaTheme.reducedMotion
  val look = GlorianaTheme.motion.takeUnless { reducedMotion }
  val moves = rememberSectionMoves(list, reducedMotion)
  val readingPlace = rememberReadingPlace(moves, rows)
  val messageActions = remember(actions, readingPlace) {
    actions.beforeEveryMessageChange(readingPlace::stopReturning)
  }
  val rowsHeldInPlace = moves.inProgress || readingPlace.returning
  val motion = RowMotion(look?.effects?.default, placement = look?.spatial?.default.takeUnless { rowsHeldInPlace })
  val gutter = GlorianaTheme.gutter
  val blockStates = rememberShownBlockStates(page.chat.id, page.display, moves.reveal, actions.onSetBlockOpen)
  val generation = blockStates.generation
  LaunchedEffect(generation) {
    if (generation != null) moves.reveal.seal(generation)
  }
  BoxWithConstraints(modifier) {
    val context = BubbleContext(
      speakerName = page.speakerName(),
      page = page,
      work = work,
      maxWidth = bubbleMaxWidth(maxWidth, gutter),
      latestCharacterMessageId = page.messages.lastOrNull { !it.byUser }?.id,
      actions = messageActions,
      copy = { copier(listOf(it), CopiedText.OneMessage) },
      rendering = rendering,
      blockStates = blockStates.visible,
      webBlockStates = blockStates.staged,
      onTextLaidOut = { readingPlace.textLaidOut(it.toString()) },
    )
    LazyColumn(
      Modifier
        .fillMaxSize()
        .sealAfterMeasure(moves.reveal, generation)
        .onGloballyPositioned { readingPlace.keepAfterLayout() },
      state = list,
      contentPadding = PaddingValues(start = gutter, end = gutter, top = spacing.s16, bottom = spacing.s6),
      reverseLayout = true,
      verticalArrangement = Arrangement.spacedBy(spacing.s16, Alignment.Top),
      cacheWindow = OneScreenEitherWay,
    ) {
      items(rows, key = MessageListRow::key) { row ->
        val animated = Modifier.animatedItem(this, motion)
        when (row) {
          is MessageListRow.Message -> KeepHeaderWhileSectionsMove(moves, row.key) {
            MessageRow(row.message, context, animated)
          }
          MessageListRow.Divider -> SummaryDivider(page.summary.countdown, actions.onOpenSummary, animated)
          MessageListRow.NoGreeting -> NoGreeting(context.speakerName)
        }
      }
    }
    if (!atLatest) JumpToLatestOverlay(list, gutter)
  }
}

internal sealed interface MessageListRow {
  val key: String

  class Message(val message: ShownMessage) : MessageListRow {
    override val key = message.id.toString()
  }

  data object Divider : MessageListRow {
    override val key = "summary-divider"
  }

  data object NoGreeting : MessageListRow {
    override val key = "no-greeting"
  }
}

private fun ChatPage.rowsNewestFirst(): List<MessageListRow> {
  val lastCovered = summary.lastCoveredPosition.takeIf { summary.hasDivider }
  val (verbatim, covered) = messages.asReversed().partition {
    lastCovered == null || it.position == null || it.position > lastCovered
  }
  return buildList {
    verbatim.mapTo(this, MessageListRow::Message)
    if (lastCovered != null) add(MessageListRow.Divider)
    covered.mapTo(this, MessageListRow::Message)
    if (messages.isEmpty()) add(MessageListRow.NoGreeting)
  }
}

internal fun Modifier.animatedItem(scope: LazyItemScope, motion: RowMotion): Modifier = with(scope) {
  animateItem(
    fadeInSpec = motion.fade?.spec(),
    placementSpec = motion.placement?.spec(),
    fadeOutSpec = motion.fade?.spec(),
  )
}

@Composable
private fun PinLatestBeforeNextMeasureWhenOneArrives(list: LazyListState, atLatest: Boolean, newestKey: Uuid?) {
  DisposableEffect(newestKey) {
    if (atLatest) list.showLatestMessage()
    onDispose {}
  }
}

@Composable
private fun BoxScope.JumpToLatestOverlay(list: LazyListState, gutter: Dp) {
  val scope = rememberCoroutineScope()
  val reducedMotion = GlorianaTheme.reducedMotion
  val glide = GlorianaTheme.motion.spatial.default.specWithoutOvershoot<Float>()
  val label = stringResource(Res.string.jump_to_latest)
  Box(
    Modifier
      .align(Alignment.BottomEnd)
      .padding(end = iconButtonInset(gutter), bottom = iconButtonInset(GlorianaTheme.spacing.s8)),
  ) {
    GlorianaTooltip(label) {
      GlorianaIconButton(
        Res.drawable.ic_arrow_downward_20,
        label,
        onClick = {
          scope.launch { if (reducedMotion) list.scrollToItem(0) else list.glideToLatest(glide) }
        },
        kind = IconButtonKind.Outlined,
      )
    }
  }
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
internal fun MessageSkeletons(modifier: Modifier = Modifier) {
  val spacing = GlorianaTheme.spacing
  Box(modifier) {
    Skeleton(Modifier.fillMaxSize()) {
      val gutter = GlorianaTheme.gutter
      BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = bubbleMaxWidth(maxWidth, gutter)
        Column(Modifier.padding(gutter, spacing.s16), verticalArrangement = Arrangement.spacedBy(spacing.s16)) {
          listOf(false, true, false, true).forEach { byUser ->
            Box(Modifier.fillMaxWidth(), contentAlignment = sideOf(byUser)) {
              SkeletonBlock(Modifier.width(width).height(SkeletonBubbleHeight))
            }
          }
        }
      }
    }
  }
}

private fun sideOf(byUser: Boolean): Alignment = if (byUser) Alignment.CenterEnd else Alignment.CenterStart
