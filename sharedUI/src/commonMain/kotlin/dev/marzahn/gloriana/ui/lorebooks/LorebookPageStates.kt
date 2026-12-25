package dev.marzahn.gloriana.ui.lorebooks

import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.lorebook.LorebookPlaces
import dev.marzahn.gloriana.logic.lorebook.LorebookPlacesReads
import dev.marzahn.gloriana.logic.lorebook.LorebookRepository
import dev.marzahn.gloriana.logic.tags.TagRepository
import dev.marzahn.gloriana.ui.itempages.newPageUntilSaved
import dev.marzahn.gloriana.ui.state.StoredReads
import dev.marzahn.gloriana.ui.state.StoredRow
import dev.marzahn.gloriana.ui.state.StoredValue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach

class LorebookPageStates(
  private val repository: LorebookRepository,
  private val places: LorebookPlacesReads,
  private val tags: TagRepository,
  private val exports: LorebookExports,
  private val sessions: LorebookSessions,
) {
  private val reads = StoredReads.rows<LorebookCopy>()
  private val placeReads = StoredReads.values<LorebookPlaces>()

  fun retry() {
    reads.retry()
    placeReads.retry()
  }

  fun latestStored(page: LorebookPageState.Shown): LorebookCopy? =
    (reads.latest(page.route) as? StoredValue.Found)?.value ?: page.storedCopy

  fun of(route: LorebookPageRoute): Flow<LorebookPageState> = when (route) {
    is NewLorebookRoute -> sessions.session(route.edited).newPageUntilSaved(
      savedAs = { session ->
        LorebookRoute(route.opening.id, folderName = route.folderName).takeIf { session.saved }
      },
      savedPage = ::of,
      newPage = { session -> LorebookPageState.Shown(route, null, LorebookPlaces.Nowhere, session) },
    )
    is LorebookRoute -> combine(
      follow(route),
      placeReads.follow(route.id) { places.of(route.id) },
      sessions.session(route.edited),
      exports.runs.state(route.id),
    ) { row, at, session, export ->
      when (row) {
        StoredValue.Loading -> LorebookPageState.Loading
        StoredValue.CouldNotLoad -> LorebookPageState.CouldNotLoad
        StoredRow.Gone -> LorebookPageState.Gone
        is StoredValue.Found -> when (at) {
          StoredValue.Loading -> LorebookPageState.Loading
          StoredValue.CouldNotLoad -> LorebookPageState.CouldNotLoad
          is StoredValue.Found -> LorebookPageState.Shown(
            route = route,
            stored = row.value.lorebook,
            places = at.value,
            session = session,
            export = export,
            storedTags = row.value.tags,
          )
        }
      }
    }
  }

  private fun follow(route: LorebookRoute): Flow<StoredRow<LorebookCopy>> =
    reads.follow(route) {
      combine(
        repository.lorebook(route.id),
        tags.tagsOf(LibraryItemKind.Lorebook, route.id).map { list -> list.map { it.name } },
      ) { lorebook, tagNames ->
        lorebook?.let { LorebookCopy(it, tagNames) }
      }
    }.onEach { row -> if (row is StoredValue.Found) sessions.storedNow(route.edited, row.value) }
}
