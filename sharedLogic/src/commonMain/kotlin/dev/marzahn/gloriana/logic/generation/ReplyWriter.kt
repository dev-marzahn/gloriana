package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.assets.isStorageFull
import dev.marzahn.gloriana.logic.chat.ChatDeleteResult
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.LeftoverDraftsAtStart
import dev.marzahn.gloriana.logic.chat.ReplyDraft
import dev.marzahn.gloriana.logic.chat.storage.ReplyRows
import dev.marzahn.gloriana.logic.contextlog.RegexRewriteLog
import dev.marzahn.gloriana.logic.prompt.AssemblyWrites
import dev.marzahn.gloriana.logic.prompt.PromptSummary
import dev.marzahn.gloriana.logic.prompt.macros.MacroMoments
import dev.marzahn.gloriana.logic.prompt.macros.expandMacros
import dev.marzahn.gloriana.logic.regexscripts.MessageRegexRewriter
import dev.marzahn.gloriana.logic.summary.SnippetRepository
import dev.marzahn.gloriana.logic.summary.SummaryScheduler
import dev.marzahn.gloriana.logic.variables.VariableRepository
import dev.marzahn.gloriana.logic.variables.VariableSession
import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

private sealed interface RowsWritten {
  class Ready(val draft: ReplyDraft, val sentRewrites: RegexRewriteLog) : RowsWritten {
    constructor(draft: ReplyDraft) : this(draft, RegexRewriteLog.None)
  }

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
  private val rewriter: MessageRegexRewriter,
) : ReplyStarts {
  val replies: Flow<Map<Uuid, LiveReply>> = live.replies
  val summaryLeftOut: Flow<Map<Uuid, SummaryLeftOutOccurrence>> = live.summaryLeftOut

  fun failuresOf(chatId: Uuid): Flow<Map<Uuid, HeldFailure>> = live.heldFailures.of(chatId)

  override suspend fun send(chatId: Uuid, text: String): ReplyStartResult {
    if (text.isBlank()) return ReplyStartResult.NothingToSend
    val result = start(chatId, refusedWhenNoRow = ReplyStartResult.ChatGone) { material ->
      val session = VariableSession(variables.inChat(chatId))
      val source = material.prompt.copy(summary = PromptSummary.from(snippets.summarySnapshot(chatId)))
      val macroContext = source.macroContext(moments.now(), chatId, session)
      val expanded = text.expandMacros(macroContext)
      val rewritten = rewriter.rewriteUserOnReceive(material.prompt.regexScripts, expanded, macroContext)
      rows.startReply(
        chatId,
        rewritten.text,
        material.characterId,
        AssemblyWrites(session.changes()),
        rewritten.errors,
      )?.let { draft -> RowsWritten.Ready(draft, RegexRewriteLog(rewritten.rewrittenBy, rewritten.errors)) }
    }
    if (result is ReplyStartResult.Started) summary.onMessageSaved(chatId)
    return result
  }

  override suspend fun retry(chatId: Uuid): ReplyStartResult =
    start(chatId, refusedWhenNoRow = ReplyStartResult.NothingToRetry) { material ->
      retryRows(chatId, material.characterId)?.let(RowsWritten::Ready)
    }

  suspend fun swipe(chatId: Uuid, messageId: Uuid): ReplyStartResult =
    start(chatId, refusedWhenNoRow = ReplyStartResult.MessageNotLive) {
      rows.startSwipe(chatId, messageId)?.let(RowsWritten::Ready)
    }

  suspend fun continueMessage(chatId: Uuid, messageId: Uuid): ReplyStartResult =
    start(chatId, refusedWhenNoRow = ReplyStartResult.MessageNotLive) { material ->
      rows.startContinue(chatId, messageId, material.prompt.preset.continuePostfix)?.let(RowsWritten::Ready)
    }

  fun stop(chatId: Uuid) = live.stop(chatId)

  suspend fun delete(chatId: Uuid): ReplyDeleteResult {
    if (!live.claim(chatId)) return ReplyDeleteResult.ReplyRunning
    return try {
      val deleted = chats.delete(chatId)
      if (deleted != ChatDeleteResult.Failed) {
        live.changeSettled { it - chatId }
        live.heldFailures.forgetChat(chatId)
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
    writeRows: suspend (ReplyMaterial) -> RowsWritten.Ready?,
  ): ReplyStartResult = starts.start(chatId) { material ->
    leftoverDrafts.kept.await()
    val written = failingAs({ RowsWritten.Refused(rowsNotWritten(it)) }) {
      writeRows(material) ?: RowsWritten.Refused(refusedWhenNoRow)
    }
    when (written) {
      is RowsWritten.Refused -> StartPlan.Refused(written.result)
      is RowsWritten.Ready -> {
        val reply = RunningReply(chatId, written.draft, material, written.sentRewrites)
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
