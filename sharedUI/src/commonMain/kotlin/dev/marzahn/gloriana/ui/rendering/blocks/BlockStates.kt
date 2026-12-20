package dev.marzahn.gloriana.ui.rendering.blocks

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import dev.marzahn.gloriana.logic.rendering.storage.BlockKind

@Stable
class BlockStates(
  val remembered: Map<BlockKind, Boolean>,
  private val onToggle: (BlockKind, Boolean) -> Unit,
) {
  fun isOpen(kind: BlockKind, defaultOpen: Boolean): Boolean = remembered[kind] ?: defaultOpen

  fun toggle(kind: BlockKind, defaultOpen: Boolean) {
    toggleDisplayed(kind, isOpen(kind, defaultOpen))
  }

  internal fun toggleDisplayed(kind: BlockKind, open: Boolean) {
    onToggle(kind, !open)
  }
}

@Composable
fun rememberBlockStates(
  remembered: Map<BlockKind, Boolean>,
  onToggle: (BlockKind, Boolean) -> Unit,
): BlockStates {
  val latestToggle by rememberUpdatedState(onToggle)
  return remember(remembered) {
    BlockStates(remembered) { kind, open -> latestToggle(kind, open) }
  }
}

@Composable
fun rememberLocalBlockStates(): BlockStates {
  val states = remember { mutableStateMapOf<BlockKind, Boolean>() }
  val snapshot = states.toMap()
  return remember(snapshot) {
    BlockStates(snapshot) { kind, open -> states[kind] = open }
  }
}
