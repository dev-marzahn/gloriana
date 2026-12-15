package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.generation.UnfinishedWhy
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.ButtonSize
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.boldThenPlain
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_arrow_forward_20
import dev.marzahn.gloriana.ui.resources.ic_error_20
import dev.marzahn.gloriana.ui.resources.ic_pending
import dev.marzahn.gloriana.ui.resources.ic_receipt_long
import dev.marzahn.gloriana.ui.resources.ic_refresh_20
import dev.marzahn.gloriana.ui.resources.open_connection
import dev.marzahn.gloriana.ui.resources.reply_to_message
import dev.marzahn.gloriana.ui.resources.retry
import dev.marzahn.gloriana.ui.resources.see_the_log
import dev.marzahn.gloriana.ui.resources.unfinished_background
import dev.marzahn.gloriana.ui.resources.unfinished_closed
import dev.marzahn.gloriana.ui.resources.unfinished_stopped
import dev.marzahn.gloriana.ui.resources.unfinished_stream_ended
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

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
internal fun SideFailureBlock(
  message: ShownMessage,
  failure: SideFailure,
  context: BubbleContext,
  modifier: Modifier = Modifier,
) {
  val request = when (failure) {
    is SideFailure.NewSwipe -> FailedRequest.NewSwipe
    is SideFailure.Continue -> FailedRequest.Continue
  }
  val copy = failure.reason.copy(hadText = false, context.page.connection, request)
  val retry = Retry(context.page.canGoOn) { context.actions.on(MessageIntent.RetrySide(message.id)) }
  FailureBlock(
    copy,
    (failure.reason as? FailureReason.Known)?.connection?.id,
    context,
    retry,
    failure.logId,
    modifier.widthIn(max = context.maxWidth),
  )
}

@Composable
private fun FailedEnd(message: ShownMessage, look: MessageLook.Failed, context: BubbleContext) {
  val copy = look.reason.copy(message.text.isNotEmpty(), context.page.connection, FailedRequest.Reply)
  Column {
    if (message.text.isNotEmpty()) {
      HorizontalDivider(Modifier.padding(vertical = GlorianaTheme.spacing.s8), 1.dp, GlorianaTheme.colors.dangerBorder)
    }
    FailureBlock(
      copy,
      (look.reason as? FailureReason.Known)?.connection?.id,
      context,
      Retry(message.id == context.page.retryable, context.actions.onRetry),
      look.logId,
    )
  }
}

private class Retry(val offered: Boolean, val onRetry: () -> Unit)

@Composable
private fun FailureBlock(
  copy: FailureCopy,
  failedConnectionId: Uuid?,
  context: BubbleContext,
  retry: Retry,
  logId: Uuid?,
  modifier: Modifier = Modifier,
) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val openConnection = failedConnectionId
    ?.takeIf { retry.offered && copy.opensConnection }
    ?.let { id -> context.page.liveConnectionName(id)?.let { name -> id to name } }
  val log = logId?.takeIf { context.page.logs.keeps(it) }
  Column(modifier, verticalArrangement = Arrangement.spacedBy(spacing.s8)) {
    Row(horizontalArrangement = Arrangement.spacedBy(spacing.s8)) {
      Icon(painterResource(Res.drawable.ic_error_20), null, Modifier.size(FailedIconSize), tint = colors.dangerText)
      FailureWords(copy)
    }
    if (retry.offered || log != null) {
      Column {
        if (retry.offered) {
          FailureAction(
            stringResource(Res.string.retry),
            Res.drawable.ic_refresh_20,
            enabled = !context.page.generating,
            onClick = retry.onRetry,
          )
        }
        if (openConnection != null) {
          val (id, name) = openConnection
          val label = stringResource(Res.string.open_connection, name)
          FailureAction(label, Res.drawable.ic_arrow_forward_20) { context.actions.onOpenConnection(id) }
        }
        if (log != null) {
          FailureAction(stringResource(Res.string.see_the_log), Res.drawable.ic_receipt_long) {
            context.actions.onOpenLog(log)
          }
        }
      }
    }
  }
}

@Composable
private fun FailureAction(label: String, icon: DrawableResource, enabled: Boolean = true, onClick: () -> Unit) {
  GlorianaButton(label, onClick, kind = ButtonKind.Ghost, icon = icon, size = ButtonSize.Small, enabled = enabled)
}

@Composable
internal fun FailureWords(copy: FailureCopy) {
  val colors = GlorianaTheme.colors
  val style = GlorianaTheme.type.material.bodyMedium
  Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6)) {
    Text(boldThenPlain(copy.headline, null), style = style, color = colors.dangerText)
    Column {
      if (copy.said != null) {
        Text(copy.said, style = style, color = colors.textMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
      }
      Text(copy.step, style = style, color = colors.textMuted)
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
      RetryButton(context.actions.onRetry, Modifier.padding(top = spacing.s8), enabled = !context.page.generating)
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

internal enum class UserEnd(val offersReply: Boolean, val moreUnderBubble: Boolean, val moreAfterReply: Boolean) {
  Plain(offersReply = false, moreUnderBubble = false, moreAfterReply = false),
  MoreUnderBubble(offersReply = false, moreUnderBubble = true, moreAfterReply = false),
  Reply(offersReply = true, moreUnderBubble = false, moreAfterReply = false),
  ReplyThenMore(offersReply = true, moreUnderBubble = false, moreAfterReply = true),
  ;

  companion object {
    fun of(moreReached: Boolean, unanswered: Boolean): UserEnd = when {
      unanswered && moreReached -> ReplyThenMore
      unanswered -> Reply
      moreReached -> MoreUnderBubble
      else -> Plain
    }
  }
}

internal fun BubbleContext.leftUnanswered(message: ShownMessage): Boolean =
  work.selection == null && message.id == page.answerable

@Composable
internal fun UnderMessage(message: ShownMessage, context: BubbleContext, menu: RowMenu, end: UserEnd) {
  if (end.offersReply) ReplyRow(context, menu, withMore = end.moreAfterReply)
  message.sideFailure?.let { SideFailureBlock(message, it, context) }
}

@Composable
private fun ReplyRow(context: BubbleContext, menu: RowMenu, withMore: Boolean) {
  Row(verticalAlignment = Alignment.CenterVertically) {
    RetryButton(context.actions.onRetry, label = Res.string.reply_to_message)
    if (keyboardAndPointerFirst) {
      Box(Modifier.size(LocalMinimumInteractiveComponentSize.current)) { if (withMore) MoreButton(menu) }
    }
  }
}

@Composable
internal fun RetryButton(
  onRetry: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  label: StringResource = Res.string.retry,
) {
  GlorianaButton(stringResource(label), onRetry, modifier, icon = Res.drawable.ic_refresh_20, enabled = enabled)
}
