package dev.marzahn.gloriana.ui.setup

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.assets.AssetFiles
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.characters.Character
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.ui.characters.CharacterImports
import dev.marzahn.gloriana.ui.connections.hostOf
import dev.marzahn.gloriana.ui.personas.DefaultPersonaName
import dev.marzahn.gloriana.ui.state.StoredReads
import dev.marzahn.gloriana.ui.state.StoredValue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

private data class SetupProgress(
  val step: SetupStep = SetupStep.Welcome,
  val name: NameEntry = NameEntry(),
  val picked: Uuid? = null,
)

private data class Loaded(val library: SetupLibrary, val resumed: Boolean)

private const val SAVED_STEP = "step"

class SetupViewModel(
  private val firstSetup: FirstSetup,
  private val imports: CharacterImports,
  private val personaName: DefaultPersonaName,
  connections: ConnectionRepository,
  characters: CharacterRepository,
  assets: AssetFiles,
  saved: SavedStateHandle,
) : ViewModel() {
  private val progress = MutableStateFlow(SetupProgress(step = saved.setupStep()))

  private val reads = StoredReads.values<SetupLibrary>()

  private val reading: StateFlow<StoredValue<Loaded>> = reads
    .follow(Unit) { setupLibrary(connections, characters, assets, personaName.current) }
    .runningFold<StoredValue<SetupLibrary>, StoredValue<Loaded>>(StoredValue.Loading) { before, read ->
      read.loadedAfter(before)
    }
    .stateIn(viewModelScope, SharingStarted.Eagerly, StoredValue.Loading)

  private val loaded: Loaded? get() = (reading.value as? StoredValue.Found)?.value

  val state: StateFlow<SetupState> = combine(progress, reading, imports.state) { progress, reading, imports ->
    when (reading) {
      StoredValue.Loading -> SetupState.Loading
      StoredValue.CouldNotLoad -> SetupState.CouldNotLoad
      is StoredValue.Found -> SetupState.Shown(
        progress.step,
        reading.value.library,
        imports,
        reading.value.resumed,
        progress.name,
        progress.picked,
      )
    }
  }.stateIn(viewModelScope, SharingStarted.Eagerly, SetupState.Loading)

  init {
    viewModelScope.launch {
      progress.map { it.step }.distinctUntilChanged().collect { saved[SAVED_STEP] = it.name }
    }
    viewModelScope.launch {
      var before: SetupLibrary? = null
      reading.filterIsInstance<StoredValue.Found<Loaded>>().collect { found ->
        before?.let { finishedBetween(it, found.value.library) }
        before = found.value.library
      }
    }
  }

  suspend fun holdImportsHere(): Nothing = imports.openPagesWhileShown { }

  fun on(intent: SetupIntent) {
    when (intent) {
      SetupIntent.Start -> start()
      SetupIntent.Next, SetupIntent.SkipStep -> moveTo { it.next() }
      SetupIntent.SaveName -> saveName()
      SetupIntent.Back -> moveTo { it.previous() }
      SetupIntent.BackToCharacters -> moveTo { SetupStep.Character }
      SetupIntent.Retry -> reads.retry()
      is SetupIntent.Pick -> progress.update { it.copy(picked = intent.id) }
      is SetupIntent.TypeName -> progress.update { it.copy(name = it.name.copy(typed = intent.name, problem = null)) }
    }
  }

  fun import(files: List<PickedFile>) = imports.start(files)

  fun answer(answer: AlreadyInLibraryAnswer) = imports.answer(answer)

  fun dismissNote() = imports.dismissNote()

  fun end() = firstSetup.end()

  private fun start() {
    val loaded = loaded ?: return
    moveTo { if (loaded.resumed) loaded.library.firstStepNotDone else SetupStep.Connection }
  }

  private fun finishedBetween(before: SetupLibrary, now: SetupLibrary) {
    if (before.connection == null && now.connection != null) finished(SetupStep.Connection)
    if (before.characters.isEmpty() && now.characters.isNotEmpty()) finished(SetupStep.Character)
  }

  private fun finished(step: SetupStep) = progress.update { if (it.step == step) it.copy(step = step.next()) else it }

  private fun moveTo(step: (SetupStep) -> SetupStep) = progress.update {
    if (it.name.saving) it else it.copy(step = step(it.step), name = NameEntry())
  }

  private fun saveName() {
    val entry = progress.value.name
    if (entry.saving) return
    val typed = entry.typed ?: loaded?.library?.personaName.orEmpty()
    progress.update { it.copy(name = entry.copy(saving = true, problem = null)) }
    viewModelScope.launch {
      val problem = personaName.rename(typed)
      progress.update { it.copy(name = it.name.copy(saving = false, problem = problem)) }
      if (problem == null) moveTo { it.next() }
    }
  }
}

private fun SavedStateHandle.setupStep(): SetupStep =
  SetupStep.entries.firstOrNull { it.name == get<String>(SAVED_STEP) } ?: SetupStep.Welcome

private fun StoredValue<SetupLibrary>.loadedAfter(before: StoredValue<Loaded>): StoredValue<Loaded> = when (this) {
  StoredValue.Loading -> StoredValue.Loading
  StoredValue.CouldNotLoad -> StoredValue.CouldNotLoad
  is StoredValue.Found -> {
    val resumed = (before as? StoredValue.Found)?.value?.resumed ?: value.anythingDone
    StoredValue.Found(Loaded(value, resumed))
  }
}

private fun setupLibrary(
  connections: ConnectionRepository,
  characters: CharacterRepository,
  assets: AssetFiles,
  personaName: Flow<String?>,
): Flow<SetupLibrary> =
  combine(defaultConnection(connections), setupCharacters(characters, assets), personaName, ::SetupLibrary)

private fun defaultConnection(repository: ConnectionRepository): Flow<SetupConnection?> =
  combine(repository.connections(), repository.defaultConnection()) { connections, defaultId ->
    connections.firstOrNull { it.id == defaultId }?.toSetup()
  }

private fun Connection.toSetup() = SetupConnection(fields.name, fields.model, hostOf(fields.baseUrl))

@OptIn(ExperimentalCoroutinesApi::class)
private fun setupCharacters(repository: CharacterRepository, assets: AssetFiles): Flow<List<SetupCharacter>> =
  repository.characters().flatMapLatest { summaries ->
    if (summaries.isEmpty()) {
      flowOf(emptyList())
    } else {
      combine(summaries.map { repository.character(it.id) }) { found ->
        found.filterNotNull().map { it.toSetup(assets) }
      }
    }
  }

private fun Character.toSetup(assets: AssetFiles) = SetupCharacter(
  id = id,
  name = fields.name,
  avatarPath = avatar?.let(assets::pathOf),
  creator = fields.creator,
  version = fields.characterVersion,
)
