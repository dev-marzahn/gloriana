package dev.marzahn.gloriana.ui.lorebooks

import androidx.paging.map
import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.lorebook.ListedLorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookItem
import dev.marzahn.gloriana.logic.lorebook.LorebookPlaces
import dev.marzahn.gloriana.logic.lorebook.LorebookPlacesReads
import dev.marzahn.gloriana.logic.search.LibrarySearch
import dev.marzahn.gloriana.logic.search.LorebookSearchQuery
import dev.marzahn.gloriana.logic.search.LorebookSort
import dev.marzahn.gloriana.ui.folders.LibraryListSearch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlin.uuid.Uuid

class LorebookListReads(private val places: LorebookPlacesReads, librarySearch: LibrarySearch) {
  val count: Flow<Int> get() = places.lorebookCount()

  val search = LibraryListSearch<LorebookSort, LorebookSearchQuery, LorebookItem, ListedLorebook>(
    buildQuery = { filter, folderId ->
      LorebookSearchQuery(
        text = filter.searchText,
        includeTagIds = filter.includeTagIds,
        excludeTagIds = filter.excludeTagIds,
        folderId = folderId,
        favouritesOnly = filter.favouritesOnly,
        sort = filter.sort,
      )
    },
    searchPage = librarySearch::lorebooks,
    count = librarySearch::lorebookCount,
    enrich = { pages, _ ->
      pages.combine(places.placesByLorebook().fallingBackTo(emptyMap())) { pagingData, byLorebook ->
        pagingData.map { item -> ListedLorebook(item, byLorebook[item.id] ?: LorebookPlaces.Nowhere) }
      }
    },
  )

  fun inFolder(folderId: Uuid?, sort: LorebookSort): Flow<List<ListedLorebook>> = places.inFolder(folderId, sort)
}
