package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.contextlog.ContextLogSummary
import dev.marzahn.gloriana.logic.contextlog.ContextLogs
import dev.marzahn.gloriana.logic.generation.HeldFailure
import dev.marzahn.gloriana.logic.generation.ImpersonationWriter
import dev.marzahn.gloriana.logic.generation.LiveImpersonation
import dev.marzahn.gloriana.logic.generation.LiveReply
import dev.marzahn.gloriana.logic.generation.ReplyKind
import dev.marzahn.gloriana.logic.generation.ReplyWriter
import dev.marzahn.gloriana.logic.tasks.ProcessHold
import dev.marzahn.gloriana.logic.tasks.TaskRunner
import dev.marzahn.gloriana.logic.writing.LiveWritingImprovement
import dev.marzahn.gloriana.logic.writing.WritingImprover
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.scan
import kotlin.uuid.Uuid

internal class ShownMessagesSource(
  private val chats: ChatRepository,
  private val replies: ReplyWriter,
  private val impersonations: ImpersonationWriter,
  private val writingImprover: WritingImprover,
  private val contextLogs: ContextLogs,
  private val runner: TaskRunner,
) {
  fun of(chatId: Uuid): Flow<MessagesNow> =
    combine(shownIn(chatId), keptLogsOf(chatId), runner.processHold) { now, logs, processHold ->
      MessagesNow(
        shown = now.messages,
        writing = now.live.reply is LiveReply.Writing,
        impersonation = now.live.impersonation,
        improvement = now.live.improvement,
        logs = logs,
        processHold = processHold,
      )
    }

  private fun shownIn(chatId: Uuid): Flow<ShownNow> = combine(chats.messages(chatId), liveIn(chatId), ::Pair)
    .scan(null as ShownNow?) { before, (stored, live) ->
      val failure = swipeFailureSeen(before?.swipeFailure, stored, live.reply)
      ShownNow(shownMessages(stored, live.reply, failure?.shownIndex, live.failures), live, failure)
    }
    .filterNotNull()

  private fun liveIn(chatId: Uuid): Flow<LiveChat> = combine(
    replies.replies,
    replies.failuresOf(chatId),
    impersonations.impersonations,
    writingImprover.improvements,
  ) { repliesNow, failuresNow, impersonationsNow, improvementsNow ->
    LiveChat(repliesNow[chatId], failuresNow, impersonationsNow[chatId], improvementsNow[chatId])
  }

  private fun keptLogsOf(chatId: Uuid): Flow<KeptLogs> =
    contextLogs.logs(chatId).map<List<ContextLogSummary>, KeptLogs> { logs -> KeptLogs.Known(logs.ids()) }
      .fallingBackTo(KeptLogs.Unknown)
}

internal class MessagesNow(
  val shown: List<ShownMessage>,
  val writing: Boolean,
  val impersonation: LiveImpersonation?,
  val improvement: LiveWritingImprovement?,
  val logs: KeptLogs,
  val processHold: ProcessHold,
)

private class ShownNow(val messages: List<ShownMessage>, val live: LiveChat, val swipeFailure: SwipeFailure?)

private class LiveChat(
  val reply: LiveReply?,
  val failures: Map<Uuid, HeldFailure>,
  val impersonation: LiveImpersonation?,
  val improvement: LiveWritingImprovement?,
)

private class SwipeFailure(val reply: LiveReply.Failed, val shownIndex: Int?)

private fun List<ContextLogSummary>.ids(): Set<Uuid> = mapTo(mutableSetOf()) { it.id }

private fun swipeFailureSeen(before: SwipeFailure?, stored: List<ChatMessage>, reply: LiveReply?): SwipeFailure? =
  when {
    reply !is LiveReply.Failed || reply.kind != ReplyKind.Swipe -> null
    before?.reply == reply -> before
    else -> SwipeFailure(reply, stored.find { it.id == reply.messageId }?.shown?.index)
  }
