package dev.marzahn.gloriana.ui.chats

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.navigation.noMotion
import dev.marzahn.gloriana.ui.rendering.blocks.BlockStates
import dev.marzahn.gloriana.ui.rendering.blocks.ReasoningBlock
import dev.marzahn.gloriana.ui.rendering.blocks.rememberBlockStates
import dev.marzahn.gloriana.ui.rendering.native.NativeSpokenLabels
import dev.marzahn.gloriana.ui.rendering.native.spokenNativeText
import dev.marzahn.gloriana.ui.rendering.native.walkNativeTree
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.pipeline.Tier
import dev.marzahn.gloriana.ui.rendering.web.live.LiveOwnerKey
import dev.marzahn.gloriana.ui.rendering.web.snapshots.Tier2SnapshotMessage
import dev.marzahn.gloriana.ui.rendering.web.snapshots.WebTierDisplay
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.continuing
import dev.marzahn.gloriana.ui.resources.hidden_label
import dev.marzahn.gloriana.ui.resources.hidden_spoken
import dev.marzahn.gloriana.ui.resources.ic_visibility_off
import dev.marzahn.gloriana.ui.resources.message_image
import dev.marzahn.gloriana.ui.resources.message_speaker_you
import dev.marzahn.gloriana.ui.resources.message_spoken
import dev.marzahn.gloriana.ui.resources.reply_writing
import dev.marzahn.gloriana.ui.resources.task_done
import dev.marzahn.gloriana.ui.resources.task_not_done
import dev.marzahn.gloriana.ui.theme.Bubble
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.Highlights
import dev.marzahn.gloriana.ui.theme.LookMotion
import dev.marzahn.gloriana.ui.theme.lookShadow
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private val PartGap = 4.dp
private val HiddenLabelGap = 6.dp
private val HiddenIconSize = 14.dp
private val HiddenDash = 4.dp
private val HiddenOutline = 1.dp
private val RestOutline = 1.dp
private val AccentOutline = 2.dp
private val SwipeShift = 30.dp

@Composable
internal fun MessageBubble(
  message: ShownMessage,
  rendered: RenderedMessage?,
  context: BubbleContext,
  selected: Boolean,
  editing: MessageEdit?,
  modifier: Modifier = Modifier,
) {
  val frame = movingTo(bubbleFrame(message))
  val live = isBubbleLive(message.liveOwnerKey, editing != null, context)
  Column(
    modifier
      .then(if (editing != null) Modifier.width(context.maxWidth) else Modifier.widthIn(max = context.maxWidth))
      .bubbleLook(frame, message, selected, live = live)
      .padding(frame.padding),
    verticalArrangement = Arrangement.spacedBy(PartGap),
  ) {
    if (editing != null) {
      MessageEditor(editing, context.actions.on)
      return@Column
    }
    val swap = GlorianaTheme.motion.standard.takeUnless { GlorianaTheme.reducedMotion }
    AnimatedVisibility(
      message.hidden,
      enter = swap?.let { expandVertically(it.tween()) + fadeIn(it.tween()) } ?: EnterTransition.None,
      exit = swap?.let { shrinkVertically(it.tween()) + fadeOut(it.tween()) } ?: ExitTransition.None,
    ) {
      HiddenLabel()
    }
    val blockStates = rememberBlockStates(context.page.display.blockStates, context.actions.onSetBlockOpen)
    SwipeTransition(message) { shown ->
      val shownRendered = if (shown.id == message.id && shown.swipes?.index == message.swipes?.index) {
        rendered
      } else {
        rememberRenderedMessage(shown, context)
      }
      Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8)) {
        if (shown.reasoning.isNotEmpty()) {
          ReasoningBlock(
            reasoning = shown.reasoning,
            streaming = shown.look.streaming && shown.text.isEmpty(),
            blockStates = blockStates,
          )
        }
        MessageText(shown, shownRendered, frame, context, blockStates, shown.liveOwnerKey)
      }
    }
    MessageEnd(message, context)
  }
}

@Composable
private fun bubbleFrame(message: ShownMessage): Bubble {
  val chat = GlorianaTheme.chat
  val colors = GlorianaTheme.colors
  val bubble = if (message.byUser) chat.userBubble else chat.characterBubble
  return when {
    message.hidden -> Bubble(Color.Transparent, colors.textMuted, colors.borderStrong, bubble.shape, bubble.padding)
    message.look is MessageLook.Failed ->
      Bubble(colors.dangerSoft, colors.text, colors.dangerBorder, bubble.shape, bubble.padding)
    else -> bubble
  }
}

@Composable
private fun movingTo(target: Bubble): Bubble {
  val swap: AnimationSpec<Color> =
    if (GlorianaTheme.reducedMotion) snap() else GlorianaTheme.motion.standard.tween()
  val container by animateColorAsState(target.container, swap)
  val content by animateColorAsState(target.content, swap)
  val border by animateColorAsState(target.border, swap)
  return target.copy(container = container, content = content, border = border)
}

@Composable
private fun Modifier.bubbleLook(
  frame: Bubble,
  message: ShownMessage,
  selected: Boolean,
  live: Boolean,
): Modifier {
  val colors = GlorianaTheme.colors
  val chat = GlorianaTheme.chat
  val fill = frame.container.copy(alpha = frame.container.alpha * chat.containerAlpha)
  val filled = when {
    message.hidden -> this
    message.look is MessageLook.Failed -> background(fill, frame.shape)
    else -> lookShadow(GlorianaTheme.shadows.soft, frame.shape).background(fill, frame.shape)
  }
  return when {
    selected || live -> filled.border(AccentOutline, colors.accent, frame.shape)
    message.hidden -> filled.dashedOutline(frame.border, frame.shape)
    else -> filled.border(RestOutline, frame.border, frame.shape)
  }
}

private fun Modifier.dashedOutline(color: Color, shape: Shape): Modifier = drawBehind {
  val dash = HiddenDash.toPx()
  val stroke = Stroke(HiddenOutline.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash)))
  drawOutline(shape.createOutline(size, layoutDirection, this), color, style = stroke)
}

@Composable
private fun HiddenLabel() {
  val colors = GlorianaTheme.colors
  Row(
    Modifier.padding(bottom = HiddenLabelGap - PartGap).clearAndSetSemantics {},
    horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(painterResource(Res.drawable.ic_visibility_off), null, Modifier.size(HiddenIconSize), tint = colors.textSubtle)
    Text(
      stringResource(Res.string.hidden_label),
      style = GlorianaTheme.type.material.labelSmall,
      color = colors.textSubtle,
    )
  }
}

@Composable
private fun SwipeTransition(message: ShownMessage, content: @Composable (ShownMessage) -> Unit) {
  val reduced = GlorianaTheme.reducedMotion
  val motion = GlorianaTheme.motion
  val shift = with(LocalDensity.current) { SwipeShift.roundToPx() }
  val towardStart = if (LocalLayoutDirection.current == LayoutDirection.Ltr) -1 else 1
  AnimatedContent(
    message,
    transitionSpec = {
      val forward = (targetState.swipes?.number ?: 0) > (initialState.swipes?.number ?: 0)
      if (reduced) {
        noMotion()
      } else {
        sharedAxisX(motion, shift * if (forward) towardStart else -towardStart)
      }
    },
    contentKey = { it.swipes?.number },
  ) { shown -> content(shown) }
}

private fun sharedAxisX(motion: LookMotion, leavingBy: Int): ContentTransform =
  (slideInHorizontally(motion.enter.tween()) { -leavingBy } + fadeIn(motion.enter.tween())) togetherWith
    (slideOutHorizontally(motion.exit.tween()) { leavingBy } + fadeOut(motion.exit.tween()))

@Composable
private fun MessageText(
  message: ShownMessage,
  current: RenderedMessage?,
  frame: Bubble,
  context: BubbleContext,
  blockStates: BlockStates,
  liveKey: LiveOwnerKey,
) {
  val streaming = message.look.streaming
  if (message.text.isEmpty() && !streaming) return
  val display = context.page.display
  val semanticsModifier = messageSemanticsModifier(message, current, context.speakerName)
  val overrideSource = display.overrideSourceFor(message.id)
  val webTierDisplay = WebTierDisplay(
    javaScript = display.javaScript,
    overrideSource = overrideSource,
    onRunScripts = context.actions.onRunChatScripts,
    blockStates = blockStates,
  )
  val selecting = context.work.selection != null
  if (current == null) {
    Box(semanticsModifier) {
      Text(message.text, style = GlorianaTheme.type.message, color = frame.content)
    }
  } else {
    Box {
      MessageBody(
        rendered = current,
        style = GlorianaTheme.type.message,
        color = frame.content,
        contentModifier = semanticsModifier,
        writing = streaming,
        highlights = if (message.hidden) Highlights(frame.content, frame.content) else GlorianaTheme.chat.highlights,
        panel = frame.container,
        debuggable = context.rendering.debuggable,
        overrideSource = overrideSource,
        blockStates = blockStates,
        webTier = {
          Tier2SnapshotMessage(
            rendered = it,
            style = GlorianaTheme.type.message,
            color = frame.content,
            contentModifier = semanticsModifier,
            display = webTierDisplay,
            liveCoordinator = context.rendering.liveCoordinator,
            liveOwnerKey = liveKey,
            loadImages = display.loadImages,
          )
        },
      )
      if (selecting && current is RenderedMessage.Rendered && current.tier == Tier.Web) {
        val toggle = { context.actions.on(MessageIntent.Toggle(message.id)) }
        Box(
          Modifier
            .matchParentSize()
            .combinedClickable(interactionSource = null, indication = null, onLongClick = toggle, onClick = toggle),
        )
      }
    }
  }
}

@Composable
private fun messageSemanticsModifier(
  message: ShownMessage,
  current: RenderedMessage?,
  speakerName: String,
): Modifier {
  val speaker = if (message.byUser) stringResource(Res.string.message_speaker_you) else speakerName
  val labels = NativeSpokenLabels(
    imageWithoutAlt = stringResource(Res.string.message_image),
    taskDone = stringResource(Res.string.task_done),
    taskNotDone = stringResource(Res.string.task_not_done),
  )
  val words = remember(current, message.text, labels) {
    when (current) {
      is RenderedMessage.Rendered -> spokenNativeText(walkNativeTree(current.tree), labels)
      is RenderedMessage.Failed -> current.rawText
      null -> message.text
    }
  }
  val spokenAs = if (message.hidden) Res.string.hidden_spoken else Res.string.message_spoken
  val spoken = if (words.isEmpty()) speaker else stringResource(spokenAs, speaker, words)
  val progress = streamingState(message.look)
  return Modifier.clearAndSetSemantics {
    contentDescription = spoken
    if (progress != null) stateDescription = progress
  }
}

@Composable
private fun streamingState(look: MessageLook): String? = when (look) {
  MessageLook.Writing -> stringResource(Res.string.reply_writing)
  MessageLook.Continuing -> stringResource(Res.string.continuing)
  else -> null
}

private val ShownMessage.liveOwnerKey: LiveOwnerKey.Message
  get() = LiveOwnerKey.Message(id, swipes?.index ?: 0)
