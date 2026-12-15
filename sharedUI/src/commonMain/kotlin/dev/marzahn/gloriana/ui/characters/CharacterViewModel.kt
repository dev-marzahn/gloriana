package dev.marzahn.gloriana.ui.characters

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.assets.AssetFiles
import dev.marzahn.gloriana.logic.characters.Character
import dev.marzahn.gloriana.logic.characters.CharacterDeletes
import dev.marzahn.gloriana.logic.characters.CharacterDraft
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.characters.StoredKeptFields
import dev.marzahn.gloriana.logic.favourites.FavouriteKind
import dev.marzahn.gloriana.logic.favourites.FavouriteRepository
import dev.marzahn.gloriana.logic.favourites.FavouriteToggleResult
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.folders.FolderRepository
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.lorebook.CharacterLorebooks
import dev.marzahn.gloriana.logic.lorebook.LorebookItem
import dev.marzahn.gloriana.logic.lorebook.LorebookLinks
import dev.marzahn.gloriana.logic.lorebook.LorebookRepository
import dev.marzahn.gloriana.logic.tags.TagRepository
import dev.marzahn.gloriana.logic.tags.TagWithCount
import dev.marzahn.gloriana.logic.tags.tagsWithCounts
import dev.marzahn.gloriana.ui.files.ExportState
import dev.marzahn.gloriana.ui.folders.LibraryFolderController
import dev.marzahn.gloriana.ui.lorebooks.attach.AttachedLorebooks
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.favourite_added
import dev.marzahn.gloriana.ui.resources.favourite_failed
import dev.marzahn.gloriana.ui.resources.favourite_removed
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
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

    val losesEditsOnLeave: Boolean get() = session.losesEditsOnLeave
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
  private val messages: AppMessages,
  deletes: CharacterDeletes,
  tags: TagRepository,
  private val favourites: FavouriteRepository,
  folderRepository: FolderRepository,
) : ViewModel() {
  private val edited = MutableStateFlow<EditedCharacter?>(null)
  private val focusRequests = Channel<FocusTarget>(Channel.CONFLATED)
  private val favouriteAnnouncementState = MutableStateFlow<String?>(null)

  val deletion = CharacterDeletion(deletes, messages, viewModelScope)
  val folders = LibraryFolderController(LibraryItemKind.Character, folderRepository, messages, viewModelScope)
  val favouriteAnnouncement: StateFlow<String?> = favouriteAnnouncementState.asStateFlow()

  private val pages = CharacterPageStates(repository, lorebooks, links, exports, assets, sessions, deletion)

  val focus: Flow<FocusTarget> = focusRequests.receiveAsFlow()

  val knownTags: StateFlow<List<TagWithCount>> = tags.tagsWithCounts()
    .catch { emit(emptyList()) }
    .stateIn(viewModelScope, WhileCollected, emptyList())

  @OptIn(ExperimentalCoroutinesApi::class)
  val isFavourite: StateFlow<Boolean> = edited
    .flatMapLatest { current ->
      val id = (current as? EditedCharacter.Stored)?.id
      if (id == null) flowOf(false) else favourites.isFavourite(FavouriteKind.Character, id).catch { emit(false) }
    }
    .stateIn(viewModelScope, WhileCollected, false)

  @OptIn(ExperimentalCoroutinesApi::class)
  val currentFolderId: StateFlow<Uuid?> = edited
    .flatMapLatest { current ->
      val id = (current as? EditedCharacter.Stored)?.id
      if (id == null) flowOf(null) else folderRepository.folderOf(LibraryItemKind.Character, id).catch { emit(null) }
    }
    .stateIn(viewModelScope, WhileCollected, null)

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

  fun addGreeting(list: GreetingList): Int? {
    val page = state.value as? CharacterPageState.Shown ?: return null
    val key = page.copy.newGreetingKey
    edit(CharacterEdit.AddGreeting(list, key))
    return key
  }

  fun save() {
    val page = state.value as? CharacterPageState.Shown ?: return
    when (editing.save(page.edited, page.partial)) {
      CharacterSaveRefusal.NoName -> focusRequests.trySend(FocusTarget.Name)
      CharacterSaveRefusal.BadDepth -> focusRequests.trySend(FocusTarget.Depth)
      null -> Unit
    }
  }

  fun pickAvatar(file: PickedFile) {
    val page = state.value as? CharacterPageState.Shown ?: return
    editing.pickAvatar(page.edited, page.stored?.storedCopy, file)
  }

  fun toggleFavourite(id: Uuid, name: String) {
    viewModelScope.launch {
      val result = failingAs(null) { favourites.toggle(FavouriteKind.Character, id) }
      when (result) {
        is FavouriteToggleResult.Updated -> {
          favouriteAnnouncementState.value = getString(
            if (result.favourite) Res.string.favourite_added else Res.string.favourite_removed,
          )
        }
        FavouriteToggleResult.Gone, null -> messages.show(AppMessage(getString(Res.string.favourite_failed, name)))
      }
    }
  }

  fun losesEditsOnLeave(edited: EditedCharacter): Boolean = sessions.current(edited).losesEditsOnLeave

  fun discard(edited: EditedCharacter) = sessions.discard(edited)

  fun closed(edited: EditedCharacter) = sessions.closed(edited)
}
