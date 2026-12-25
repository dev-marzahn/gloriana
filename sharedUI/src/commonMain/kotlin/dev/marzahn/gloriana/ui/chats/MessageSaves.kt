package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.chat.MessageActionResult
import dev.marzahn.gloriana.logic.chat.MessageActions
import dev.marzahn.gloriana.logic.generation.MessageRemovals
import dev.marzahn.gloriana.logic.rendering.storage.BlockKind
import dev.marzahn.gloriana.logic.rendering.storage.BlockStateRepository
import dev.marzahn.gloriana.logic.rendering.storage.ChatScriptsAllowed
import dev.marzahn.gloriana.logic.rendering.storage.TierOverrideRepository
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.uuid.Uuid

internal class MessageSaves(
  private val actions: MessageActions,
  private val removals: MessageRemovals,
  private val tierOverrides: TierOverrideRepository,
  private val chatScriptsAllowed: ChatScriptsAllowed,
  private val blockStates: BlockStateRepository,
  private val problems: ProblemLog,
) {
  private val blockWrites = Mutex()

  suspend fun save(chatId: Uuid, write: MessageWrite.Stored): MessageActionResult = when (write) {
    is MessageWrite.Hide -> actions.setHidden(chatId, write.ids, write.hidden)
    is MessageWrite.Delete -> removals.deleteMessages(chatId, write.ids)
    is MessageWrite.SwitchSwipe -> actions.showSwipe(write.id, write.index)
    is MessageWrite.DrawAs -> drawChoice { tierOverrides.setMessageOverride(chatId, write.id, write.tier) }
    is MessageWrite.ChatTierOverride -> drawChoice { tierOverrides.setChatOverride(chatId, write.tier) }
    is MessageWrite.ChatScriptsAllowed -> drawChoice { chatScriptsAllowed.setAllowed(chatId, write.allowed) }
  }

  suspend fun setBlockOpen(chatId: Uuid, kind: BlockKind, open: Boolean): Long? = failingAs<Long?>({
    problems.record("Block state could not be saved", it)
    null
  }) {
    blockWrites.withLock { blockStates.setOpen(chatId, kind, open) }
  }

  private suspend inline fun drawChoice(crossinline write: suspend () -> Unit): MessageActionResult =
    failingAs(MessageActionResult.Failed, storageFull = MessageActionResult.StorageFull) {
      write()
      MessageActionResult.Done
    }
}

internal val MessageActionResult.failed: Boolean
  get() = this == MessageActionResult.StorageFull || this == MessageActionResult.Failed

internal val MessageActionResult.storageFull: Boolean get() = this == MessageActionResult.StorageFull
