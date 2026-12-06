package dev.marzahn.gloriana.logic.chat.fork

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.assets.isStorageFull
import kotlin.uuid.Uuid

class ChatFork internal constructor(private val writes: ChatForkWrites) {
  suspend fun fork(
    chatId: Uuid,
    messageId: Uuid,
    titleFor: (String) -> String,
  ): ForkResult = failingAs({ if (it.isStorageFull()) ForkResult.StorageFull else ForkResult.Failed }) {
    writes.fork(chatId, messageId, titleFor)
  }
}

sealed interface ForkResult {
  data class Forked(val chatId: Uuid, val leftOutGenerating: Boolean) : ForkResult

  data object ChatGone : ForkResult

  data object CharacterGone : ForkResult

  data object MessageGone : ForkResult

  data object StorageFull : ForkResult

  data object Failed : ForkResult
}
