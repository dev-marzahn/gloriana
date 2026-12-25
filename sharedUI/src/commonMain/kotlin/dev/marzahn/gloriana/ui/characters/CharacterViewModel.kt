package dev.marzahn.gloriana.ui.characters

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.assets.AssetFiles
import dev.marzahn.gloriana.logic.characters.Character
import dev.marzahn.gloriana.logic.characters.CharacterDeletes
import dev.marzahn.gloriana.logic.characters.CharacterDraft
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.characters.StoredKeptFields
import dev.marzahn.gloriana.logic.favourites.FavouriteKind
import dev.marzahn.gloriana.logic.favourites.FavouriteRepository
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.folders.FolderRepository
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.lorebook.CharacterLorebooks
import dev.marzahn.gloriana.logic.lorebook.LorebookItem
import dev.marzahn.gloriana.logic.lorebook.LorebookLinks
import dev.marzahn.gloriana.logic.lorebook.LorebookRepository
import dev.marzahn.gloriana.logic.tags.TagRepository
import dev.marzahn.gloriana.ui.components.KnownTags
import dev.marzahn.gloriana.ui.components.formatTagsText
import dev.marzahn.gloriana.ui.components.knownTagsIn
import dev.marzahn.gloriana.ui.components.parseTagsText
import dev.marzahn.gloriana.ui.files.ExportState
import dev.marzahn.gloriana.ui.folders.ItemFolderMover
import dev.marzahn.gloriana.ui.folders.PageFavouriteController
import dev.marzahn.gloriana.ui.lorebooks.attach.AttachedLorebooks
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.navigation.LibraryPageFrom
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
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlin.uuid.Uuid

interface Deletable {
  val subject: DeleteSubject
  val delete: DeleteState
}

data class StoredPage(
  val character: Character,
  val links: CharacterLorebooks,
  val export: ExportState?,
  override val delete: DeleteState,
) : Deletable {
  override val subject: DeleteSubject get() = DeleteSubject.Read(character)

  val storedCopy: CharacterCopy get() = copyOf(character, links)

  val partial: Boolean get() = character.keptFields == StoredKeptFields.Unreadable
}

sealed interface CharacterPageState {
  val isNew: Boolean get() = this is Shown && stored == null

  data object Loading : CharacterPageState

  data object Gone : CharacterPageState

  data object LorebooksNotLoaded : CharacterPageState

  data class CouldNotLoad(val id: Uuid, override val delete: DeleteState) : CharacterPageState, Deletable {
    override val subject: DeleteSubject get() = DeleteSubject.Unread(id)
  }

  data class Shown(
    val edited: EditedCharacter,
    val stored: StoredPage?,
    val session: CharacterSession,
    val copy: CharacterCopy,
    val avatarPath: String?,
    val lorebooks: List<LorebookItem>,
  ) : CharacterPageState {
    val partial: Boolean get() = stored?.partial == true

    val attachments: AttachedLorebooks
      get() = AttachedLorebooks(lorebooks, copy.lorebooks.attached, copy.name, copy.lorebooks.card.broughtByFile)

    val canSave: Boolean get() = session.canSave(edited, partial)

    val hasChanges: Boolean get() = session.unsaved?.hasChanges == true
  }
}

enum class FocusTarget { Name, Depth }

internal fun copyOf(character: Character, links: CharacterLorebooks): CharacterCopy =
  CharacterCopy.of(CharacterDraft.of(character), links)

class CharacterViewModel(
  repository: CharacterRepository,
  lorebooks: LorebookRepository,
  links: LorebookLinks,
  exports: CharacterExports,
  assets: AssetFiles,
  private val sessions: CharacterSessions,
  private val editing: CharacterEditing,
  messages: AppMessages,
  deletes: CharacterDeletes,
  tags: TagRepository,
  favourites: FavouriteRepository,
  folderRepository: FolderRepository,
) : ViewModel() {
  private val edited = MutableStateFlow<EditedCharacter?>(null)
  private val focusRequests = Channel<FocusTarget>(Channel.CONFLATED)

  val deletion = CharacterDeletion(deletes, messages, viewModelScope)

  private val storedCharacter: Flow<Uuid?> = edited.map { (it as? EditedCharacter.Stored)?.id }

  private val pageFavourite =
    PageFavouriteController(FavouriteKind.Character, storedCharacter, favourites, messages, viewModelScope)
  val isFavourite: StateFlow<Boolean> = pageFavourite.isFavourite
  val favouriteAnnouncement: StateFlow<String?> = pageFavourite.announcement

  val folders = ItemFolderMover(LibraryItemKind.Character, folderRepository, messages, viewModelScope)
  val currentFolderId: StateFlow<Uuid?> = folders.currentFolderOf(storedCharacter)

  private val pages = CharacterPageStates(repository, lorebooks, links, exports, assets, sessions, deletion)

  val focus: Flow<FocusTarget> = focusRequests.receiveAsFlow()

  val knownTags: StateFlow<KnownTags> = tags.knownTagsIn(viewModelScope)

  @OptIn(ExperimentalCoroutinesApi::class)
  val state: StateFlow<CharacterPageState> = edited.filterNotNull()
    .flatMapLatest(pages::of)
    .stateIn(viewModelScope, WhileCollected, CharacterPageState.Loading)

  val closeRequests: Flow<Unit> = deletion.done.onEach { edited.value?.let(sessions::discard) }

  fun show(edited: EditedCharacter) {
    this.edited.value = edited
  }

  fun retry() = pages.retry()

  fun reloadUnreadPage() {
    deletion.forgetFailure()
    retry()
  }

  fun edit(edit: CharacterEdit) {
    val page = state.value as? CharacterPageState.Shown ?: return
    sessions.edit(page.edited, page.stored?.storedCopy, edit)
  }

  fun changeTags(change: ListChange<String>) {
    val page = state.value as? CharacterPageState.Shown ?: return
    val copy = sessions.current(page.edited).currentCopy(page.stored?.storedCopy)
    parseTagsText(copy.tagsText).changedBy(change)?.let { edit(CharacterEdit.SetTags(formatTagsText(it))) }
  }

  fun addGreeting(list: GreetingList): Int? {
    val page = state.value as? CharacterPageState.Shown ?: return null
    val key = sessions.current(page.edited).currentCopy(page.stored?.storedCopy).newGreetingKey
    edit(CharacterEdit.AddGreeting(list, key))
    return key
  }

  fun save(from: LibraryPageFrom) {
    val page = state.value as? CharacterPageState.Shown ?: return
    when (editing.save(page.edited, page.partial, from)) {
      CharacterSaveRefusal.NoName -> focusRequests.trySend(FocusTarget.Name)
      CharacterSaveRefusal.BadDepth -> focusRequests.trySend(FocusTarget.Depth)
      null -> Unit
    }
  }

  fun pickAvatar(file: PickedFile) {
    val page = state.value as? CharacterPageState.Shown ?: return
    editing.pickAvatar(page.edited, page.stored?.storedCopy, file)
  }

  fun toggleFavourite() {
    val character = (state.value as? CharacterPageState.Shown)?.stored?.character ?: return
    pageFavourite.toggle(character.id, character.fields.name)
  }
}
