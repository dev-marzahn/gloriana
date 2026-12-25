package dev.marzahn.gloriana.ui.chats

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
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
import androidx.compose.runtime.ReadOnlyComposable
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.navigation.noMotion
import dev.marzahn.gloriana.ui.rendering.TellOnceLaidOut
import dev.marzahn.gloriana.ui.rendering.blocks.ReasoningBlock
import dev.marzahn.gloriana.ui.rendering.native.containsDetails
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
import dev.marzahn.gloriana.ui.theme.collapseOut
import dev.marzahn.gloriana.ui.theme.expandIn
import dev.marzahn.gloriana.ui.theme.fadeInLayout
import dev.marzahn.gloriana.ui.theme.fadeOutLayout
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
  EndLivePageWhileSelecting(message.liveOwnerKey, context)
  Column(
    modifier
      .then(if (editing != null) Modifier.width(context.maxWidth) else Modifier.widthIn(max = context.maxWidth))
      .bubbleLook(frame, message, selected)
      .padding(frame.padding),
    verticalArrangement = Arrangement.spacedBy(PartGap),
  ) {
    if (editing != null) {
      MessageEditor(editing, context.actions.chat.on)
      return@Column
    }
    val reduced = GlorianaTheme.reducedMotion
    val motion = GlorianaTheme.motion
    AnimatedVisibility(
      message.hidden,
      enter = if (reduced) EnterTransition.None else motion.expandIn(),
      exit = if (reduced) ExitTransition.None else motion.collapseOut(),
    ) {
      HiddenLabel()
    }
    val blockStates = context.blocks.visible
    SwipeTransition(message) { shown ->
      val shownRendered = if (shown.id == message.id && shown.shownSwipeIndex == message.shownSwipeIndex) {
        rendered
      } else {
        rememberRenderedMessage(shown, context)
      }
      Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8)) {
        val highlights = if (shown.hidden) Highlights(frame.content, frame.content) else GlorianaTheme.chat.highlights
        if (shown.reasoning.isNotEmpty()) {
          ReasoningBlock(
            reasoning = shown.reasoning,
            streaming = shown.reasoningStreaming,
            blockStates = blockStates,
            color = frame.content,
            highlights = highlights,
          )
        }
        MessageText(shown, shownRendered, frame, context, highlights)
      }
    }
    MessageEnd(message, context)
  }
}

@Composable
@ReadOnlyComposable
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

private val ShownMessage.reasoningStreaming: Boolean
  get() = look.streaming && text.isEmpty() && reasoning.isNotEmpty()

@Composable
private fun movingTo(target: Bubble): Bubble {
  val swap: AnimationSpec<Color> =
    if (GlorianaTheme.reducedMotion) snap() else GlorianaTheme.motion.effects.fast.spec()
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
    selected -> filled.border(AccentOutline, colors.accent, frame.shape)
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
      val forward = targetState.shownSwipeIndex > initialState.shownSwipeIndex
      if (reduced) {
        noMotion()
      } else {
        sharedAxisX(motion, shift * if (forward) towardStart else -towardStart)
      }
    },
    contentKey = { it.shownSwipeIndex },
  ) { shown -> content(shown) }
}

private fun sharedAxisX(motion: LookMotion, leavingBy: Int): ContentTransform = ContentTransform(
  slideInHorizontally(motion.spatial.default.spec()) { -leavingBy } + motion.fadeInLayout(),
  slideOutHorizontally(motion.spatial.default.spec()) { leavingBy } + motion.fadeOutLayout(),
  sizeTransform = SizeTransform { _, _ -> motion.spatial.default.spec() },
)

@Composable
private fun MessageText(
  message: ShownMessage,
  current: RenderedMessage?,
  frame: Bubble,
  context: BubbleContext,
  highlights: Highlights,
) {
  val streaming = message.look.streaming && !message.reasoningStreaming
  val onTextLaidOut = { context.actions.onTextLaidOut(message.id) }
  if (message.text.isEmpty() && !streaming) return TellOnceLaidOut(onTextLaidOut)
  val display = context.page.display
  val semanticsModifier = Modifier.messageSemantics(message, current, context.page.speakerName())
  val webTierDisplay = WebTierDisplay(javaScript = display.javaScript, blockStates = context.blocks.staged)
  val selecting = context.work.selection != null
  if (current == null) {
    Box(semanticsModifier) {
      Text(message.text, ReservesSpaceOnly, style = GlorianaTheme.type.message, color = frame.content)
    }
  } else {
    Box {
      MessageBody(
        rendered = current,
        style = GlorianaTheme.type.message,
        color = frame.content,
        contentModifier = semanticsModifier,
        writing = streaming,
        highlights = highlights,
        panel = frame.container,
        blockStates = context.blocks.visible,
        webTier = {
          Tier2SnapshotMessage(
            rendered = it,
            style = GlorianaTheme.type.message,
            color = frame.content,
            contentModifier = semanticsModifier,
            display = webTierDisplay,
            liveCoordinator = context.rendering.liveCoordinator,
            liveOwnerKey = message.liveOwnerKey,
            loadImages = display.loadImages,
            onLaidOut = onTextLaidOut,
          )
        },
      )
      val laidOutByWebTier = (current as? RenderedMessage.Rendered)?.shownTier(streaming) == Tier.Web
      if (!laidOutByWebTier) TellOnceLaidOut(onTextLaidOut)
      if (selecting && current is RenderedMessage.Rendered && current.tier == Tier.Web) {
        val toggle = { context.actions.chat.on(MessageIntent.Toggle(message.id)) }
        Box(
          Modifier
            .matchParentSize()
            .combinedClickable(interactionSource = null, indication = null, onLongClick = toggle, onClick = toggle),
        )
      }
    }
  }
}

private val ReservesSpaceOnly: Modifier = Modifier.layout { measurable, constraints ->
  val unrendered = measurable.measure(constraints)
  layout(unrendered.width, unrendered.height) {}
}

@Composable
private fun Modifier.messageSemantics(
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
  val blocks = remember(current) { (current as? RenderedMessage.Rendered)?.let { walkNativeTree(it.tree) } }
  val hasSections = remember(blocks) { blocks?.any { it.containsDetails() } == true }
  val tier = (current as? RenderedMessage.Rendered)?.shownTier(message.look.streaming)
  val words = remember(current, message.text, labels, tier) {
    when {
      blocks == null -> (current as? RenderedMessage.Failed)?.rawText ?: message.text
      hasSections && tier == Tier.Native -> ""
      else -> spokenNativeText(blocks, labels)
    }
  }
  val spokenAs = if (message.hidden) Res.string.hidden_spoken else Res.string.message_spoken
  val spoken = if (words.isEmpty()) speaker else stringResource(spokenAs, speaker, words)
  val progress = streamingState(message.look)
  val describe: SemanticsPropertyReceiver.() -> Unit = {
    contentDescription = spoken
    if (progress != null) stateDescription = progress
  }
  return if (hasSections) {
    semantics(properties = describe)
  } else {
    clearAndSetSemantics(describe)
  }
}

@Composable
private fun streamingState(look: MessageLook): String? = when (look) {
  MessageLook.Writing -> stringResource(Res.string.reply_writing)
  MessageLook.Continuing -> stringResource(Res.string.continuing)
  else -> null
}

internal val ShownMessage.liveOwnerKey: LiveOwnerKey.Message
  get() = LiveOwnerKey.Message(id, shownSwipeIndex)
