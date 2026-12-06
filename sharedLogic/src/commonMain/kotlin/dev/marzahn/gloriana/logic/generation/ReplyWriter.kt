package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.assets.isStorageFull
import dev.marzahn.gloriana.logic.chat.ChatDeleteResult
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.LeftoverDraftsAtStart
import dev.marzahn.gloriana.logic.chat.ReplyDraft
import dev.marzahn.gloriana.logic.chat.storage.ReplyRows
import dev.marzahn.gloriana.logic.prompt.AssemblyWrites
import dev.marzahn.gloriana.logic.prompt.PromptSummary
import dev.marzahn.gloriana.logic.prompt.macros.MacroMoments
import dev.marzahn.gloriana.logic.prompt.macros.expandMacros
import dev.marzahn.gloriana.logic.summary.SnippetRepository
import dev.marzahn.gloriana.logic.summary.SummaryScheduler
import dev.marzahn.gloriana.logic.variables.VariableRepository
import dev.marzahn.gloriana.logic.variables.VariableSession
import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

private sealed interface RowsWritten {
  class Ready(val draft: ReplyDraft) : RowsWritten

  class Refused(val result: ReplyStartResult) : RowsWritten
}

class ReplyWriter internal constructor(
  private val chats: ChatRepository,
  private val starts: GenerationStarts,
  private val rows: ReplyRows,
  private val leftoverDrafts: LeftoverDraftsAtStart,
  private val run: ReplyRun,
  private val live: LiveReplies,
  private val moments: MacroMoments,
  private val variables: VariableRepository,
  private val summary: SummaryScheduler,
  private val snippets: SnippetRepository,
) : ReplyStarts {
  val replies: Flow<Map<Uuid, LiveReply>> = live.replies
  val summaryLeftOut: Flow<Map<Uuid, SummaryLeftOutOccurrence>> = live.summaryLeftOut

  override suspend fun send(chatId: Uuid, text: String): ReplyStartResult {
    if (text.isBlank()) return ReplyStartResult.NothingToSend
    val result = start(chatId, refusedWhenNoRow = ReplyStartResult.ChatGone) { material ->
      val session = VariableSession(variables.inChat(chatId))
      val source = material.prompt.copy(summary = PromptSummary.from(snippets.summarySnapshot(chatId)))
      val expanded = text.expandMacros(source.macroContext(moments.now(), chatId, session))
      rows.startReply(chatId, expanded, material.characterId, AssemblyWrites(session.changes()))
    }
    if (result is ReplyStartResult.Started) summary.onMessageSaved(chatId)
    return result
  }

  override suspend fun retry(chatId: Uuid): ReplyStartResult =
    start(chatId, refusedWhenNoRow = ReplyStartResult.NothingToRetry) { material ->
      retryRows(chatId, material.characterId)
    }

  suspend fun swipe(chatId: Uuid, messageId: Uuid): ReplyStartResult =
    start(chatId, refusedWhenNoRow = ReplyStartResult.MessageNotLive) { rows.startSwipe(chatId, messageId) }

  suspend fun continueMessage(chatId: Uuid, messageId: Uuid): ReplyStartResult =
    start(chatId, refusedWhenNoRow = ReplyStartResult.MessageNotLive) { material ->
      rows.startContinue(chatId, messageId, material.prompt.preset.continuePostfix)
    }

  fun stop(chatId: Uuid) = live.stop(chatId)

  suspend fun delete(chatId: Uuid): ReplyDeleteResult {
    if (!live.claim(chatId)) return ReplyDeleteResult.ReplyRunning
    return try {
      val deleted = chats.delete(chatId)
      if (deleted != ChatDeleteResult.Failed) {
        live.changeSettled { it - chatId }
        live.changeImpersonations { it - chatId }
        live.leftOut.report(chatId, presetId = null)
      }
      ReplyDeleteResult.Done(deleted)
    } finally {
      live.release(chatId)
    }
  }

  private suspend fun start(
    chatId: Uuid,
    refusedWhenNoRow: ReplyStartResult,
    writeRows: suspend (ReplyMaterial) -> ReplyDraft?,
  ): ReplyStartResult = starts.start(chatId) { material ->
    leftoverDrafts.kept.await()
    val written = failingAs({ RowsWritten.Refused(rowsNotWritten(it)) }) {
      writeRows(material)?.let(RowsWritten::Ready) ?: RowsWritten.Refused(refusedWhenNoRow)
    }
    when (written) {
      is RowsWritten.Refused -> StartPlan.Refused(written.result)
      is RowsWritten.Ready -> {
        val reply = RunningReply(chatId, written.draft, material)
        StartPlan.Launch(
          reply,
          ReplyStartResult.Started(reply.draft.messageId),
          onBackgroundTimeOut = { run.settleCutOffByBackgroundTime(reply) },
        ) { run.writeAndSettle(reply) }
      }
    }
  }

  private suspend fun retryRows(chatId: Uuid, speakingCharacterId: Uuid): ReplyDraft? {
    val draft = rows.startRetry(chatId, speakingCharacterId)
    if (draft == null) live.changeSettled { it - chatId }
    return draft
  }

  private fun rowsNotWritten(cause: Exception): ReplyStartResult =
    if (cause.isStorageFull()) ReplyStartResult.StorageFull else ReplyStartResult.Failed
}
