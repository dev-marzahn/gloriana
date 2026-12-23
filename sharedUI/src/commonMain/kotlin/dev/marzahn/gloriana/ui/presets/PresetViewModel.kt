package dev.marzahn.gloriana.ui.presets

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.folders.FolderRepository
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.presets.EntryPlacement
import dev.marzahn.gloriana.logic.presets.MoveDirection
import dev.marzahn.gloriana.logic.presets.Preset
import dev.marzahn.gloriana.logic.presets.PresetContent
import dev.marzahn.gloriana.logic.presets.PresetEntry
import dev.marzahn.gloriana.logic.presets.PresetGroup
import dev.marzahn.gloriana.logic.presets.PresetLookup
import dev.marzahn.gloriana.logic.presets.PresetRepository
import dev.marzahn.gloriana.logic.presets.PresetRow
import dev.marzahn.gloriana.logic.presets.PresetSummary
import dev.marzahn.gloriana.logic.presets.StoredPreset
import dev.marzahn.gloriana.logic.presets.WrapperPrompt
import dev.marzahn.gloriana.logic.presets.moved
import dev.marzahn.gloriana.logic.presets.withEntry
import dev.marzahn.gloriana.logic.presets.withGroupAdded
import dev.marzahn.gloriana.logic.presets.withGroupRenamed
import dev.marzahn.gloriana.logic.presets.withoutEntry
import dev.marzahn.gloriana.logic.presets.withoutGroup
import dev.marzahn.gloriana.logic.roles.PromptRole
import dev.marzahn.gloriana.logic.tags.TagRepository
import dev.marzahn.gloriana.ui.components.KnownTags
import dev.marzahn.gloriana.ui.components.knownTagsIn
import dev.marzahn.gloriana.ui.files.ExportState
import dev.marzahn.gloriana.ui.files.SaveTarget
import dev.marzahn.gloriana.ui.folders.ItemFolderMover
import dev.marzahn.gloriana.ui.itempages.newPageUntilSaved
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.new_preset
import dev.marzahn.gloriana.ui.state.DefaultMarked
import dev.marzahn.gloriana.ui.state.DraftEdit
import dev.marzahn.gloriana.ui.state.ListChange
import dev.marzahn.gloriana.ui.state.StoredReads
import dev.marzahn.gloriana.ui.state.StoredRow
import dev.marzahn.gloriana.ui.state.StoredValue
import dev.marzahn.gloriana.ui.state.UnsavedCopy
import dev.marzahn.gloriana.ui.state.WhileCollected
import dev.marzahn.gloriana.ui.state.changedBy
import dev.marzahn.gloriana.ui.state.defaultIdsOf
import dev.marzahn.gloriana.ui.state.markedDefaultWhen
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import org.jetbrains.compose.resources.getString
import kotlin.uuid.Uuid

sealed interface PresetIntent {
  sealed interface OnPage : PresetIntent

  sealed interface Edit : OnPage, DraftEdit<Preset>

  data class SetName(val name: String) : Edit {
    override fun applied(to: Preset) = to.copy(name = name)

    override fun replaces(earlier: DraftEdit<Preset>) = earlier is SetName
  }

  data class SetTags(val tags: List<String>) : Edit {
    override fun applied(to: Preset) = to.copy(tags = tags)

    override fun replaces(earlier: DraftEdit<Preset>) = earlier is SetTags
  }

  data class SetOn(val entryId: Uuid, val on: Boolean) : Edit {
    override fun applied(to: Preset) = to.rows { withEntry(entryId) { it.copy(enabled = on) } }
  }

  data class SetRole(val entryId: Uuid, val role: PromptRole) : Edit {
    override fun applied(to: Preset) = to.rows { withEntry(entryId) { it.copy(role = role) } }
  }

  data class SetPlacement(val entryId: Uuid, val placement: EntryPlacement) : Edit {
    override fun applied(to: Preset) = to.rows { withEntry(entryId) { it.copy(placement = placement) } }

    override fun replaces(earlier: DraftEdit<Preset>) = earlier is SetPlacement && earlier.entryId == entryId
  }

  data class SetEntryName(val entryId: Uuid, val name: String) : Edit {
    override fun applied(to: Preset) = to.rows { withEntry(entryId) { it.copy(name = name) } }

    override fun replaces(earlier: DraftEdit<Preset>) = earlier is SetEntryName && earlier.entryId == entryId
  }

  data class SetEntryText(val entryId: Uuid, val text: String) : Edit {
    override fun applied(to: Preset) = to.rows { withEntry(entryId) { it.copy(text = text) } }

    override fun replaces(earlier: DraftEdit<Preset>) = earlier is SetEntryText && earlier.entryId == entryId
  }

  data class Move(val rowId: Uuid, val direction: MoveDirection) : Edit {
    override fun applied(to: Preset) = to.rows { moved(rowId, direction) }
  }

  data class RenameGroup(val groupId: Uuid, val name: String) : Edit {
    override fun applied(to: Preset) = to.rows { withGroupRenamed(groupId, name) }
  }

  data class DeleteGroup(val groupId: Uuid) : Edit {
    override fun applied(to: Preset) = to.rows { withoutGroup(groupId) }
  }

  data class AddEntry(val entry: PresetEntry) : Edit {
    override fun applied(to: Preset) = to.rows { this + entry }
  }

  data class DeleteEntry(val entryId: Uuid) : Edit {
    override fun applied(to: Preset) =
      if (to.content.entry(entryId)?.isDeletable == true) to.rows { withoutEntry(entryId) } else to
  }

  data class SetWrapper(val prompt: WrapperPrompt, val text: String) : Edit {
    override fun applied(to: Preset) = to.content { copy(wrappers = wrappers.with(prompt, text)) }

    override fun replaces(earlier: DraftEdit<Preset>) = earlier is SetWrapper && earlier.prompt == prompt
  }

  class ChangeTags(val change: ListChange<String>) : OnPage

  data class AddGroup(val name: String, val above: Uuid?) : OnPage

  data object Save : OnPage

  data object NameFocused : OnPage

  sealed interface OnStored : OnPage

  data object MakeDefault : OnStored

  data object AskToDelete : OnStored

  data object CancelDelete : OnStored

  data object ConfirmDelete : OnStored

  data object DismissImportNotes : OnStored

  data object DismissExportNote : OnStored

  data class Export(val target: SaveTarget) : OnStored

  data object Retry : PresetIntent
}

private class GroupAdded(private val group: PresetGroup, private val above: Uuid?) : DraftEdit<Preset> {
  override fun applied(to: Preset) = to.rows { withGroupAdded(group, above) }
}

private fun Preset.content(change: PresetContent.() -> PresetContent) = copy(content = content.change())

private fun Preset.rows(change: List<PresetRow>.() -> List<PresetRow>) = content { copy(rows = rows.change()) }

sealed interface PresetPageState {
  data object Loading : PresetPageState

  data object CouldNotLoad : PresetPageState

  data object Gone : PresetPageState

  sealed interface Shown : PresetPageState {
    val route: PresetPageRoute
    val session: PresetSession
    val unsaved: UnsavedCopy<Preset>

    val preset: Preset get() = unsaved.draft

    val content: PresetContent get() = preset.content

    val hasChanges: Boolean get() = session.hasChanges

    val canSave: Boolean get() = session.canSave(route.edited)

    fun entry(id: Uuid): PresetEntry? = content.entry(id)

    data class New(
      override val route: NewPresetRoute,
      override val unsaved: UnsavedCopy<Preset>,
      override val session: PresetSession,
    ) : Shown

    data class Stored(
      override val route: PresetRoute,
      val stored: Preset,
      override val session: PresetSession,
      val export: ExportState?,
      val isDefault: Boolean,
      val showDefaultMark: Boolean,
    ) : Shown {
      override val unsaved: UnsavedCopy<Preset> = session.unsaved ?: UnsavedCopy.of(stored)

      fun storedEntry(id: Uuid): PresetEntry? = stored.content.entry(id)
    }
  }
}

class PresetViewModel(
  private val repository: PresetRepository,
  private val lookup: PresetLookup,
  private val sessions: PresetSessions,
  private val commands: PresetCommands,
  private val exports: PresetExports,
  tags: TagRepository,
  private val folderRepository: FolderRepository,
  messages: AppMessages,
) : ViewModel() {
  private val route = MutableStateFlow<PresetPageRoute?>(null)
  private val reads = StoredReads.rows<DefaultMarked<StoredPreset>>()

  val folders = ItemFolderMover(LibraryItemKind.Preset, folderRepository, messages, viewModelScope)

  val knownTags: StateFlow<KnownTags> = tags.knownTagsIn(viewModelScope)

  @OptIn(ExperimentalCoroutinesApi::class)
  val currentFolderId: StateFlow<Uuid?> = route
    .flatMapLatest { current ->
      when (current) {
        is PresetRoute -> folderRepository.folderOf(LibraryItemKind.Preset, current.presetId).fallingBackTo(null)
        is NewPresetRoute -> flowOf(current.targetFolderId)
        null -> flowOf(null)
      }
    }
    .stateIn(viewModelScope, WhileCollected, null)

  @OptIn(ExperimentalCoroutinesApi::class)
  val currentFolderName: StateFlow<String?> = currentFolderId
    .flatMapLatest { folderId ->
      if (folderId == null) flowOf(null) else folderRepository.folder(folderId).map { it?.name }.fallingBackTo(null)
    }
    .stateIn(viewModelScope, WhileCollected, null)

  @OptIn(ExperimentalCoroutinesApi::class)
  val state: StateFlow<PresetPageState> = route.filterNotNull()
    .flatMapLatest(::pageState)
    .stateIn(viewModelScope, WhileCollected, PresetPageState.Loading)

  fun show(part: PresetPart) {
    route.value = part.page
  }

  fun contentNow(): PresetContent? = (state.value as? PresetPageState.Shown)?.let(::presetNow)?.content

  fun entryNow(entryId: Uuid): PresetEntry? = contentNow()?.entry(entryId)

  fun addEntry(): PresetEntryRoute? {
    val page = state.value as? PresetPageState.Shown ?: return null
    val entry = repository.newEntry()
    on(PresetIntent.AddEntry(entry))
    return page.route.entryRoute(entry.id).takeIf {
      sessions.current(page.route.edited).unsaved?.draft?.content?.entry(entry.id) != null
    }
  }

  fun on(intent: PresetIntent) {
    when (intent) {
      PresetIntent.Retry -> reads.retry()
      is PresetIntent.OnPage -> (state.value as? PresetPageState.Shown)?.let { onPage(it, intent) }
    }
  }

  private fun presetNow(page: PresetPageState.Shown): Preset =
    sessions.current(page.route.edited).unsaved?.draft ?: page.preset

  private fun follow(id: Uuid): Flow<StoredRow<DefaultMarked<StoredPreset>>> =
    reads.follow(id) {
      val defaults = defaultIdsOf(repository.presets(), lookup.default(), PresetSummary::id, PresetSummary::name)
      repository.preset(id).markedDefaultWhen(id, defaults)
    }.onEach { row -> row.readablePreset()?.let { sessions.storedNow(id, it) } }

  private fun onPage(page: PresetPageState.Shown, intent: PresetIntent.OnPage) {
    val edited = page.route.edited
    val latest = when (page) {
      is PresetPageState.Shown.New -> page.preset
      is PresetPageState.Shown.Stored -> reads.latest(page.stored.id)?.readablePreset() ?: page.stored
    }
    when (intent) {
      is PresetIntent.Edit -> sessions.edit(edited, latest, intent)
      is PresetIntent.ChangeTags -> presetNow(page).tags.changedBy(intent.change)
        ?.let { sessions.edit(edited, latest, PresetIntent.SetTags(it)) }
      is PresetIntent.AddGroup ->
        sessions.edit(edited, latest, GroupAdded(repository.newGroup(intent.name), intent.above))
      PresetIntent.Save -> commands.save(edited)
      PresetIntent.NameFocused -> sessions.consumeFocusName(edited)
      is PresetIntent.OnStored -> if (page is PresetPageState.Shown.Stored) onStored(page, intent)
    }
  }

  private fun onStored(page: PresetPageState.Shown.Stored, intent: PresetIntent.OnStored) {
    val stored = page.stored
    when (intent) {
      PresetIntent.MakeDefault -> if (!page.isDefault) commands.onStored.makeDefault(stored.id, stored.name)
      PresetIntent.AskToDelete -> if (!page.isDefault) commands.onStored.deletes.askToDelete(stored.id)
      PresetIntent.CancelDelete -> commands.onStored.deletes.cancelDelete(stored.id)
      PresetIntent.ConfirmDelete -> commands.onStored.deletes.confirmDelete(stored.id, stored.name)
      PresetIntent.DismissImportNotes ->
        sessions.importNotes(stored.id, sessions.current(EditedPreset.Stored(stored.id)).importNotes?.withoutInfo())
      PresetIntent.DismissExportNote -> exports.runs.dismiss(stored.id)
      is PresetIntent.Export ->
        if (!sessions.current(page.route.edited).hasChanges) exports.start(stored.id, intent.target)
    }
  }

  private fun pageState(route: PresetPageRoute): Flow<PresetPageState> = when (route) {
    is NewPresetRoute -> flow {
      val defaultName = getString(Res.string.new_preset)
      emitAll(
        sessions.openNew(route.edited) {
          Preset(route.opening.id, defaultName, repository.defaultContent())
        }.newPageUntilSaved(
          savedAs = { session -> PresetRoute(route.opening.id).takeIf { session.saved } },
          savedPage = ::pageState,
          newPage = { session ->
            session.unsaved?.let { PresetPageState.Shown.New(route, it, session) } ?: PresetPageState.Loading
          },
        ),
      )
    }
    is PresetRoute -> combine(
      follow(route.presetId),
      sessions.session(route.edited),
      exports.runs.state(route.presetId),
    ) { row, session, export ->
      when (row) {
        StoredValue.Loading -> PresetPageState.Loading
        StoredValue.CouldNotLoad -> PresetPageState.CouldNotLoad
        StoredRow.Gone -> PresetPageState.Gone
        is StoredValue.Found -> when (val stored = row.value.row) {
          StoredPreset.Unreadable -> PresetPageState.CouldNotLoad
          is StoredPreset.Readable -> PresetPageState.Shown.Stored(
            route,
            stored.preset,
            session,
            export,
            row.value.isDefault,
            row.value.showDefaultMark,
          )
        }
      }
    }
  }
}

private fun PresetContent.entry(id: Uuid): PresetEntry? = entries.firstOrNull { it.id == id }

private fun StoredRow<DefaultMarked<StoredPreset>>.readablePreset(): Preset? =
  ((this as? StoredValue.Found)?.value?.row as? StoredPreset.Readable)?.preset
