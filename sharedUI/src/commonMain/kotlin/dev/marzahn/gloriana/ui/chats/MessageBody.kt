package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.debug.DebuggableBuild
import dev.marzahn.gloriana.ui.rendering.native.NativeMessage
import dev.marzahn.gloriana.ui.rendering.pipeline.MessagePipeline
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderFailure
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.pipeline.Tier
import dev.marzahn.gloriana.ui.rendering.web.snapshots.Tier2SnapshotMessage
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.debug_tier_failed
import dev.marzahn.gloriana.ui.resources.debug_tier_native
import dev.marzahn.gloriana.ui.resources.debug_tier_web
import dev.marzahn.gloriana.ui.resources.ic_error
import dev.marzahn.gloriana.ui.resources.render_error_html
import dev.marzahn.gloriana.ui.resources.render_error_regex
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.Highlights
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

private val ErrorIconSize = 16.dp

internal val DeferredLinkTap: (String) -> Unit = {}

@Composable
internal fun rememberMessageRendering(): MessageRendering {
  val pipeline: MessagePipeline = koinInject()
  val debuggable: DebuggableBuild = koinInject()
  return remember(pipeline, debuggable) { MessageRendering(pipeline, debuggable.isDebuggable()) }
}

@Composable
internal fun MessageBody(
  rendered: RenderedMessage,
  style: TextStyle,
  color: Color,
  onLinkClick: (String) -> Unit,
  modifier: Modifier = Modifier,
  writing: Boolean = false,
  highlights: Highlights = GlorianaTheme.chat.highlights,
  panel: Color = GlorianaTheme.chat.characterBubble.container,
  debuggable: Boolean = false,
  webTier: @Composable (RenderedMessage.Rendered) -> Unit = { Tier2SnapshotMessage(it, style, color) },
) {
  Column(modifier, verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6)) {
    when (rendered) {
      is RenderedMessage.Rendered -> when {
        writing || rendered.tier == Tier.Native -> NativeMessage(
          tree = rendered.tree,
          onLinkClick = onLinkClick,
          style = style,
          color = color,
          panel = panel,
          highlights = highlights,
          writing = writing,
        )
        rendered.tier == Tier.Web -> webTier(rendered)
      }
      is RenderedMessage.Failed -> {
        AsWrittenBody(rendered.rawText, style, color)
        RenderFailureLine(rendered.failure)
      }
    }
    if (debuggable) DebugTierLabel(rendered, writing)
  }
}

@Composable
private fun AsWrittenBody(text: String, style: TextStyle, color: Color) {
  Text(text = text, style = style, color = color)
}

@Composable
private fun RenderFailureLine(failure: RenderFailure) {
  val colors = GlorianaTheme.colors
  val message = when (failure) {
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
