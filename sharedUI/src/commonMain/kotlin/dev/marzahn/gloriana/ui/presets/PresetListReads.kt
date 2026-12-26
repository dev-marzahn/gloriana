package dev.marzahn.gloriana.ui.presets

import dev.marzahn.gloriana.logic.app.ShippedDefaultsAtStart
import dev.marzahn.gloriana.logic.presets.PresetLookup
import dev.marzahn.gloriana.logic.presets.PresetRepository
import dev.marzahn.gloriana.logic.presets.PresetSummary
import dev.marzahn.gloriana.ui.lists.DefaultedListing
import dev.marzahn.gloriana.ui.lists.UserOrderMoves
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlin.uuid.Uuid

class PresetListReads(
  private val repository: PresetRepository,
  private val lookup: PresetLookup,
  private val shippedDefaults: ShippedDefaultsAtStart,
  private val sessions: PresetSessions,
) {
  val count: Flow<Int> get() = repository.presetCount()

  @OptIn(ExperimentalCoroutinesApi::class)
  fun movesIn(openFolderId: Flow<Uuid?>, scope: CoroutineScope) = UserOrderMoves(
    scope,
    repository.order,
    openFolderId.flatMapLatest { repository.presetsInFolder(it) },
    PresetSummary::id,
  )

  fun listing(moves: UserOrderMoves<PresetSummary>) =
    DefaultedListing(moves, lookup.default(), sessions.storedWork.rowWork, shippedDefaults.written::await)
}
