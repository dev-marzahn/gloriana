package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.chat.LeftoverDraftsAtStart
import dev.marzahn.gloriana.logic.chat.ReplyDraft
import dev.marzahn.gloriana.logic.chat.storage.ReplyRows
import dev.marzahn.gloriana.logic.contextlog.RegexRewriteLog
import dev.marzahn.gloriana.logic.prompt.AssemblyWrites
import dev.marzahn.gloriana.logic.prompt.macros.expandMacros
import dev.marzahn.gloriana.logic.regexscripts.MessageRegexRewriter
import kotlin.uuid.Uuid

internal sealed interface DraftStart {
  class Ready(val draft: ReplyDraft, val sentRewrites: RegexRewriteLog) : DraftStart {
    constructor(draft: ReplyDraft) : this(draft, RegexRewriteLog.None)
  }

  class Refused(val result: ReplyStartResult) : DraftStart
}

internal class ReplyDraftStarts(
  private val rows: ReplyRows,
  private val leftoverDrafts: LeftoverDraftsAtStart,
  private val prompts: GenerationPrompts,
  private val rewriter: MessageRegexRewriter,
  private val live: LiveReplies,
) {
  suspend fun send(chatId: Uuid, text: String, material: ReplyMaterial): DraftStart =
    written(refusedWhenNoRow = ReplyStartResult.ChatGone) {
      val macros = prompts.macrosForNewMessage(chatId, material.prompt)
      val expanded = text.expandMacros(macros)
      val rewritten = rewriter.rewriteUserOnReceive(material.prompt.regexScripts, expanded, macros)
      rows.startReply(
        chatId,
        rewritten.text,
        material.characterId,
        AssemblyWrites(macros.variables.changes()),
        rewritten.errors,
      )?.let { draft -> DraftStart.Ready(draft, RegexRewriteLog(rewritten.rewrittenBy, rewritten.errors)) }
    }

  suspend fun retry(chatId: Uuid, material: ReplyMaterial): DraftStart =
    written(refusedWhenNoRow = ReplyStartResult.NothingToRetry) {
      val draft = rows.startRetry(chatId, material.characterId)
      if (draft == null) live.settledReplies.change { it - chatId }
      draft?.let(DraftStart::Ready)
    }

  suspend fun swipe(chatId: Uuid, messageId: Uuid): DraftStart =
    written(refusedWhenNoRow = ReplyStartResult.MessageNotLive) {
      rows.startSwipe(chatId, messageId)?.let(DraftStart::Ready)
    }

  suspend fun continueMessage(chatId: Uuid, messageId: Uuid, material: ReplyMaterial): DraftStart =
    written(refusedWhenNoRow = ReplyStartResult.MessageNotLive) {
      rows.startContinue(chatId, messageId, material.prompt.preset.continuePostfix)?.let(DraftStart::Ready)
    }

  private suspend fun written(
    refusedWhenNoRow: ReplyStartResult,
    writeRows: suspend () -> DraftStart.Ready?,
  ): DraftStart {
    leftoverDrafts.kept.await()
    return failingAs(
      DraftStart.Refused(ReplyStartResult.Failed),
      storageFull = DraftStart.Refused(ReplyStartResult.StorageFull),
    ) {
      writeRows() ?: DraftStart.Refused(refusedWhenNoRow)
    }
  }
}
