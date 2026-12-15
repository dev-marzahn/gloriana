package dev.marzahn.gloriana.ui.library

import dev.marzahn.gloriana.logic.search.CharacterSearchQuery
import dev.marzahn.gloriana.logic.search.CharacterSort
import dev.marzahn.gloriana.logic.settings.LibrarySorts
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlin.uuid.Uuid

private const val SEARCH_DEBOUNCE_MS = 150L

data class CharacterFilterState(
  val searchText: String = "",
  val includeTagIds: Set<Uuid> = emptySet(),
  val excludeTagIds: Set<Uuid> = emptySet(),
  val favouritesOnly: Boolean = false,
  val hasLorebook: Boolean = false,
  val sort: CharacterSort = CharacterSort.NewestFirst,
) {
  val hasFilters: Boolean
    get() = includeTagIds.isNotEmpty() || excludeTagIds.isNotEmpty() || favouritesOnly || hasLorebook

  val isSearchingOrFiltering: Boolean
    get() = searchText.isNotBlank() || hasFilters

  val tagFilterCount: Int
    get() = includeTagIds.size + excludeTagIds.size
}

@OptIn(FlowPreview::class)
class CharacterFilterController(private val sorts: LibrarySorts) {
  private val searchText = MutableStateFlow("")
  private val includeTagIds = MutableStateFlow<Set<Uuid>>(emptySet())
  private val excludeTagIds = MutableStateFlow<Set<Uuid>>(emptySet())
  private val favouritesOnly = MutableStateFlow(false)
  private val hasLorebook = MutableStateFlow(false)

  val sort: Flow<CharacterSort> = sorts.sorts.map { it.characters }.distinctUntilChanged()

  val state: Flow<CharacterFilterState> = combine(
    searchText,
    includeTagIds,
    excludeTagIds,
    favouritesOnly,
    hasLorebook,
  ) { text, include, exclude, favs, lorebook ->
    CharacterFilterState(text, include, exclude, favs, lorebook)
  }.combine(sort) { filter, currentSort -> filter.copy(sort = currentSort) }

  private val debouncedText: Flow<String> = searchText
    .debounce { text -> if (text.isEmpty()) 0L else SEARCH_DEBOUNCE_MS }
    .distinctUntilChanged()

  fun searchQuery(openFolderId: Flow<Uuid?>): Flow<CharacterSearchQuery?> = combine(
    debouncedText,
    includeTagIds,
    excludeTagIds,
    openFolderId,
    favouritesOnly,
  ) { text, include, exclude, folderId, favs ->
    CharacterSearchQuery(
      text = text,
      includeTagIds = include,
      excludeTagIds = exclude,
      folderId = folderId,
      favouritesOnly = favs,
    )
  }.combine(combine(hasLorebook, sort, ::Pair)) { query, (lorebook, currentSort) ->
    val full = query.copy(hasLorebook = lorebook, sort = currentSort)
    val active = full.text.isNotBlank() ||
      full.includeTagIds.isNotEmpty() ||
      full.excludeTagIds.isNotEmpty() ||
      full.favouritesOnly ||
      full.hasLorebook
    if (active) full else null
  }.distinctUntilChanged()

  fun setSearchText(text: String) {
    searchText.value = text
  }

  fun setSort(sort: CharacterSort) = sorts.setCharacterSort(sort)

  fun toggleFavourites() {
    favouritesOnly.update { !it }
  }

  fun toggleHasLorebook() {
    hasLorebook.update { !it }
  }

  fun cycleTag(tagId: Uuid) {
    when {
      tagId in includeTagIds.value -> {
        includeTagIds.update { it - tagId }
        excludeTagIds.update { it + tagId }
      }
      tagId in excludeTagIds.value -> {
        excludeTagIds.update { it - tagId }
      }
      else -> {
        includeTagIds.update { it + tagId }
      }
    }
  }

  fun clearTagFilters() {
    includeTagIds.value = emptySet()
    excludeTagIds.value = emptySet()
  }

  fun clearFilters() {
    clearTagFilters()
    favouritesOnly.value = false
    hasLorebook.value = false
  }

  fun resetAll() {
    searchText.value = ""
    clearFilters()
  }
}
