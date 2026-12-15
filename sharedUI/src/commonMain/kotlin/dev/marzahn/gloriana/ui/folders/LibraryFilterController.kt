package dev.marzahn.gloriana.ui.folders

import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlin.uuid.Uuid

private const val SEARCH_DEBOUNCE_MS = 150L

class HasLorebookFilter {
  private val active = MutableStateFlow(false)
  val state: StateFlow<Boolean> = active

  fun toggle() {
    active.update { !it }
  }

  internal fun clear() {
    active.value = false
  }
}

data class LibraryFilterState<Sort>(
  val sort: Sort,
  val searchText: String = "",
  val includeTagIds: Set<Uuid> = emptySet(),
  val excludeTagIds: Set<Uuid> = emptySet(),
  val favouritesOnly: Boolean = false,
  val hasLorebook: Boolean? = null,
) {
  val hasFilters: Boolean
    get() = includeTagIds.isNotEmpty() || excludeTagIds.isNotEmpty() || favouritesOnly || hasLorebook == true

  val isSearchingOrFiltering: Boolean
    get() = searchText.isNotBlank() || hasFilters

  val tagFilterCount: Int
    get() = includeTagIds.size + excludeTagIds.size
}

@OptIn(FlowPreview::class)
class LibraryFilterController<Sort>(
  val sort: Flow<Sort>,
  private val onSetSort: (Sort) -> Unit,
  val lorebookFilter: HasLorebookFilter? = null,
) {
  private val searchText = MutableStateFlow("")
  private val includeTagIds = MutableStateFlow<Set<Uuid>>(emptySet())
  private val excludeTagIds = MutableStateFlow<Set<Uuid>>(emptySet())
  private val favouritesOnly = MutableStateFlow(false)
  private val hasLorebook: Flow<Boolean?> = lorebookFilter?.state ?: flowOf(null)

  val state: Flow<LibraryFilterState<Sort>> = combine(
    searchText,
    includeTagIds,
    excludeTagIds,
    favouritesOnly,
    hasLorebook,
  ) { text, include, exclude, favs, lorebook ->
    FilterInputs(text, include, exclude, favs, lorebook)
  }.combine(sort) { inputs, currentSort ->
    LibraryFilterState(
      sort = currentSort,
      searchText = inputs.text,
      includeTagIds = inputs.include,
      excludeTagIds = inputs.exclude,
      favouritesOnly = inputs.favs,
      hasLorebook = inputs.lorebook,
    )
  }

  private val debouncedText: Flow<String> = searchText
    .debounce { text -> if (text.isEmpty()) 0L else SEARCH_DEBOUNCE_MS }
    .distinctUntilChanged()

  fun <Query : Any> searchQuery(
    openFolderId: Flow<Uuid?>,
    build: (LibraryFilterState<Sort>, folderId: Uuid?) -> Query,
  ): Flow<Query?> = combine(
    debouncedText,
    includeTagIds,
    excludeTagIds,
    favouritesOnly,
    hasLorebook,
  ) { text, include, exclude, favs, lorebook ->
    FilterInputs(text, include, exclude, favs, lorebook)
  }.combine(combine(openFolderId, sort, ::Pair)) { inputs, (folderId, currentSort) ->
    val filter = LibraryFilterState(
      sort = currentSort,
      searchText = inputs.text,
      includeTagIds = inputs.include,
      excludeTagIds = inputs.exclude,
      favouritesOnly = inputs.favs,
      hasLorebook = inputs.lorebook,
    )
    if (filter.isSearchingOrFiltering) build(filter, folderId) else null
  }.distinctUntilChanged()

  fun setSearchText(text: String) {
    searchText.value = text
  }

  fun setSort(sort: Sort) = onSetSort(sort)

  fun toggleFavourites() {
    favouritesOnly.update { !it }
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
    lorebookFilter?.clear()
  }

  fun resetAll() {
    searchText.value = ""
    clearFilters()
  }
}

private data class FilterInputs(
  val text: String,
  val include: Set<Uuid>,
  val exclude: Set<Uuid>,
  val favs: Boolean,
  val lorebook: Boolean?,
)
