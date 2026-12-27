package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.chat.ChatDeleteResult
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.summary.SummaryScheduler
import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

class ReplyWriter internal constructor(
  private val chats: ChatRepository,
  private val starts: GenerationStarts,
  private val drafts: ReplyDraftStarts,
  private val run: ReplyRun,
  private val live: LiveReplies,
  private val summary: SummaryScheduler,
) : ReplyRequests {
  val replies: Flow<Map<Uuid, LiveReply>> = live.replies
  val finishedOrFailed: Flow<Uuid> = live.finishedOrFailed
  val summaryLeftOut: Flow<Map<Uuid, SummaryLeftOutOccurrence>> = live.summaryLeftOut

  fun failuresOf(chatId: Uuid): Flow<Map<Uuid, HeldFailure>> = live.heldFailures.of(chatId)

  override suspend fun send(chatId: Uuid, text: String): ReplyStartResult {
    if (text.isBlank()) return ReplyStartResult.NothingToSend
    val result = start(chatId) { material -> drafts.send(chatId, text, material) }
    if (result is ReplyStartResult.Started) summary.onMessageSaved(chatId)
    return result
  }

  override suspend fun retry(chatId: Uuid): ReplyStartResult =
    start(chatId) { material -> drafts.retry(chatId, material) }

  override suspend fun swipe(chatId: Uuid, messageId: Uuid): ReplyStartResult =
    start(chatId) { drafts.swipe(chatId, messageId) }

  override suspend fun continueMessage(chatId: Uuid, messageId: Uuid): ReplyStartResult =
    start(chatId) { material -> drafts.continueMessage(chatId, messageId, material) }

  override fun stop(chatId: Uuid) = live.stop(chatId)

  suspend fun delete(chatId: Uuid): ReplyDeleteResult {
    if (!live.claim(chatId)) return ReplyDeleteResult.ReplyRunning
    return try {
      val deleted = chats.delete(chatId)
      if (deleted != ChatDeleteResult.Failed) live.forgetChats(setOf(chatId))
      ReplyDeleteResult.Done(deleted)
    } finally {
      live.release(chatId)
    }
  }

  private suspend fun start(chatId: Uuid, writeDraft: suspend (ReplyMaterial) -> DraftStart): ReplyStartResult =
    starts.start(chatId) { material ->
      when (val written = writeDraft(material)) {
        is DraftStart.Refused -> ClaimedStart.Refused(written.result)
        is DraftStart.Ready -> {
          val reply = RunningReply(chatId, written.draft, material, written.sentRewrites)
          ClaimedStart.Launch(
            reply,
            ReplyStartResult.Started(reply.draft.messageId),
            onBackgroundTimeOut = { run.settleCutOffByBackgroundTime(reply) },
          ) { run.writeAndSettle(reply) }
        }
      }
    }
}
