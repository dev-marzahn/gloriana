package dev.marzahn.gloriana.ui.folders

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.favourites.FavouriteKind
import dev.marzahn.gloriana.logic.favourites.FavouriteRepository
import dev.marzahn.gloriana.logic.favourites.FavouriteToggleResult
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.favourite_added
import dev.marzahn.gloriana.ui.resources.favourite_failed
import dev.marzahn.gloriana.ui.resources.favourite_removed
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import kotlin.uuid.Uuid

class PageFavouriteController(
  private val kind: FavouriteKind,
  storedItem: Flow<Uuid?>,
  private val favourites: FavouriteRepository,
  private val messages: AppMessages,
  private val scope: CoroutineScope,
) {
  val isFavourite: StateFlow<Boolean> = storedItem
    .readOfStoredItem(whenNotStored = false) { id -> favourites.isFavourite(kind, id) }
    .stateIn(scope, WhileCollected, false)

  private val announcementState = MutableStateFlow<String?>(null)
  val announcement: StateFlow<String?> = announcementState.asStateFlow()

  fun toggle(id: Uuid, name: String) {
    scope.launch {
      val result = failingAs(null) { favourites.toggle(kind, id) }
      when (result) {
        is FavouriteToggleResult.Updated -> {
          val label = if (result.favourite) Res.string.favourite_added else Res.string.favourite_removed
          announcementState.value = getString(label)
        }
        FavouriteToggleResult.Gone, null -> {
          messages.show(AppMessage(getString(Res.string.favourite_failed, name)))
        }
      }
    }
  }
}
