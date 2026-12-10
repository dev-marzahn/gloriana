package dev.marzahn.gloriana.ui.chats

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import dev.marzahn.gloriana.logic.debug.DebuggableBuild
import dev.marzahn.gloriana.logic.images.ImageLoading
import dev.marzahn.gloriana.ui.navigation.noMotion
import dev.marzahn.gloriana.ui.rendering.blocks.BlockStates
import dev.marzahn.gloriana.ui.rendering.blocks.rememberLocalBlockStates
import dev.marzahn.gloriana.ui.rendering.links.LocalMessageLinkTap
import dev.marzahn.gloriana.ui.rendering.native.NativeMessage
import dev.marzahn.gloriana.ui.rendering.pipeline.MessagePipeline
import dev.marzahn.gloriana.ui.rendering.pipeline.MessageSwipe
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderFailure
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.pipeline.Tier
import dev.marzahn.gloriana.ui.rendering.pipeline.TierOverrideSource
import dev.marzahn.gloriana.ui.rendering.web.live.LiveOwnerKey
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebCoordinator
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotPlaceholder
import dev.marzahn.gloriana.ui.rendering.web.snapshots.Tier2SnapshotMessage
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.debug_tier_failed
import dev.marzahn.gloriana.ui.resources.debug_tier_native
import dev.marzahn.gloriana.ui.resources.debug_tier_web
import dev.marzahn.gloriana.ui.resources.ic_error
import dev.marzahn.gloriana.ui.resources.ic_wysiwyg_20
import dev.marzahn.gloriana.ui.resources.override_footer_native_chat
import dev.marzahn.gloriana.ui.resources.override_footer_native_message
import dev.marzahn.gloriana.ui.resources.render_error_ejs
import dev.marzahn.gloriana.ui.resources.render_error_html
import dev.marzahn.gloriana.ui.resources.render_error_regex
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.Highlights
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

private val ErrorIconSize = 16.dp
private val FooterIconSize = 14.dp

@Composable
internal fun rememberMessageRendering(): MessageRendering {
  val pipeline: MessagePipeline = koinInject()
  val debuggable: DebuggableBuild = koinInject()
  val liveCoordinator: LiveWebCoordinator = koinInject()
  return remember(pipeline, debuggable, liveCoordinator) {
    MessageRendering(pipeline, debuggable.isDebuggable(), liveCoordinator)
  }
}

private class RenderedForMessage(val messageId: kotlin.uuid.Uuid, val rendered: RenderedMessage) {
  fun forMessage(message: ShownMessage): RenderedMessage? =
    rendered.takeIf { messageId == message.id && (message.look.streaming || rendered.rawText == message.text) }
}

@Composable
internal fun rememberRenderedMessage(message: ShownMessage, context: BubbleContext): RenderedMessage? {
  if (message.text.isEmpty() && !message.look.streaming) return null
  val swipe = remember(message.id, message.swipes?.index, message.text, message.byUser, message.position) {
    MessageSwipe(
      messageId = message.id,
      swipeIndex = message.swipes?.index ?: 0,
      text = message.text,
      isGreeting = !message.byUser && message.position == 0L,
    )
  }
  val effectiveOverride = context.page.display.effectiveOverrideFor(message.id)
  val rendered by produceState<RenderedForMessage?>(
    initialValue = null,
    swipe,
    context.page.chat,
    effectiveOverride,
    context.page.display.attachedRegexSets,
    context.rendering.pipeline,
  ) {
    value = RenderedForMessage(message.id, context.rendering.pipeline.render(swipe, context.page.chat))
  }
  return rendered?.forMessage(message)
}

@Composable
internal fun isBubbleLive(liveKey: LiveOwnerKey, editing: Boolean, context: BubbleContext): Boolean {
  val activeToken by context.rendering.liveCoordinator.activeToken.collectAsState()
  val selecting = context.work.selection != null
  LaunchedEffect(selecting, activeToken, liveKey) {
    if (selecting && activeToken?.ownerKey == liveKey) {
      activeToken?.let(context.rendering.liveCoordinator::deactivate)
    }
  }
  return !editing && !selecting && activeToken?.ownerKey == liveKey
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
  debuggable: Boolean = false,
  overrideSource: TierOverrideSource = TierOverrideSource.None,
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
  val standard = GlorianaTheme.motion.standard
  val onLinkClick = LocalMessageLinkTap.current
  Column(modifier, verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6)) {
    when (rendered) {
      is RenderedMessage.Rendered -> {
        val shownTier = if (writing) Tier.Native else rendered.tier
        AnimatedContent(
          targetState = shownTier,
          transitionSpec = {
            if (reduced) {
              noMotion()
            } else {
              fadeIn(standard.tween()) togetherWith fadeOut(standard.tween())
            }
          },
        ) { tier ->
          when (tier) {
            Tier.Native -> Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6)) {
              NativeMessage(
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
              if (!writing && overrideSource != TierOverrideSource.None) {
                NativeOverrideFooter(overrideSource)
              }
            }
            Tier.Web -> webTier(rendered)
          }
        }
      }
      is RenderedMessage.Failed -> {
        AsWrittenBody(rendered.rawText, style, color, contentModifier)
        RenderFailureLine(rendered.failure)
      }
    }
    if (debuggable) DebugTierLabel(rendered, writing)
  }
}

@Composable
private fun NativeOverrideFooter(overrideSource: TierOverrideSource) {
  val colors = GlorianaTheme.colors
  val label = when (overrideSource) {
    TierOverrideSource.Message -> Res.string.override_footer_native_message
    TierOverrideSource.Chat -> Res.string.override_footer_native_chat
    TierOverrideSource.None -> return
  }
  Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6)) {
    HorizontalDivider(thickness = 1.dp, color = colors.borderSubtle)
    Row(
      horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        painter = painterResource(Res.drawable.ic_wysiwyg_20),
        contentDescription = null,
        modifier = Modifier.size(FooterIconSize),
        tint = colors.textSubtle,
      )
      Text(
        text = stringResource(label),
        style = GlorianaTheme.type.material.labelSmall,
        color = colors.textSubtle,
      )
    }
  }
}

@Composable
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

@Composable
private fun DebugTierLabel(rendered: RenderedMessage, writing: Boolean) {
  val label = when {
    rendered is RenderedMessage.Failed -> stringResource(Res.string.debug_tier_failed)
    writing -> stringResource(Res.string.debug_tier_native)
    rendered is RenderedMessage.Rendered && rendered.tier == Tier.Web -> stringResource(Res.string.debug_tier_web)
    else -> stringResource(Res.string.debug_tier_native)
  }
  Text(
    text = label,
    style = GlorianaTheme.type.material.labelSmall,
    color = GlorianaTheme.colors.textSubtle,
  )
}
