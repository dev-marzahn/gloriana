package dev.marzahn.gloriana.ui.personas

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.assets.AssetFiles
import dev.marzahn.gloriana.logic.assets.AssetHash
import dev.marzahn.gloriana.logic.characters.PronounForm
import dev.marzahn.gloriana.logic.favourites.FavouriteKind
import dev.marzahn.gloriana.logic.favourites.FavouriteRepository
import dev.marzahn.gloriana.logic.favourites.FavouriteToggleResult
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.folders.FolderRepository
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.lorebook.AttachTarget
import dev.marzahn.gloriana.logic.lorebook.LorebookItem
import dev.marzahn.gloriana.logic.lorebook.LorebookRepository
import dev.marzahn.gloriana.logic.personas.Persona
import dev.marzahn.gloriana.logic.personas.PersonaFields
import dev.marzahn.gloriana.logic.personas.PersonaLookup
import dev.marzahn.gloriana.logic.personas.PersonaRepository
import dev.marzahn.gloriana.logic.tags.TagRepository
import dev.marzahn.gloriana.logic.tags.TagWithCount
import dev.marzahn.gloriana.logic.tags.tagsWithCounts
import dev.marzahn.gloriana.ui.components.PronounEdit
import dev.marzahn.gloriana.ui.folders.ItemFolderMover
import dev.marzahn.gloriana.ui.folders.PageFavouriteController
import dev.marzahn.gloriana.ui.itempages.newPageUntilSaved
import dev.marzahn.gloriana.ui.lorebooks.attach.AttachEdit
import dev.marzahn.gloriana.ui.lorebooks.attach.AttachedLorebooks
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.state.DraftEdit
import dev.marzahn.gloriana.ui.state.StoredReads
import dev.marzahn.gloriana.ui.state.StoredRow
import dev.marzahn.gloriana.ui.state.StoredValue
import dev.marzahn.gloriana.ui.state.WhileCollected
import dev.marzahn.gloriana.ui.state.defaultIdsOf
import dev.marzahn.gloriana.ui.state.markedDefaultWhen
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import kotlin.uuid.Uuid

sealed interface PersonaIntent {
  sealed interface OnPage : PersonaIntent

  sealed interface OnStored : OnPage

  sealed interface Edit : OnPage, DraftEdit<PersonaCopy> {
    fun answered(session: PersonaSession): PersonaSession = session
  }

  sealed interface FieldEdit : Edit {
    fun appliedTo(fields: PersonaFields): PersonaFields

    override fun applied(to: PersonaCopy) = to.copy(fields = appliedTo(to.fields))

    override fun replaces(earlier: DraftEdit<PersonaCopy>) = earlier::class == this::class
  }

  data class SetName(val text: String) : FieldEdit {
    override fun appliedTo(fields: PersonaFields) = fields.copy(name = text)

    override fun answered(session: PersonaSession) = session.copy(nameMissing = false)
  }

  data class SetDescription(val text: String) : FieldEdit {
    override fun appliedTo(fields: PersonaFields) = fields.copy(description = text)
  }

  data class SetLabel(val text: String) : FieldEdit {
    override fun appliedTo(fields: PersonaFields) = fields.copy(personaLabel = text)
  }

  data class SetNote(val text: String) : FieldEdit {
    override fun appliedTo(fields: PersonaFields) = fields.copy(personaNote = text)
  }

  data class SetPronoun(val form: PronounForm, val text: String) : FieldEdit {
    private val edit = PronounEdit(form, text)

    override fun appliedTo(fields: PersonaFields) = fields.copy(pronouns = edit.applied(fields.pronouns))

    override fun replaces(earlier: DraftEdit<PersonaCopy>) = earlier is SetPronoun && edit.replaces(earlier.edit)
  }

  data class SetAvatar(val avatar: AssetHash?) : FieldEdit {
    override fun appliedTo(fields: PersonaFields) = fields.copy(avatar = avatar)

    override fun answered(session: PersonaSession) =
      if (avatar != null) session.copy(avatarError = null) else session
  }

  data class PickAvatar(val file: PickedFile) : OnPage

  data class Lorebooks(val edit: AttachEdit) : Edit {
    override fun applied(to: PersonaCopy) = to.copy(lorebooks = edit.applied(to.lorebooks))
  }

  data class SetTags(val tags: List<String>) : Edit {
    override fun applied(to: PersonaCopy) = to.copy(tags = tags)
  }

  data object Save : OnPage

  data object MakeDefault : OnStored

  data object AskToDelete : OnStored

  data object CancelDelete : OnStored

  data object ConfirmDelete : OnStored

  data object Retry : PersonaIntent
}

sealed interface PersonaPageState {
  val isNew: Boolean get() = this is Shown && stored == null

  data object Loading : PersonaPageState

  data object CouldNotLoad : PersonaPageState

  data object Gone : PersonaPageState

  data object LorebooksNotLoaded : PersonaPageState

  data class Shown(
    val route: PersonaRoute,
    val stored: StoredPersona?,
    val session: PersonaSession,
    val isDefault: Boolean,
    val showDefaultMark: Boolean,
    val lorebooks: List<LorebookItem>,
    val avatarPath: String?,
  ) : PersonaPageState {
    val copy: PersonaCopy = session.currentCopy(stored)

    val fields: PersonaFields get() = copy.fields

    val attachments: AttachedLorebooks
      get() = AttachedLorebooks(lorebooks, copy.lorebooks, fields.name)

    val savedName: String get() = stored?.persona?.fields?.name.orEmpty()

    val shownName: String get() = fields.name.ifBlank { savedName }

    val losesEditsOnLeave: Boolean get() = session.losesEditsOnLeave

    val canSave: Boolean get() = session.canSave(route.edited)
  }
}

class PersonaViewModel(
  private val repository: PersonaRepository,
  private val lorebooks: LorebookRepository,
  private val lookup: PersonaLookup,
  private val sessions: PersonaSessions,
  private val commands: PersonaCommands,
  private val assets: AssetFiles,
  private val tags: TagRepository,
  private val favourites: FavouriteRepository,
  private val folderRepository: FolderRepository,
  private val messages: AppMessages,
) : ViewModel() {
  private val route = MutableStateFlow<PersonaRoute?>(null)
  private val reads = StoredReads.rows<PersonaRead>()
  private val lorebookLists = StoredReads.values<List<LorebookItem>>()
  private val nameFocus = Channel<Unit>(Channel.CONFLATED)

  val folders = ItemFolderMover(LibraryItemKind.Persona, folderRepository, messages, viewModelScope)
  private val pageFavourite = PageFavouriteController(FavouriteKind.Persona, favourites, messages, viewModelScope)
  val favouriteAnnouncement: StateFlow<String?> = pageFavourite.announcement

  val focusName: Flow<Unit> = nameFocus.receiveAsFlow()

  val knownTags: StateFlow<List<TagWithCount>> = tags.tagsWithCounts()
    .fallingBackTo(emptyList())
    .stateIn(viewModelScope, WhileCollected, emptyList())

  @OptIn(ExperimentalCoroutinesApi::class)
  val state: StateFlow<PersonaPageState> = route.filterNotNull()
    .flatMapLatest(::pageState)
    .stateIn(viewModelScope, WhileCollected, PersonaPageState.Loading)

  @OptIn(ExperimentalCoroutinesApi::class)
  val isFavourite: StateFlow<Boolean> = state
    .map { (it as? PersonaPageState.Shown)?.stored?.persona?.id }
    .distinctUntilChanged()
    .flatMapLatest { id ->
      if (id == null) flowOf(false) else favourites.isFavourite(FavouriteKind.Persona, id).fallingBackTo(false)
    }
    .stateIn(viewModelScope, WhileCollected, false)

  @OptIn(ExperimentalCoroutinesApi::class)
  val currentFolderId: StateFlow<Uuid?> = state
    .map { (it as? PersonaPageState.Shown)?.stored?.persona?.id }
    .distinctUntilChanged()
    .flatMapLatest { id ->
      if (id == null) flowOf(null) else folderRepository.folderOf(LibraryItemKind.Persona, id).fallingBackTo(null)
    }
    .stateIn(viewModelScope, WhileCollected, null)

  fun show(route: PersonaRoute) {
    this.route.value = route
  }

  fun toggleFavourite(id: Uuid, name: String) = pageFavourite.toggle(id, name)

  fun losesEditsOnLeave(): Boolean = (state.value as? PersonaPageState.Shown)?.losesEditsOnLeave == true

  fun on(intent: PersonaIntent) {
    when (intent) {
      PersonaIntent.Retry -> {
        reads.retry()
        lorebookLists.retry()
      }
      is PersonaIntent.OnPage -> (state.value as? PersonaPageState.Shown)?.let { onPage(it, intent) }
    }
  }

  private fun onPage(page: PersonaPageState.Shown, intent: PersonaIntent.OnPage) {
    val edited = page.route.edited
    when (intent) {
      is PersonaIntent.Edit -> sessions.edit(edited, page.stored?.copy, intent)
      is PersonaIntent.PickAvatar -> commands.pickAvatar(edited, page.stored?.copy, intent.file)
      PersonaIntent.Save -> commands.save(edited)?.let { nameFocus.trySend(Unit) }
      is PersonaIntent.OnStored -> page.stored?.let { onStored(page, it.persona, intent) }
    }
  }

  private fun onStored(page: PersonaPageState.Shown, stored: Persona, intent: PersonaIntent.OnStored) {
    when (intent) {
      PersonaIntent.MakeDefault -> if (!page.isDefault) commands.onStored.makeDefault(stored.id, stored.fields.name)
      PersonaIntent.AskToDelete -> if (!page.isDefault) commands.onStored.deletes.askToDelete(stored.id)
      PersonaIntent.CancelDelete -> commands.onStored.deletes.cancelDelete(stored.id)
      PersonaIntent.ConfirmDelete -> commands.onStored.deletes.confirmDelete(stored.id, stored.fields.name)
    }
  }

  private fun pageState(route: PersonaRoute): Flow<PersonaPageState> = when (route) {
    is PersonaRoute.New -> sessions.session(route.edited)
      .combine(lorebookLists.follow(route) { lorebooks.lorebooks() }, ::Pair)
      .newPageUntilSaved(
        savedAs = { (session) ->
          PersonaRoute.Saved(route.opening.id, folderName = route.folderName).takeIf { session.saved }
        },
        savedPage = ::pageState,
        newPage = { (session, all) -> newPage(route, session, all) },
      )
    is PersonaRoute.Saved -> combine(follow(route), sessions.session(route.edited)) { row, session ->
      when (row) {
        StoredValue.Loading -> PersonaPageState.Loading
        StoredValue.CouldNotLoad -> PersonaPageState.CouldNotLoad
        StoredRow.Gone -> PersonaPageState.Gone
        is StoredValue.Found -> row.value.let { read ->
          shown(route, read.stored, session, read.isDefault, read.showDefaultMark, read.all)
        }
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
    is StoredValue.Found -> shown(route, null, session, isDefault = false, showDefaultMark = false, all.value)
  }

  private fun shown(
    route: PersonaRoute,
    stored: StoredPersona?,
    session: PersonaSession,
    isDefault: Boolean,
    showDefaultMark: Boolean,
    lorebooks: List<LorebookItem>,
  ): PersonaPageState.Shown = PersonaPageState.Shown(
    route,
    stored,
    session,
    isDefault,
    showDefaultMark,
    lorebooks,
    session.currentCopy(stored).fields.avatar?.let(assets::pathOf),
  )

  private fun follow(route: PersonaRoute.Saved): Flow<StoredRow<PersonaRead>> =
    reads.follow(route) { personaRead(route) }
      .onEach { row -> if (row is StoredValue.Found) sessions.storedNow(route.edited, row.value.stored.copy) }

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
  val stored: StoredPersona,
  val isDefault: Boolean,
  val showDefaultMark: Boolean,
  val all: List<LorebookItem>,
)

data class StoredPersona(
  val persona: Persona,
  val links: Set<Uuid>,
  val tags: List<String> = emptyList(),
) {
  val copy: PersonaCopy get() = PersonaCopy(persona.fields, links, tags)
}
