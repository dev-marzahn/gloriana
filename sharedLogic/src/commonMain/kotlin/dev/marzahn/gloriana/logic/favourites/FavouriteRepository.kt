package dev.marzahn.gloriana.logic.favourites

import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.LibraryItemTables
import dev.marzahn.gloriana.logic.storage.SearchableItemTable
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.writeTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.uuid.Uuid

class FavouriteRepository internal constructor(
  private val database: GlorianaDatabase,
  private val items: LibraryItemTables,
  private val clock: UpdatedAtClock,
) {
  fun isFavourite(kind: FavouriteKind, itemId: Uuid): Flow<Boolean> =
    table(kind).observeFavourite(itemId).map { it == true }

  fun favouriteIds(kind: FavouriteKind): Flow<Set<Uuid>> =
    table(kind).observeFavouriteIds().map { it.toSet() }

  suspend fun setFavourite(kind: FavouriteKind, itemId: Uuid, favourite: Boolean): Boolean =
    database.writeTransaction {
      table(kind).setFavourite(itemId, favourite, clock.now()) > 0
    }

  suspend fun toggle(kind: FavouriteKind, itemId: Uuid): FavouriteToggleResult =
    database.writeTransaction {
      val current = table(kind).findFavourite(itemId) ?: return@writeTransaction FavouriteToggleResult.Gone
      val next = !current
      table(kind).setFavourite(itemId, next, clock.now())
      FavouriteToggleResult.Updated(next)
    }

  private fun table(kind: FavouriteKind): SearchableItemTable = when (kind) {
    FavouriteKind.Character -> items.characters
    FavouriteKind.Persona -> items.personas
    FavouriteKind.Lorebook -> items.lorebooks
  }
}
