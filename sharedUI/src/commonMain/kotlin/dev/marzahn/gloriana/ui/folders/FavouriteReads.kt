package dev.marzahn.gloriana.ui.folders

import dev.marzahn.gloriana.logic.favourites.FavouriteKind
import dev.marzahn.gloriana.logic.favourites.FavouriteRepository
import dev.marzahn.gloriana.ui.state.StoredReads
import dev.marzahn.gloriana.ui.state.StoredValue
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.shareIn
import kotlin.uuid.Uuid

class FavouriteReads(kind: FavouriteKind, repository: FavouriteRepository, scope: CoroutineScope) {
  private val reads = StoredReads.values<Set<Uuid>>()

  val ids: Flow<Set<Uuid>> = reads.follow(kind) { repository.favouriteIds(kind) }
    .mapNotNull { stored ->
      when (stored) {
        StoredValue.Loading -> null
        StoredValue.CouldNotLoad -> emptySet()
        is StoredValue.Found -> stored.value
      }
    }
    .shareIn(scope, WhileCollected, replay = 1)

  fun retry() = reads.retry()
}
