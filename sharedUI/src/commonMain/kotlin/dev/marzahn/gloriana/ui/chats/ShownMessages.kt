package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.SwipeEnd
import dev.marzahn.gloriana.logic.chat.SwipeState
import dev.marzahn.gloriana.logic.generation.HeldFailure
import dev.marzahn.gloriana.logic.generation.LiveReply
import dev.marzahn.gloriana.logic.generation.ReplyKind
import kotlin.uuid.Uuid

fun shownMessages(
  stored: List<ChatMessage>,
  live: LiveReply?,
  swipeShownWhenFailed: Int? = null,
  failures: Map<Uuid, HeldFailure> = emptyMap(),
): List<ShownMessage> {
  val notStoredYet = live?.takeIf { reply -> stored.none { it.id == reply.messageId } }
  val latest = if (notStoredYet == null) stored.lastOrNull() else null
  val shown = stored.map { message ->
    val reply = live?.takeIf { it.messageId == message.id }
    message.shownWith(reply, latest = message == latest, swipeShownWhenFailed, failures)
  }
  return if (notStoredYet == null) shown else shown + notStoredYet.shownAlone()
}

private fun ChatMessage.shownWith(
  reply: LiveReply?,
  latest: Boolean,
  swipeShownWhenFailed: Int?,
  failures: Map<Uuid, HeldFailure>,
): ShownMessage {
  val asStored = ShownMessage(
    id,
    byUser = role == MessageRole.User,
    text = shown.text,
    look = shown.end.look(failures[shown.id]),
    hidden = hidden,
    swipe = ShownSwipe(shown.index, swipeCount),
    swipeControl = swipeControl(latest, reply),
    sideFailure = failedNewSwipe
      ?.takeIf { latest && showsNewSwipeFailureBeside() }
      ?.let { SideFailure.NewSwipe(failures[it.swipeId].toReason(), logId = it.logId) },
    position = position,
    reasoning = shown.reasoning,
  )
  return when {
    reply == null -> asStored
    reply is LiveReply.Writing && reply.kind == ReplyKind.Swipe -> asStored.copy(
      text = reply.arrived.text,
      reasoning = reply.arrived.reasoning,
      look = MessageLook.Writing,
      swipe = ShownSwipe(swipeCount, swipeCount + 1),
      sideFailure = null,
    )
    reply is LiveReply.Writing && reply.kind == ReplyKind.Continue -> asStored.copy(
      text = reply.arrived.text,
      reasoning = reply.arrived.reasoning,
      look = MessageLook.Continuing,
      sideFailure = null,
    )
    reply is LiveReply.Failed -> failedShown(asStored, reply, swipeShownWhenFailed)
    reply is LiveReply.Writing -> asStored.copy(
      text = reply.arrived.text,
      reasoning = reply.arrived.reasoning,
      look = reply.look(),
    )
    else -> asStored.copy(look = reply.look())
  }
}

private fun ChatMessage.failedShown(
  asStored: ShownMessage,
  reply: LiveReply.Failed,
  swipeShownWhenFailed: Int?,
): ShownMessage {
  val reason = FailureReason.Known(reply.failure, reply.connection)
  return when {
    reply.kind == ReplyKind.Swipe && showsTheSwipeThatFailed(swipeShownWhenFailed) ->
      asStored.copy(look = MessageLook.Failed(reason, reply.logId))
    reply.kind == ReplyKind.Swipe -> asStored.copy(
      sideFailure = SideFailure.NewSwipe(reason, reply.logId).takeIf { showsNewSwipeFailureBeside() },
    )
    reply.kind == ReplyKind.Continue -> asStored.copy(sideFailure = SideFailure.Continue(reason, reply.logId))
    else -> asStored.copy(look = reply.look())
  }
}

private fun ChatMessage.showsNewSwipeFailureBeside(): Boolean = shown.state != SwipeState.Failed

private fun ChatMessage.showsTheSwipeThatFailed(swipeShownWhenFailed: Int?): Boolean =
  shown.state == SwipeState.Failed && (shown.index == swipeCount - 1 || shown.index == swipeShownWhenFailed)

private fun ChatMessage.swipeControl(latest: Boolean, reply: LiveReply?): SwipeControlMode? {
  if (!latest || role != MessageRole.Character) return null
  val count = if (reply is LiveReply.Writing && reply.kind == ReplyKind.Swipe) swipeCount + 1 else swipeCount
  return when {
    !isGreeting -> SwipeControlMode.SwitchOrNew
    count > 1 -> SwipeControlMode.SwitchOnly
    else -> null
  }
}

private fun LiveReply.shownAlone() = ShownMessage(
  messageId,
  byUser = false,
  text = if (this is LiveReply.Writing) arrived.text else "",
  look = look(),
  hidden = false,
  swipe = ShownSwipe(index = 0, count = 1),
  swipeControl = SwipeControlMode.SwitchOrNew,
  sideFailure = null,
  position = null,
  reasoning = if (this is LiveReply.Writing) arrived.reasoning else "",
)

private fun LiveReply.look(): MessageLook = when (this) {
  is LiveReply.Writing -> MessageLook.Writing
  is LiveReply.Failed -> MessageLook.Failed(FailureReason.Known(failure, connection), logId)
  is LiveReply.Unfinished -> MessageLook.Unfinished(why)
}

private fun HeldFailure?.toReason(): FailureReason =
  if (this == null) FailureReason.AfterRestart else FailureReason.Known(failure, connection)

private fun SwipeEnd.look(held: HeldFailure?): MessageLook = when (this) {
  SwipeEnd.Complete -> MessageLook.Complete
  is SwipeEnd.Failed -> MessageLook.Failed(held.toReason(), logId = logId)
  SwipeEnd.Unfinished -> MessageLook.Unfinished(null)
}
