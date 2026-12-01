package dev.marzahn.gloriana.ui.chats

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlin.uuid.Uuid

internal class ShownComposer(private val shownChat: () -> Uuid?) {
  private val requests = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

  val focusRequests: SharedFlow<Unit> = requests

  fun shows(chatId: Uuid): Boolean = shownChat() == chatId

  fun focusIfShown(chatId: Uuid) {
    if (shows(chatId)) requests.tryEmit(Unit)
  }
}
