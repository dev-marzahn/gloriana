package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.generation.UnfinishedWhy
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.boldThenPlain
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_arrow_forward_20
import dev.marzahn.gloriana.ui.resources.ic_error_20
import dev.marzahn.gloriana.ui.resources.ic_pending
import dev.marzahn.gloriana.ui.resources.ic_refresh_20
import dev.marzahn.gloriana.ui.resources.open_connection
import dev.marzahn.gloriana.ui.resources.retry
import dev.marzahn.gloriana.ui.resources.unfinished_background
import dev.marzahn.gloriana.ui.resources.unfinished_closed
import dev.marzahn.gloriana.ui.resources.unfinished_stopped
import dev.marzahn.gloriana.ui.resources.unfinished_stream_ended
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private val UnfinishedIconSize = 16.dp
private val FailedIconSize = 20.dp

@Composable
internal fun MessageEnd(message: ShownMessage, context: BubbleContext) {
  when (val look = message.look) {
    MessageLook.Complete, MessageLook.Writing, MessageLook.Continuing -> Unit
    is MessageLook.Failed -> FailedEnd(message, look, context)
    is MessageLook.Unfinished -> UnfinishedEnd(message, look.why, context)
  }
}

@Composable
internal fun SideFailureBlock(message: ShownMessage, failure: SideFailure, context: BubbleContext) {
  val request = when (failure) {
    is SideFailure.NewSwipe -> FailedRequest.NewSwipe
    is SideFailure.Continue -> FailedRequest.Continue
  }
  val copy = failureCopy(failure.failure, hadText = false, context.page.connection, request)
  FailureBlock(copy, context, retryable = context.page.canGoOn) {
    context.actions.on(MessageIntent.RetrySide(message.id))
  }
}

@Composable
private fun FailedEnd(message: ShownMessage, look: MessageLook.Failed, context: BubbleContext) {
  val copy = failureCopy(look.failure, message.text.isNotEmpty(), context.page.connection, FailedRequest.Reply)
  Column {
    if (message.text.isNotEmpty()) {
      HorizontalDivider(Modifier.padding(vertical = GlorianaTheme.spacing.s8), 1.dp, GlorianaTheme.colors.dangerBorder)
    }
    FailureBlock(copy, context, retryable = message.id == context.page.retryable, onRetry = context.actions.onRetry)
  }
}

@Composable
private fun FailureBlock(copy: FailureCopy, context: BubbleContext, retryable: Boolean, onRetry: () -> Unit) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val connection = context.page.connection
  Column {
    Row(horizontalArrangement = Arrangement.spacedBy(spacing.s8)) {
      Icon(painterResource(Res.drawable.ic_error_20), null, Modifier.size(FailedIconSize), tint = colors.dangerText)
      Text(
        boldThenPlain(copy.headline, copy.detail),
        style = GlorianaTheme.type.material.bodyMedium,
        color = colors.dangerText,
      )
    }
    if (retryable) {
      Row(Modifier.padding(top = spacing.s8), horizontalArrangement = Arrangement.spacedBy(spacing.s8)) {
        RetryButton(onRetry, enabled = !context.page.generating)
        if (copy.opensConnection && connection != null) {
          GlorianaButton(
            stringResource(Res.string.open_connection, connection.fields.name),
            onClick = { context.actions.onOpenConnection(connection.id) },
            kind = ButtonKind.Ghost,
            icon = Res.drawable.ic_arrow_forward_20,
          )
        }
      }
    }
  }
}

@Composable
private fun UnfinishedEnd(message: ShownMessage, why: UnfinishedWhy?, context: BubbleContext) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  Column {
    HorizontalDivider(Modifier.padding(vertical = spacing.s8), 1.dp, colors.borderSubtle)
    Row(horizontalArrangement = Arrangement.spacedBy(spacing.s8), verticalAlignment = Alignment.CenterVertically) {
      Icon(painterResource(Res.drawable.ic_pending), null, Modifier.size(UnfinishedIconSize), tint = colors.textSubtle)
      Text(stringResource(why.line), style = GlorianaTheme.type.material.bodyMedium, color = colors.textSubtle)
    }
    if (message.id == context.page.retryable) {
      RetryButton(context.actions.onRetry, !context.page.generating, Modifier.padding(top = spacing.s8))
    }
  }
}

private val UnfinishedWhy?.line: StringResource
  get() = when (this) {
    null -> Res.string.unfinished_closed
    UnfinishedWhy.Stopped -> Res.string.unfinished_stopped
    UnfinishedWhy.BackgroundTimeRanOut -> Res.string.unfinished_background
    UnfinishedWhy.StreamEnded -> Res.string.unfinished_stream_ended
  }

@Composable
private fun RetryButton(onRetry: () -> Unit, enabled: Boolean, modifier: Modifier = Modifier) {
  GlorianaButton(
    stringResource(Res.string.retry),
    onRetry,
    modifier,
    icon = Res.drawable.ic_refresh_20,
    enabled = enabled,
  )
}
