package dev.marzahn.gloriana.logic.chat

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.assets.isStorageFull
import dev.marzahn.gloriana.logic.chat.storage.MessageWithSwipes
import dev.marzahn.gloriana.logic.chat.storage.MessageWrites
import dev.marzahn.gloriana.logic.storage.RecalledRenderingUndo
import dev.marzahn.gloriana.logic.storage.RecalledSnippetsUndo
import kotlin.uuid.Uuid

class MessageActions internal constructor(private val writes: MessageWrites) {
  suspend fun editMessage(messageId: Uuid, text: String): MessageActionResult =
    mappingStorageFailures { writes.edit(messageId, text) }

  suspend fun showSwipe(messageId: Uuid, swipeIndex: Int): MessageActionResult =
    mappingStorageFailures { writes.showSwipe(messageId, swipeIndex) }

  suspend fun setHidden(chatId: Uuid, messageIds: Set<Uuid>, hidden: Boolean): MessageActionResult =
    mappingStorageFailures { writes.setHidden(chatId, messageIds, hidden) }

  suspend fun deleteMessages(chatId: Uuid, messageIds: Set<Uuid>): MessageActionResult =
    mappingStorageFailures { writes.delete(chatId, messageIds) }

  suspend fun recall(chatId: Uuid, messageId: Uuid): RecallResult =
    failingAs({ if (it.isStorageFull()) RecallResult.StorageFull else RecallResult.Failed }) {
      writes.recall(chatId, messageId)
    }
  suspend fun undoRecall(undo: RecallUndo): MessageActionResult = mappingStorageFailures { writes.restore(undo) }

  private suspend fun mappingStorageFailures(write: suspend () -> MessageActionResult): MessageActionResult =
    failingAs({ if (it.isStorageFull()) MessageActionResult.StorageFull else MessageActionResult.Failed }, write)
}

enum class MessageActionResult { Done, Gone, BeingWritten, StorageFull, Failed }

sealed interface RecallResult {
  data class Recalled(val undo: RecallUndo) : RecallResult

  data object Gone : RecallResult

  data object StorageFull : RecallResult

  data object Failed : RecallResult
}

class RecallUndo internal constructor(
  internal val recalled: List<MessageWithSwipes>,
  internal val lastLeft: Uuid?,
  internal val recalledSnippets: RecalledSnippetsUndo,
  internal val recalledRendering: RecalledRenderingUndo,
) {
  val composerText: String? = recalled.first().let { first ->
    first.swipes.singleOrNull { it.swipeIndex == first.message.shownSwipe }?.text
      ?.takeIf { first.message.role == MessageRole.User }
  }
}
