package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshotFlow
import dev.marzahn.gloriana.logic.writing.LiveWritingImprovement
import dev.marzahn.gloriana.logic.writing.WritingImprover
import dev.marzahn.gloriana.logic.writing.WritingStartResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

private class HeldImprovement(val chatId: Uuid, val originalDraft: String, val improvedText: String)

private val ImproveWritingKeysNotReadyNotes = KeysNotReadyNotes(
  missing = ChatNote::ImproveWritingKeysMissing,
  unreadable = ChatNote::ImproveWritingKeysUnreadable,
  other = ChatNote.ImproveWritingNotStarted,
)

@OptIn(ExperimentalCoroutinesApi::class)
internal class ComposerImprovement(
  private val improver: WritingImprover,
  private val drafts: ChatDrafts,
  private val prompts: ChatPrompts,
  private val keyUnlock: ChatKeyUnlock,
  private val composer: ShownComposer,
  private val scope: CoroutineScope,
) {
  private val held = MutableStateFlow<HeldImprovement?>(null)
  private val pendingUndo = mutableMapOf<Uuid, HeldImprovement>()
  private val failedWhileAway = mutableMapOf<Uuid, ChatNote.ImproveWritingFailed>()

  val offeringUndo: Flow<Boolean> = held.map { it != null }

  init {
    scope.launch {
      improver.improvements.collect { live -> live.forEach { (chatId, run) -> seen(chatId, run) } }
    }
    scope.launch {
      held.collectLatest { undo ->
        if (undo == null) return@collectLatest
        val field = drafts.field(undo.chatId)
        snapshotFlow { field.text.toString() }.first { it != undo.improvedText }
        held.compareAndSet(undo, null)
      }
    }
  }

  fun start(page: ChatPage) {
    val chatId = page.chat.id
    if (page.generating || !page.canGoOn) return
    val draft = drafts.current(chatId)
    if (draft.isBlank()) return
    prompts.note.value = null
    scope.launch {
      when (val result = improver.improve(chatId, draft)) {
        WritingStartResult.Started,
        WritingStartResult.NothingToImprove,
        WritingStartResult.GenerationRunning,
        WritingStartResult.ChatGone,
        -> Unit
        WritingStartResult.NoConnection -> prompts.note.value = ChatNote.ImproveWritingNoConnection
        WritingStartResult.ConnectionGone, WritingStartResult.ConnectionUnreadable ->
          prompts.note.value = ChatNote.ImproveWritingNotStarted
        is WritingStartResult.KeysNotReady ->
          keyUnlock.notReady(result.connection, result.error, ImproveWritingKeysNotReadyNotes) { start(page) }
      }
    }
  }

  fun undo() {
    val undo = held.value ?: return
    endUndo()
    drafts.field(undo.chatId).setTextAndPlaceCursorAtEnd(undo.originalDraft)
    composer.focusIfShown(undo.chatId)
  }

  fun endUndo() {
    held.value = null
  }

  fun shown(chatId: Uuid) {
    endUndo()
    failedWhileAway.remove(chatId)?.let { prompts.note.value = it }
    pendingUndo.remove(chatId)?.let { pending ->
      if (drafts.current(chatId) == pending.improvedText) held.value = pending
    }
  }

  private fun seen(chatId: Uuid, live: LiveWritingImprovement) {
    when (live) {
      is LiveWritingImprovement.Writing -> {
        drafts.holdAside(chatId, live.originalDraft)
        drafts.field(chatId).setTextAndPlaceCursorAtEnd(live.arrived)
      }
      is LiveWritingImprovement.Improved -> {
        drafts.field(chatId).setTextAndPlaceCursorAtEnd(live.text)
        drafts.releaseAside(chatId)
        improver.dismiss(chatId)
        val undo = HeldImprovement(chatId, live.originalDraft, live.text)
        if (composer.shows(chatId)) {
          held.value = undo
          composer.focusIfShown(chatId)
        } else {
          pendingUndo[chatId] = undo
        }
      }
      is LiveWritingImprovement.Stopped -> restoreDraft(chatId, live.originalDraft)
      is LiveWritingImprovement.Failed -> {
        restoreDraft(chatId, live.originalDraft)
        val note = ChatNote.ImproveWritingFailed(live.failure, live.connection, live.logId)
        if (composer.shows(chatId)) {
          prompts.note.value = note
        } else {
          failedWhileAway[chatId] = note
        }
      }
    }
  }

  private fun restoreDraft(chatId: Uuid, originalDraft: String) {
    drafts.field(chatId).setTextAndPlaceCursorAtEnd(originalDraft)
    drafts.releaseAside(chatId)
    improver.dismiss(chatId)
    composer.focusIfShown(chatId)
  }
}
