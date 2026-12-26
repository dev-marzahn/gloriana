package dev.marzahn.gloriana.ui.chats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.characters.Character
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.characters.StoredCharacter
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.Greeting
import dev.marzahn.gloriana.logic.chat.NewChat
import dev.marzahn.gloriana.logic.chat.NewChatDefaults
import dev.marzahn.gloriana.logic.chat.StartChatResult
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.start_chat_character_deleted
import dev.marzahn.gloriana.ui.resources.start_chat_character_unreadable
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import kotlin.uuid.Uuid

data class StartPicks(val ids: Picks, val greeting: Greeting = Greeting.First) {
  fun with(kind: PickerKind, id: Uuid?): StartPicks = copy(ids = ids.with(kind, id))
}

sealed interface StartNote {
  data class PickedGone(val kind: PickerKind, val name: String, val defaultPicked: Boolean) : StartNote

  data object StorageFull : StartNote

  data object Failed : StartNote
}

class StartCharacter(val id: Uuid, val name: String, val greetings: List<String>) {
  val greetingCase: GreetingCase = greetingCaseOf(greetings)
}

sealed interface StartChatState {
  data object Loading : StartChatState

  data class Ready(
    val character: StartCharacter,
    val lists: ChoiceLists,
    val picks: StartPicks,
    val starting: Boolean,
    val note: StartNote?,
    val knownNames: Map<Uuid, String>,
  ) : StartChatState {
    val canStart: Boolean get() = !starting && picks.ids.personaId != null && picks.ids.presetId != null
  }
}

private class Opening(val characterId: Uuid)

private data class Progress(val starting: Boolean = false, val note: StartNote? = null)

sealed interface StartOutcome {
  data class Started(val chatId: Uuid) : StartOutcome

  data object Closed : StartOutcome
}

class StartChatViewModel(
  private val chats: ChatRepository,
  private val characters: CharacterRepository,
  private val choices: ChatChoices,
  private val messages: AppMessages,
) : ViewModel() {
  private val current = MutableStateFlow<Opening?>(null)
  private val picks = MutableStateFlow<StartPicks?>(null)
  private val progress = MutableStateFlow(Progress())
  private val outcomes = MutableSharedFlow<StartOutcome>(extraBufferCapacity = 1)

  val outcome: SharedFlow<StartOutcome> = outcomes.asSharedFlow()

  @OptIn(ExperimentalCoroutinesApi::class)
  val state: StateFlow<StartChatState> = current
    .flatMapLatest { opening ->
      if (opening == null) {
        flowOf(StartChatState.Loading)
      } else {
        combine(characterOf(opening), knownChoices(), picks, progress, ::stateOf)
      }
    }
    .stateIn(viewModelScope, WhileCollected, StartChatState.Loading)

  fun open(id: Uuid) {
    if (current.value?.characterId == id) return
    picks.value = null
    progress.value = Progress()
    current.value = Opening(id)
    viewModelScope.launch { picks.value = chats.newChatDefaults().toPicks() }
  }

  fun pick(kind: PickerKind, id: Uuid) {
    picks.update { it?.with(kind, id) }
    progress.update { it.copy(note = null) }
  }

  fun pickGreeting(greeting: Greeting) {
    picks.update { it?.copy(greeting = greeting) }
  }

  fun start() {
    val opening = current.value
    val shown = state.value as? StartChatState.Ready
    val ready = picks.value?.let { shown?.copy(picks = it) } ?: return
    val chat = ready.picks.toNewChat(ready.character.id)
    if (opening == null || chat == null || progress.value.starting) return
    progress.value = Progress(starting = true)
    viewModelScope.launch { handle(chats.start(chat), ready, opening) }
  }

  private suspend fun handle(result: StartChatResult, ready: StartChatState.Ready, opening: Opening) {
    when (result) {
      is StartChatResult.Started -> {
        current.compareAndSet(opening, null)
        outcomes.emit(StartOutcome.Started(result.chatId))
      }
      StartChatResult.CharacterGone ->
        close(opening, Closing(Res.string.start_chat_character_deleted, ready.character.name))
      StartChatResult.CharacterUnreadable ->
        close(opening, Closing(Res.string.start_chat_character_unreadable, ready.character.name))
      StartChatResult.GreetingGone -> {
        picks.update { it?.copy(greeting = Greeting.First) }
        progress.value = Progress()
      }
      StartChatResult.PersonaGone -> pickedGone(ready, PickerKind.Persona)
      StartChatResult.PresetGone -> pickedGone(ready, PickerKind.Preset)
      StartChatResult.ConnectionGone -> pickedGone(ready, PickerKind.Connection)
      StartChatResult.StorageFull -> progress.value = Progress(note = StartNote.StorageFull)
      StartChatResult.Failed -> progress.value = Progress(note = StartNote.Failed)
    }
  }

  private suspend fun pickedGone(ready: StartChatState.Ready, kind: PickerKind) {
    val gone = ready.picks.ids[kind]?.let(ready.knownNames::get).orEmpty()
    val defaultId = defaultIdOf(kind)
    picks.update { it?.with(kind, defaultId) }
    progress.value = Progress(note = StartNote.PickedGone(kind, gone, defaultPicked = defaultId != null))
  }

  private suspend fun defaultIdOf(kind: PickerKind): Uuid? = chats.newChatDefaults().toPicks().ids[kind]

  private fun close(opening: Opening, closing: Closing) {
    if (!current.compareAndSet(opening, null)) return
    viewModelScope.launch {
      messages.show(AppMessage(getString(closing.message, closing.name)))
      outcomes.emit(StartOutcome.Closed)
    }
  }

  private fun knownChoices(): Flow<KnownChoices> =
    choices.lists.runningFold(KnownChoices.None) { known, lists -> known.after(lists) }.drop(1)

  private fun characterOf(opening: Opening): Flow<StartCharacter?> = characters.storedCharacter(opening.characterId)
    .runningFold(CharacterStep(null, null)) { step, now -> CharacterStep(step.now, now) }
    .drop(1)
    .onEach { step -> step.closing?.let { close(opening, it) } }
    .map { (it.now as? StoredCharacter.Readable)?.character?.toStart() }

  private fun stateOf(
    character: StartCharacter?,
    choices: KnownChoices,
    picks: StartPicks?,
    progress: Progress,
  ): StartChatState {
    if (character == null || picks == null) return StartChatState.Loading
    return StartChatState.Ready(character, choices.lists, picks, progress.starting, progress.note, choices.names)
  }
}

private class KnownChoices(val lists: ChoiceLists, val names: Map<Uuid, String>) {
  fun after(now: ChoiceLists) =
    KnownChoices(now, names + PickerKind.entries.flatMap(now::of).associate { it.id to it.name })

  companion object {
    val None = KnownChoices(ChoiceLists(emptyList(), emptyList(), emptyList()), emptyMap())
  }
}

private class Closing(val message: StringResource, val name: String)

private class CharacterStep(val before: StoredCharacter?, val now: StoredCharacter?) {
  val closing: Closing?
    get() = when (now) {
      is StoredCharacter.Readable -> null
      is StoredCharacter.Unreadable -> Closing(Res.string.start_chat_character_unreadable, now.name)
      null -> before?.let { Closing(Res.string.start_chat_character_deleted, it.name) }
    }
}

private fun Character.toStart() = StartCharacter(id, fields.name, chatGreetings())

private fun StartPicks.toNewChat(characterId: Uuid): NewChat? {
  val personaId = ids.personaId
  val presetId = ids.presetId
  if (personaId == null || presetId == null) return null
  return NewChat(characterId, personaId, presetId, ids.connectionId, greeting)
}

private fun NewChatDefaults.toPicks() = StartPicks(Picks(personaId, presetId, connectionId))
