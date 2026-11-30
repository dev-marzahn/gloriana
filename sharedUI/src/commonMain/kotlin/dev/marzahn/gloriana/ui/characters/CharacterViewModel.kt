package dev.marzahn.gloriana.ui.characters

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.assets.AssetFiles
import dev.marzahn.gloriana.logic.characters.Character
import dev.marzahn.gloriana.logic.characters.CharacterDeletes
import dev.marzahn.gloriana.logic.characters.CharacterDraft
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.characters.StoredKeptFields
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.ui.files.ExportState
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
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
  val export: ExportState?,
  override val delete: DeleteState,
) : Deletable {
  override val subject: DeleteSubject get() = DeleteSubject.Read(character)

  val partial: Boolean get() = character.keptFields == StoredKeptFields.Unreadable
}

sealed interface CharacterPageState {
  data object Loading : CharacterPageState

  data object Gone : CharacterPageState

  data class CouldNotLoad(val id: Uuid, override val delete: DeleteState) : CharacterPageState, Deletable {
    override val subject: DeleteSubject get() = DeleteSubject.Unread(id)
  }

  data class Shown(
    val edited: EditedCharacter,
    val stored: StoredPage?,
    val session: CharacterSession,
    val copy: CharacterCopy,
    val avatarPath: String?,
  ) : CharacterPageState {
    val partial: Boolean get() = stored?.partial == true

    val canSave: Boolean get() = session.canSave(edited, partial)

    val hasChanges: Boolean get() = session.unsaved?.hasChanges == true

    val losesEditsOnLeave: Boolean get() = session.losesEditsOnLeave
  }
}

enum class FocusTarget { Name, Depth }

internal fun copyOf(character: Character): CharacterCopy = CharacterCopy.of(CharacterDraft.of(character))

class CharacterViewModel(
  repository: CharacterRepository,
  exports: CharacterExports,
  assets: AssetFiles,
  private val sessions: CharacterSessions,
  private val editing: CharacterEditing,
  messages: AppMessages,
  deletes: CharacterDeletes,
) : ViewModel() {
  private val edited = MutableStateFlow<EditedCharacter?>(null)
  private val focusRequests = Channel<FocusTarget>(Channel.CONFLATED)

  val deletion = CharacterDeletion(deletes, messages, viewModelScope)

  private val pages = CharacterPageStates(repository, exports, assets, sessions, deletion)

  val focus: Flow<FocusTarget> = focusRequests.receiveAsFlow()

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
    sessions.edit(page.edited, page.stored?.character?.let(::copyOf), edit)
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
    editing.pickAvatar(page.edited, page.stored?.character?.let(::copyOf), file)
  }

  fun losesEditsOnLeave(edited: EditedCharacter): Boolean = sessions.current(edited).losesEditsOnLeave

  fun discard(edited: EditedCharacter) = sessions.discard(edited)

  fun closed(edited: EditedCharacter) = sessions.closed(edited)
}
