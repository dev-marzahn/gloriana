package dev.marzahn.gloriana.ui.chats

import androidx.lifecycle.SavedStateHandle
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlin.uuid.Uuid

internal class ShownChat(
  private val messages: AppMessages,
  drafts: ChatDrafts,
  saved: SavedStateHandle,
  val scope: CoroutineScope,
) : AutoCloseable {
  private val shownId = MutableStateFlow<Uuid?>(null)
  private val savedDrafts = SavedDrafts(drafts, saved, scope)
  private val focusRequests =
    MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

  val id: StateFlow<Uuid?> = shownId.asStateFlow()
  val note = MutableStateFlow<ChatNote?>(null)
  val ask = MutableStateFlow<ChatAsk?>(null)
  val work = MutableStateFlow(MessageWorkUi.Idle)
  val focusComposer: SharedFlow<Unit> = focusRequests.asSharedFlow()

  fun show(chatId: Uuid) {
    note.value = null
    ask.value = null
    work.value = MessageWorkUi.Idle
    savedDrafts.follow(chatId)
    shownId.value = chatId
  }

  fun shows(chatId: Uuid): Boolean = shownId.value == chatId

  suspend fun onceNothingIsAsked(place: () -> Unit) {
    while (ask.value != null) ask.first { it == null }
    place()
  }

  fun focusComposerIfShown(chatId: Uuid) {
    if (shows(chatId)) focusRequests.tryEmit(Unit)
  }

  fun noteNotDone(write: MessageWrite, storageFull: Boolean) {
    note.value = ChatNote.NotDone(write, storageFull)
  }

  fun say(text: String) = messages.show(AppMessage(text))

  fun forgetDraft(chatId: Uuid) = savedDrafts.forget(chatId)

  override fun close() = savedDrafts.close()
}
