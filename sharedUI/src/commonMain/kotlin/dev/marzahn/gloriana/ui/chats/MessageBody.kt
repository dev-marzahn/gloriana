package dev.marzahn.gloriana.ui.chats

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.marzahn.gloriana.logic.images.ImageLoading
import dev.marzahn.gloriana.ui.navigation.noMotion
import dev.marzahn.gloriana.ui.rendering.blocks.BlockStates
import dev.marzahn.gloriana.ui.rendering.blocks.rememberLocalBlockStates
import dev.marzahn.gloriana.ui.rendering.links.LocalMessageLinkTap
import dev.marzahn.gloriana.ui.rendering.native.NativeMessage
import dev.marzahn.gloriana.ui.rendering.pipeline.MessagePipeline
import dev.marzahn.gloriana.ui.rendering.pipeline.MessageSwipe
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderFailure
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderInputs
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.pipeline.Tier
import dev.marzahn.gloriana.ui.rendering.web.live.LiveOwnerKey
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebCoordinator
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotPlaceholder
import dev.marzahn.gloriana.ui.rendering.web.snapshots.Tier2SnapshotMessage
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_error
import dev.marzahn.gloriana.ui.resources.render_error_ejs
import dev.marzahn.gloriana.ui.resources.render_error_html
import dev.marzahn.gloriana.ui.resources.render_error_regex
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.crossfadeLayout
import dev.marzahn.gloriana.ui.theme.Highlights
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import kotlin.uuid.Uuid

private val ErrorIconSize = 16.dp

@Composable
internal fun rememberMessageRendering(): MessageRendering {
  val pipeline: MessagePipeline = koinInject()
  val liveCoordinator: LiveWebCoordinator = koinInject()
  return remember(pipeline, liveCoordinator) {
    MessageRendering(pipeline, liveCoordinator)
  }
}

private class RenderedForMessage(val messageId: Uuid, val rendered: RenderedMessage) {
  fun forMessage(message: ShownMessage): RenderedMessage? =
    rendered.takeIf { messageId == message.id && (message.look.streaming || rendered.rawText == message.text) }
}

@Composable
internal fun rememberRenderedMessage(message: ShownMessage, context: BubbleContext): RenderedMessage? {
  if (message.text.isEmpty() && !message.look.streaming) return null
  val swipe = remember(message.id, message.shownSwipeIndex, message.text, message.byUser, message.position) {
    MessageSwipe(
      messageId = message.id,
      swipeIndex = message.shownSwipeIndex,
      text = message.text,
      isGreeting = !message.byUser && message.position == 0L,
    )
  }
  val inputs = RenderInputs(
    swipe = swipe,
    chat = context.page.chat,
    override = context.page.display.effectiveOverrideFor(message.id),
    regexSets = context.page.display.attachedRegexSets,
  )
  val pipeline = context.rendering.pipeline
  val rendered by produceState(
    initialValue = pipeline.renderedBefore(inputs)?.let { RenderedForMessage(message.id, it) },
    inputs,
    pipeline,
  ) {
    value = RenderedForMessage(message.id, pipeline.render(inputs))
  }
  return rendered?.forMessage(message)
}

internal fun RenderedMessage.Rendered.shownTier(writing: Boolean): Tier = if (writing) Tier.Native else tier

@Composable
internal fun EndLivePageWhileSelecting(liveKey: LiveOwnerKey, context: BubbleContext) {
  val activeToken by context.rendering.liveCoordinator.activeToken.collectAsState()
  val selecting = context.work.selection != null
  LaunchedEffect(selecting, activeToken, liveKey) {
    if (selecting && activeToken?.ownerKey == liveKey) {
      activeToken?.let(context.rendering.liveCoordinator::deactivate)
    }
  }
}

@Composable
internal fun MessageBody(
  rendered: RenderedMessage,
  style: TextStyle,
  color: Color,
  modifier: Modifier = Modifier,
  contentModifier: Modifier = Modifier,
  writing: Boolean = false,
  highlights: Highlights = GlorianaTheme.chat.highlights,
  panel: Color = GlorianaTheme.chat.characterBubble.container,
  blockStates: BlockStates = rememberLocalBlockStates(),
  webTier: @Composable (RenderedMessage.Rendered) -> Unit = {
    val loading: ImageLoading = koinInject()
    val allowed = loading.allowed.collectAsStateWithLifecycle(null).value
    if (allowed == null) {
      SnapshotPlaceholder(heightPx = null)
    } else {
      Tier2SnapshotMessage(it, style, color, contentModifier = contentModifier, loadImages = allowed)
    }
  },
) {
  val reduced = GlorianaTheme.reducedMotion
  val motion = GlorianaTheme.motion
  val onLinkClick = LocalMessageLinkTap.current
  Column(modifier, verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6)) {
    when (rendered) {
      is RenderedMessage.Rendered -> {
        val shownTier = rendered.shownTier(writing)
        AnimatedContent(
          targetState = shownTier,
          transitionSpec = {
            if (reduced) {
              noMotion()
            } else {
              motion.crossfadeLayout()
            }
          },
        ) { tier ->
          when (tier) {
            Tier.Native -> NativeMessage(
              tree = rendered.tree,
              onLinkClick = onLinkClick,
              style = style,
              color = color,
              modifier = contentModifier,
              panel = panel,
              highlights = highlights,
              writing = writing,
              blockStates = blockStates,
            )
            Tier.Web -> webTier(rendered)
          }
        }
      }
      is RenderedMessage.Failed -> {
        AsWrittenBody(rendered.rawText, style, color, contentModifier)
        RenderFailureLine(rendered.failure)
      }
    }
  }
}

@Composable
@NonRestartableComposable
private fun AsWrittenBody(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
  Text(text = text, style = style, color = color, modifier = modifier)
}

@Composable
private fun RenderFailureLine(failure: RenderFailure) {
  val colors = GlorianaTheme.colors
  val message = when (failure) {
    RenderFailure.EjsFailed -> stringResource(Res.string.render_error_ejs)
    is RenderFailure.ParseFailed -> stringResource(Res.string.render_error_html)
    is RenderFailure.RegexFailed -> stringResource(Res.string.render_error_regex)
  }
  Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6)) {
    HorizontalDivider(thickness = 1.dp, color = colors.borderSubtle)
    Row(
      horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(painterResource(Res.drawable.ic_error), null, Modifier.size(ErrorIconSize), tint = colors.dangerText)
      Text(text = message, style = GlorianaTheme.type.material.bodySmall, color = colors.dangerText)
    }
  }
}
