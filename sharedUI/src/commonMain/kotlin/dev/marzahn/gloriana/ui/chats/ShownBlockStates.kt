package dev.marzahn.gloriana.ui.chats

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import dev.marzahn.gloriana.logic.rendering.storage.BlockKind
import dev.marzahn.gloriana.ui.rendering.blocks.BlockStates
import dev.marzahn.gloriana.ui.rendering.blocks.rememberBlockStates
import kotlin.uuid.Uuid

@Composable
internal fun rememberShownBlockStates(
  chatId: Uuid,
  display: ChatDisplayState,
  save: (ChatIntent.SetBlockOpen) -> Unit,
): BlockStates {
  val writes = remember(chatId) { mutableStateMapOf<BlockKind, BlockWrite>() }
  val committed = remember(chatId) { mutableStateMapOf<BlockKind, BlockWrite>() }
  val observed = committed.toMap().filter { (kind, write) -> write.observed(display.blockRevisions[kind]) }
  if (observed.isNotEmpty()) SideEffect {
    observed.forEach { (kind, write) -> if (committed[kind] === write) committed.remove(kind) }
  }
  val overrides = (committed.toMap() - observed.keys) + writes.toMap()
  return rememberBlockStates(display.blockStates + overrides.mapValues { it.value.open }) { kind, open ->
    val write = BlockWrite(open)
    writes[kind] = write
    save(ChatIntent.SetBlockOpen(kind, open) { revision ->
      if (revision != null) committed[kind] = BlockWrite(open, revision)
      if (writes[kind] === write) writes.remove(kind)
    })
  }
}

private class BlockWrite(val open: Boolean, private val revision: Long? = null) {
  fun observed(stored: Long?): Boolean = revision != null && stored != null && stored >= revision
}
