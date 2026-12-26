package dev.marzahn.gloriana.ui.personas

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.assets.AssetHash
import dev.marzahn.gloriana.logic.characters.PronounForm
import dev.marzahn.gloriana.logic.favourites.FavouriteKind
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.lorebook.LorebookItem
import dev.marzahn.gloriana.logic.personas.Persona
import dev.marzahn.gloriana.logic.personas.PersonaFields
import dev.marzahn.gloriana.ui.components.KnownTags
import dev.marzahn.gloriana.ui.folders.LibraryOrganiser
import dev.marzahn.gloriana.ui.lorebooks.attach.AttachEdit
import dev.marzahn.gloriana.ui.lorebooks.attach.AttachedLorebooks
import dev.marzahn.gloriana.ui.state.DraftEdit
import dev.marzahn.gloriana.ui.state.ListChange
import dev.marzahn.gloriana.ui.state.WhileCollected
import dev.marzahn.gloriana.ui.state.changedBy
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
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
    override fun replaces(earlier: DraftEdit<PersonaCopy>) = earlier is SetPronoun && earlier.form == form

    override fun appliedTo(fields: PersonaFields) = fields.copy(pronouns = form.setIn(fields.pronouns, text))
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

  class ChangeTags(val change: ListChange<String>) : OnPage

  data object Save : OnPage

  data object MakeDefault : OnStored

  data object AskToDelete : OnStored

  data object CancelDelete : OnStored

  data object ConfirmDelete : OnStored

  data object ToggleFavourite : OnStored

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

    val canSave: Boolean get() = session.canSave(route.edited)
  }
}

class PersonaViewModel(
  private val pages: PersonaPageStates,
  private val sessions: PersonaSessions,
  private val commands: PersonaCommands,
  organiser: LibraryOrganiser,
) : ViewModel() {
  private val route = MutableStateFlow<PersonaRoute?>(null)
  private val nameFocus = Channel<Unit>(Channel.CONFLATED)

  val focusName: Flow<Unit> = nameFocus.receiveAsFlow()

  val knownTags: StateFlow<KnownTags> = organiser.knownTags(viewModelScope)

  @OptIn(ExperimentalCoroutinesApi::class)
  val state: StateFlow<PersonaPageState> = route.filterNotNull()
    .flatMapLatest(pages::of)
    .stateIn(viewModelScope, WhileCollected, PersonaPageState.Loading)

  private val storedPersona: Flow<Uuid?> = state.map { (it as? PersonaPageState.Shown)?.stored?.persona?.id }

  private val pageFavourite = organiser.pageFavourite(FavouriteKind.Persona, storedPersona, viewModelScope)
  val isFavourite: StateFlow<Boolean> = pageFavourite.isFavourite
  val favouriteAnnouncement: StateFlow<String?> = pageFavourite.announcement

  val folders = organiser.itemMover(LibraryItemKind.Persona, viewModelScope)
  val currentFolderId: StateFlow<Uuid?> = folders.currentFolderOf(storedPersona)

  fun show(route: PersonaRoute) {
    this.route.value = route
  }

  fun on(intent: PersonaIntent) {
    when (intent) {
      PersonaIntent.Retry -> pages.retry()
      is PersonaIntent.OnPage -> (state.value as? PersonaPageState.Shown)?.let { onPage(it, intent) }
    }
  }

  private fun onPage(page: PersonaPageState.Shown, intent: PersonaIntent.OnPage) {
    val edited = page.route.edited
    when (intent) {
      is PersonaIntent.Edit -> sessions.edit(edited, page.stored?.copy, intent)
      is PersonaIntent.ChangeTags -> sessions.current(edited).currentCopy(page.stored).tags.changedBy(intent.change)
        ?.let { sessions.edit(edited, page.stored?.copy, PersonaIntent.SetTags(it)) }
      is PersonaIntent.PickAvatar -> commands.pickAvatar(edited, page.stored?.copy, intent.file)
      PersonaIntent.Save -> commands.save(edited)?.let { nameFocus.trySend(Unit) }
      is PersonaIntent.OnStored -> page.stored?.let { onStored(page, it.persona, intent) }
    }
  }

  private fun onStored(page: PersonaPageState.Shown, stored: Persona, intent: PersonaIntent.OnStored) {
    when (intent) {
      PersonaIntent.ToggleFavourite -> pageFavourite.toggle(stored.id, stored.fields.name)
      PersonaIntent.MakeDefault -> if (!page.isDefault) commands.onStored.makeDefault(stored.id, stored.fields.name)
      PersonaIntent.AskToDelete -> if (!page.isDefault) commands.onStored.deletes.askToDelete(stored.id)
      PersonaIntent.CancelDelete -> commands.onStored.deletes.cancelDelete(stored.id)
      PersonaIntent.ConfirmDelete -> commands.onStored.deletes.confirmDelete(stored.id, stored.fields.name)
    }
  }
}

data class StoredPersona(
  val persona: Persona,
  val links: Set<Uuid>,
  val tags: List<String> = emptyList(),
) {
  val copy: PersonaCopy get() = PersonaCopy(persona.fields, links, tags)
}
