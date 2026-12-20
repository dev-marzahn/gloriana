package dev.marzahn.gloriana.ui.chats

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import dev.marzahn.gloriana.logic.rendering.storage.BlockKind
import dev.marzahn.gloriana.ui.rendering.blocks.BlockStates
import dev.marzahn.gloriana.ui.rendering.blocks.rememberBlockStates
import dev.marzahn.gloriana.ui.rendering.web.SectionReveal
import kotlin.uuid.Uuid

@Stable
internal class ShownBlockStates(
  val visible: BlockStates,
  val staged: BlockStates,
  val generation: SectionReveal.Generation?,
)

@Composable
internal fun rememberShownBlockStates(
  chatId: Uuid,
  display: ChatDisplayState,
  reveal: SectionReveal = SectionReveal.Immediate,
  save: (ChatIntent.SetBlockOpen) -> Unit,
): ShownBlockStates {
  val writes = remember(chatId) { mutableStateMapOf<BlockKind, BlockWrite>() }
  val committed = remember(chatId) { mutableStateMapOf<BlockKind, BlockWrite>() }
  val observed = committed.toMap().filter { (kind, write) -> write.observed(display.blockRevisions[kind]) }
  if (observed.isNotEmpty()) SideEffect {
    observed.forEach { (kind, write) -> if (committed[kind] === write) committed.remove(kind) }
  }
  val overrides = (committed.toMap() - observed.keys) + writes.toMap()
  val requestedMap = display.blockStates + overrides.mapValues { it.value.open }
  val onToggle: (BlockKind, Boolean) -> Unit = { kind, open ->
    val write = BlockWrite(open)
    writes[kind] = write
    save(ChatIntent.SetBlockOpen(kind, open) { revision ->
      if (revision != null) committed[kind] = BlockWrite(open, revision)
      if (writes[kind] === write) writes.remove(kind)
    })
  }
  val requested = rememberBlockStates(requestedMap, onToggle)
  if (!reveal.coordinated) {
    return ShownBlockStates(visible = requested, staged = requested, generation = null)
  }
  var visibleMap by remember(chatId, reveal) { mutableStateOf(requestedMap) }
  var stagedMap by remember(chatId, reveal) { mutableStateOf(requestedMap) }
  var generation by remember(chatId, reveal) { mutableStateOf<SectionReveal.Generation?>(null) }
  DisposableEffect(reveal) { onDispose { reveal.cancelCurrent() } }
  if (requestedMap != stagedMap) {
    SideEffect {
      stagedMap = requestedMap
      generation = reveal.begin { visibleMap = requestedMap }
    }
  }
  val visible = rememberBlockStates(visibleMap, onToggle)
  val staged = rememberBlockStates(stagedMap, onToggle)
  return ShownBlockStates(visible = visible, staged = staged, generation = generation)
}

private class BlockWrite(val open: Boolean, private val revision: Long? = null) {
  fun observed(stored: Long?): Boolean = revision != null && stored != null && stored >= revision
}

internal fun Modifier.sealAfterMeasure(
  reveal: SectionReveal,
  generation: SectionReveal.Generation?,
): Modifier = if (generation == null) {
  this
} else {
  layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    reveal.seal(generation)
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
  }
}
