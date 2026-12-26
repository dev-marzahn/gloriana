package dev.marzahn.gloriana.ui.personas

import dev.marzahn.gloriana.logic.assets.AssetFiles
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.lorebook.AttachTarget
import dev.marzahn.gloriana.logic.lorebook.LorebookItem
import dev.marzahn.gloriana.logic.lorebook.LorebookRepository
import dev.marzahn.gloriana.logic.personas.Persona
import dev.marzahn.gloriana.logic.personas.PersonaLookup
import dev.marzahn.gloriana.logic.personas.PersonaRepository
import dev.marzahn.gloriana.logic.tags.TagRepository
import dev.marzahn.gloriana.ui.itempages.newPageUntilSaved
import dev.marzahn.gloriana.ui.state.StoredReads
import dev.marzahn.gloriana.ui.state.StoredRow
import dev.marzahn.gloriana.ui.state.StoredValue
import dev.marzahn.gloriana.ui.state.defaultIdsOf
import dev.marzahn.gloriana.ui.state.markedDefaultWhen
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach

class PersonaPageStates(
  private val repository: PersonaRepository,
  private val lookup: PersonaLookup,
  private val lorebooks: LorebookRepository,
  private val tags: TagRepository,
  private val assets: AssetFiles,
  private val sessions: PersonaSessions,
) {
  private val reads = StoredReads.rows<PersonaRead>()
  private val lorebookLists = StoredReads.values<List<LorebookItem>>()

  fun retry() {
    reads.retry()
    lorebookLists.retry()
  }

  fun of(route: PersonaRoute): Flow<PersonaPageState> = when (route) {
    is PersonaRoute.New -> sessions.session(route.edited)
      .combine(lorebookLists.follow(route) { lorebooks.lorebooks() }, ::Pair)
      .newPageUntilSaved(
        savedAs = { (session) ->
          PersonaRoute.Saved(route.opening.id, folderName = route.folderName).takeIf { session.saved }
        },
        savedPage = ::of,
        newPage = { (session, all) -> newPage(route, session, all) },
      )
    is PersonaRoute.Saved -> combine(follow(route), sessions.session(route.edited)) { row, session ->
      when (row) {
        StoredValue.Loading -> PersonaPageState.Loading
        StoredValue.CouldNotLoad -> PersonaPageState.CouldNotLoad
        StoredRow.Gone -> PersonaPageState.Gone
        is StoredValue.Found -> shown(route, session, row.value)
      }
    }
  }

  private fun newPage(
    route: PersonaRoute.New,
    session: PersonaSession,
    all: StoredValue<List<LorebookItem>>,
  ): PersonaPageState = when (all) {
    StoredValue.Loading -> PersonaPageState.Loading
    StoredValue.CouldNotLoad -> PersonaPageState.LorebooksNotLoaded
    is StoredValue.Found ->
      shown(route, session, PersonaRead(stored = null, isDefault = false, showDefaultMark = false, all.value))
  }

  private fun shown(route: PersonaRoute, session: PersonaSession, read: PersonaRead) = PersonaPageState.Shown(
    route = route,
    stored = read.stored,
    session = session,
    isDefault = read.isDefault,
    showDefaultMark = read.showDefaultMark,
    lorebooks = read.all,
    avatarPath = session.currentCopy(read.stored).fields.avatar?.let(assets::pathOf),
  )

  private fun follow(route: PersonaRoute.Saved): Flow<StoredRow<PersonaRead>> =
    reads.follow(route) { personaRead(route) }
      .onEach { row ->
        if (row is StoredValue.Found) row.value.stored?.let { sessions.storedNow(route.edited, it.copy) }
      }

  private fun personaRead(route: PersonaRoute.Saved): Flow<PersonaRead?> = combine(
    repository.persona(route.id).markedDefaultWhen(
      route.id,
      defaultIdsOf(repository.personas(), lookup.default(), Persona::id) { it.fields.name },
    ),
    lorebooks.attachedTo(AttachTarget.Persona(route.id)).map { attached -> attached.mapTo(HashSet()) { it.id } },
    lorebooks.lorebooks(),
    tags.tagsOf(LibraryItemKind.Persona, route.id).map { list -> list.map { it.name } },
  ) { marked, links, all, tagNames ->
    marked?.let { PersonaRead(StoredPersona(it.row, links, tagNames), it.isDefault, it.showDefaultMark, all) }
  }
}

private class PersonaRead(
  val stored: StoredPersona?,
  val isDefault: Boolean,
  val showDefaultMark: Boolean,
  val all: List<LorebookItem>,
)
