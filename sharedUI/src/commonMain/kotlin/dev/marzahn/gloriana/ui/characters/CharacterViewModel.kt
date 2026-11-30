package dev.marzahn.gloriana.ui.characters

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.assets.AssetFiles
import dev.marzahn.gloriana.logic.characters.CardFormat
import dev.marzahn.gloriana.logic.characters.Character
import dev.marzahn.gloriana.logic.characters.CharacterDeletes
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.characters.PronounForm
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.characters.StoredCharacter
import dev.marzahn.gloriana.ui.components.PronounEdit
import dev.marzahn.gloriana.ui.files.ExportState
import dev.marzahn.gloriana.ui.files.SaveTarget
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlin.uuid.Uuid

sealed interface CharacterPageState {
  data object Loading : CharacterPageState

  data object Gone : CharacterPageState

  sealed interface Deletable : CharacterPageState {
    val subject: DeleteSubject
    val delete: DeleteState
  }

  data class CouldNotLoad(val id: Uuid, override val delete: DeleteState) : Deletable {
    override val subject: DeleteSubject get() = DeleteSubject.Unread(id)
  }

  data class Shown(
    val character: Character,
    val avatarPath: String?,
    val export: ExportState?,
    override val delete: DeleteState,
    val pronouns: PronounSession = PronounSession(),
  ) : Deletable {
    override val subject: DeleteSubject get() = DeleteSubject.Read(character)
    val shownPronouns: Pronouns get() = pronouns.shown(character.pronouns)
  }
}

sealed interface PronounIntent {
  data class Set(val form: PronounForm, val text: String) : PronounIntent

  data object Save : PronounIntent

  data class Discard(val id: Uuid) : PronounIntent

  data class PageClosed(val id: Uuid) : PronounIntent
}

private data class PageInputs(val id: Uuid, val attempt: Int)

class CharacterViewModel(
  private val repository: CharacterRepository,
  private val exports: CharacterExports,
  private val assets: AssetFiles,
  private val pronouns: CharacterPronouns,
  messages: AppMessages,
  deletes: CharacterDeletes,
) : ViewModel() {
  private val inputs = MutableStateFlow<PageInputs?>(null)

  val deletion = CharacterDeletion(deletes, messages, viewModelScope)

  @OptIn(ExperimentalCoroutinesApi::class)
  val state: StateFlow<CharacterPageState> = inputs.filterNotNull()
    .flatMapLatest { (id) ->
      combine(
        characterOf(id),
        exports.runs.state(id),
        deletion.state,
        pronouns.session(id),
      ) { stored, export, delete, session -> pageState(id, stored, export, delete, session) }
    }
    .stateIn(viewModelScope, WhileCollected, CharacterPageState.Loading)

  val closeRequests: Flow<Unit> = deletion.done

  fun show(id: Uuid) {
    if (inputs.value?.id != id) inputs.value = PageInputs(id, attempt = 0)
  }

  fun retry() {
    inputs.update { it?.copy(attempt = it.attempt + 1) }
  }

  fun reloadUnreadPage() {
    deletion.forgetFailure()
    retry()
  }

  fun export(format: CardFormat, target: SaveTarget) {
    inputs.value?.let { exports.start(it.id, format, target) }
  }

  fun dismissExportNote() {
    inputs.value?.let { exports.runs.dismiss(it.id) }
  }

  fun pageShown(id: Uuid) = exports.runs.pageShown(id)

  fun pageHidden(id: Uuid) = exports.runs.pageHidden(id)

  fun on(intent: PronounIntent) {
    val shown = (state.value as? CharacterPageState.Shown)?.character
    when (intent) {
      is PronounIntent.Set -> shown?.let { pronouns.edit(it.id, it.pronouns, PronounEdit(intent.form, intent.text)) }
      PronounIntent.Save -> shown?.let { pronouns.save(it.id, it.fields.name) }
      is PronounIntent.Discard -> pronouns.discard(intent.id)
      is PronounIntent.PageClosed -> pronouns.closed(intent.id)
    }
  }

  fun losesPronounEditsOnLeave(id: Uuid): Boolean = pronouns.current(id).losesEditsOnLeave

  private fun characterOf(id: Uuid): Flow<Result<StoredCharacter?>> =
    repository.storedCharacter(id)
      .map { Result.success(it) }
      .catch { emit(Result.failure(it)) }

  private fun pageState(
    id: Uuid,
    character: Result<StoredCharacter?>,
    export: ExportState?,
    delete: DeleteState,
    pronounSession: PronounSession,
  ): CharacterPageState = character.fold(
    onSuccess = { stored ->
      when (stored) {
        null -> CharacterPageState.Gone
        is StoredCharacter.Unreadable -> CharacterPageState.CouldNotLoad(id, delete)
        is StoredCharacter.Readable -> stored.character.let {
          CharacterPageState.Shown(it, it.avatar?.let(assets::pathOf), export, delete, pronounSession)
        }
      }
    },
    onFailure = { CharacterPageState.CouldNotLoad(id, delete) },
  )
}
