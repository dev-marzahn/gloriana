package dev.marzahn.gloriana.ui.setup

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.assets.AssetFiles
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.characters.CharacterSummary
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionLookup
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.ui.characters.CharacterImports
import dev.marzahn.gloriana.ui.components.markedDefaultId
import dev.marzahn.gloriana.ui.connections.hostOf
import dev.marzahn.gloriana.ui.personas.DefaultPersonaName
import dev.marzahn.gloriana.ui.state.StoredReads
import dev.marzahn.gloriana.ui.state.StoredValue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterIsInstance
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

private val StayOnTheSetup: (Uuid) -> Unit = {}

private data class Loaded(val library: SetupLibrary, val resumed: Boolean)

private const val SAVED_STEP = "step"
private const val SAVED_TYPED_NAME = "typedName"
private const val SAVED_PICKED = "picked"

class SetupViewModel(
  private val firstSetup: FirstSetup,
  private val imports: CharacterImports,
  private val personaName: DefaultPersonaName,
  connections: ConnectionRepository,
  connectionLookup: ConnectionLookup,
  characters: CharacterRepository,
  assets: AssetFiles,
  saved: SavedStateHandle,
) : ViewModel() {
  private val progress = MutableStateFlow(saved.setupProgress())

  private val reads = StoredReads.values<SetupLibrary>()

  private val reading: StateFlow<StoredValue<Loaded>> = reads
    .follow(Unit) { setupLibrary(connections, connectionLookup, characters, assets, personaName.current) }
    .runningFold<StoredValue<SetupLibrary>, StoredValue<Loaded>>(StoredValue.Loading) { before, read ->
      read.loadedAfter(before)
    }
    .stateIn(viewModelScope, SharingStarted.Eagerly, StoredValue.Loading)

  private val loaded: Loaded? get() = (reading.value as? StoredValue.Found)?.value

  val state: StateFlow<SetupState> =
    combine(progress, reading, imports.state, imports.backgroundRefused) { progress, reading, imports, importRefused ->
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
          importRefused,
        )
      }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, SetupState.Loading)

  init {
    viewModelScope.launch {
      progress.collect { saved.keep(it) }
    }
    viewModelScope.launch {
      var before: SetupLibrary? = null
      reading.filterIsInstance<StoredValue.Found<Loaded>>().collect { found ->
        before?.let { finishedBetween(it, found.value.library) }
        before = found.value.library
      }
    }
  }

  suspend fun keepImportsOnTheSetup(): Nothing = imports.openPagesWhileShown(open = StayOnTheSetup)

  fun on(intent: SetupIntent) {
    when (intent) {
      SetupIntent.Start -> start()
      SetupIntent.Next, SetupIntent.SkipStep -> moveTo { it.next() }
      SetupIntent.SaveName -> saveName()
      SetupIntent.Back -> moveTo { state.value.stepBefore(it) }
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

private fun SetupState.stepBefore(step: SetupStep): SetupStep {
  val shown = this as? SetupState.Shown
  return if (shown != null && step == SetupStep.FirstChat && shown.noCharacter) SetupStep.Character else step.previous()
}

private fun SavedStateHandle.setupProgress() = SetupProgress(
  step = SetupStep.entries.firstOrNull { it.name == get<String>(SAVED_STEP) } ?: SetupStep.Welcome,
  name = NameEntry(typed = get<String>(SAVED_TYPED_NAME)),
  picked = get<String>(SAVED_PICKED)?.let(Uuid::parseOrNull),
)

private fun SavedStateHandle.keep(progress: SetupProgress) {
  set(SAVED_STEP, progress.step.name)
  set(SAVED_TYPED_NAME, progress.name.typed)
  set(SAVED_PICKED, progress.picked?.toString())
}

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
  connectionLookup: ConnectionLookup,
  characters: CharacterRepository,
  assets: AssetFiles,
  personaName: Flow<String?>,
): Flow<SetupLibrary> = combine(
  defaultConnection(connections, connectionLookup),
  setupCharacters(characters, assets),
  personaName,
  ::SetupLibrary,
)

private fun defaultConnection(repository: ConnectionRepository, lookup: ConnectionLookup): Flow<SetupConnection?> =
  combine(repository.connections(), lookup.default()) { connections, defaultId ->
    val markedDefaultId = connections.markedDefaultId(defaultId, Connection::id) { it.fields.name }
    connections.firstOrNull { it.id == defaultId }?.toSetup(showDefaultMark = defaultId == markedDefaultId)
  }

private fun Connection.toSetup(showDefaultMark: Boolean) =
  SetupConnection(fields.name, fields.model, hostOf(fields.baseUrl), showDefaultMark)

private fun setupCharacters(repository: CharacterRepository, assets: AssetFiles): Flow<List<SetupCharacter>> =
  repository.characters().map { summaries -> summaries.map { it.toSetup(assets) } }

private fun CharacterSummary.toSetup(assets: AssetFiles) = SetupCharacter(
  id = id,
  name = name,
  avatarPath = avatar?.let(assets::pathOf),
  creator = creator,
  version = characterVersion,
)
