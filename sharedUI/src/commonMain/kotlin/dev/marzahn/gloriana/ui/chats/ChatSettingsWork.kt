package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.ui.files.ExportState
import dev.marzahn.gloriana.ui.files.SaveTarget
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

internal class ChatSettingsWork(
  private val renamer: ChatRenamer,
  private val deletion: ChatDeletion,
  private val exports: ChatExports,
  private val picks: ChatPicks,
  private val panel: ChatPanelChoice,
  private val shown: ShownChat,
) {
  val panelOpen: Flow<Boolean> = panel.open

  fun keepPanel(open: Boolean) {
    shown.scope.launch { panel.keep(open) }
  }

  fun rename(page: ChatPage, intent: ChatIntent.Renaming) = renamer.on(page, intent)

  fun pick(page: ChatPage, intent: ChatIntent.Picking) = picks.pick(page, intent)

  fun export(page: ChatPage, target: SaveTarget) = unlessWriting(page) {
    dismissNote(page.chat.id)
    exports.start(page.chat.id, target)
  }

  fun exportNote(chatId: Uuid): Flow<ChatNote?> = exports.runs.state(chatId).map { it.asNote() }

  fun dismissNote(chatId: Uuid) {
    shown.note.value = null
    exports.runs.dismiss(chatId)
  }

  fun askToDelete(page: ChatPage) = unlessWriting(page) { deletion.ask() }

  fun confirmDelete(page: ChatPage) = unlessWriting(page) { deletion.confirm(page) }

  fun retryDelete(page: ChatPage) = unlessWriting(page) { deletion.retry(page) }

  fun deletedHere(chatId: Uuid): Boolean = deletion.deletedHere == chatId

  private inline fun unlessWriting(page: ChatPage, act: () -> Unit) {
    if (!page.writing) act()
  }
}

private fun ExportState?.asNote(): ChatNote? = when (this) {
  is ExportState.NotSaved -> ChatNote.NotExported(this)
  is ExportState.Running, null -> null
}
