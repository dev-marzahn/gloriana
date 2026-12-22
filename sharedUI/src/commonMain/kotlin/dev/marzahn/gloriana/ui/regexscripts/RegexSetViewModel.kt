package dev.marzahn.gloriana.ui.regexscripts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.regexscripts.FindRegexValidation
import dev.marzahn.gloriana.logic.regexscripts.FindRegexValidator
import dev.marzahn.gloriana.logic.regexscripts.import.RegexScriptFileRead
import dev.marzahn.gloriana.logic.regexscripts.import.RegexScriptFileReader
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetReads
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.ui.files.ExportState
import dev.marzahn.gloriana.ui.files.SaveTarget
import dev.marzahn.gloriana.ui.itempages.newPageUntilSaved
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.regex_added_from_json
import dev.marzahn.gloriana.ui.state.DraftEdit
import dev.marzahn.gloriana.ui.state.StoredReads
import dev.marzahn.gloriana.ui.state.StoredRow
import dev.marzahn.gloriana.ui.state.StoredValue
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getPluralString
import kotlin.uuid.Uuid

sealed interface RegexSetIntent {
  sealed interface OnPage : RegexSetIntent

  sealed interface OnStored : OnPage

  data class Edit(val edit: DraftEdit<RegexSet>) : OnPage

  data class SetDepthValidity(val scriptId: Uuid, val bound: DepthBound, val valid: Boolean) : OnPage

  data object Save : OnPage

  data class AddFromJson(val file: PickedFile) : OnPage

  data object DismissSkippedImport : OnPage

  data object DismissRejectedJson : OnPage

  data object AskToDelete : OnStored

  data object CancelDelete : OnStored

  data object ConfirmDelete : OnStored

  data class ExportSet(val target: SaveTarget) : OnStored

  data class ExportScript(val scriptId: Uuid, val target: SaveTarget) : OnStored

  data object DismissExportNote : OnStored

  data object Retry : RegexSetIntent
}

sealed interface RegexSetPageState {
  val isNew: Boolean get() = this is Shown && stored == null

  data object Loading : RegexSetPageState

  data object CouldNotLoad : RegexSetPageState

  data object Gone : RegexSetPageState

  data class Shown(
    val route: RegexSetPageRoute,
    val stored: RegexSet?,
    val chatCount: Int,
    val session: RegexSetSession,
    val invalidScriptIds: Set<Uuid> = emptySet(),
    val export: ExportState? = null,
  ) : RegexSetPageState {
    val draft: RegexSet = session.unsaved?.draft ?: stored ?: blankRegexSet(route.edited)

    val storedScriptIds: Set<Uuid> = stored?.scripts.orEmpty().mapTo(HashSet()) { it.id }

    val savedName: String? get() = stored?.name

    val shownName: String get() = draft.name.trim().ifEmpty { savedName.orEmpty() }

    val hasChanges: Boolean get() = session.unsaved?.hasChanges == true

    val canSave: Boolean get() = session.canSave(route.edited)

    val losesEditsOnLeave: Boolean get() = session.losesEditsOnLeave
  }
}

class RegexSetViewModel(
  private val setReads: RegexSetReads,
  private val sessions: RegexSetSessions,
  private val commands: RegexSetCommands,
  private val exports: RegexSetExports,
  private val validator: FindRegexValidator,
  private val fileReader: RegexScriptFileReader,
  private val messages: AppMessages,
  private val ids: IdFactory,
) : ViewModel() {
  private val route = MutableStateFlow<RegexSetPageRoute?>(null)
  private val reads = StoredReads.rows<RegexSet>()
  private val countReads = MutableStateFlow(0)
  private val findChecks = StoredReads.states<Set<Uuid>>(loading = emptySet(), failed = emptySet())
  private val refusals = Channel<RegexSetSaveRefusal>(Channel.CONFLATED)

  val saveRefused: Flow<RegexSetSaveRefusal> = refusals.receiveAsFlow()

  @OptIn(ExperimentalCoroutinesApi::class)
  val state: StateFlow<RegexSetPageState> = route.filterNotNull()
    .flatMapLatest { pageState(it).withInvalidFinds(it) }
    .stateIn(viewModelScope, WhileCollected, RegexSetPageState.Loading)

  fun show(route: RegexSetPart) {
    this.route.value = route.page
  }

  fun losesEditsOnLeave(): Boolean = (state.value as? RegexSetPageState.Shown)?.losesEditsOnLeave == true

  suspend fun validateFind(findRegex: String): FindRegexValidation = validator.validate(findRegex)

  fun addReplacement(): RegexReplacementRoute? {
    val page = state.value as? RegexSetPageState.Shown ?: return null
    val scriptId = ids.newId()
    val added = sessions.edit(page.route.edited, latestStored(page), RegexSetEdit.AddScript(scriptId))
    return if (added) page.route.replacementRoute(scriptId) else null
  }

  fun on(intent: RegexSetIntent) {
    when (intent) {
      RegexSetIntent.Retry -> {
        reads.retry()
        countReads.update { it + 1 }
      }
      is RegexSetIntent.OnPage -> (state.value as? RegexSetPageState.Shown)?.let { onPage(it, intent) }
    }
  }

  private fun onPage(page: RegexSetPageState.Shown, intent: RegexSetIntent.OnPage) {
    val edited = page.route.edited
    val stored = latestStored(page)
    when (intent) {
      is RegexSetIntent.Edit -> sessions.edit(edited, stored, intent.edit)
      is RegexSetIntent.SetDepthValidity ->
        sessions.setDepthValidity(edited, intent.scriptId, intent.bound, intent.valid)
      RegexSetIntent.Save -> commands.save(edited, page.session.invalidDepthScriptIds, refusals::trySend)
      is RegexSetIntent.AddFromJson -> addFromJson(edited, stored, intent.file)
      RegexSetIntent.DismissSkippedImport -> sessions.dismissSkippedImportFiles(edited)
      RegexSetIntent.DismissRejectedJson -> sessions.dismissRejectedJsonFile(edited)
      is RegexSetIntent.OnStored -> page.stored?.let { onStored(it, page.hasChanges, intent) }
    }
  }

  private fun latestStored(page: RegexSetPageState.Shown): RegexSet? =
    (reads.latest(page.route) as? StoredValue.Found)?.value ?: page.stored

  private fun onStored(stored: RegexSet, hasChanges: Boolean, intent: RegexSetIntent.OnStored) {
    when (intent) {
      RegexSetIntent.AskToDelete -> commands.deletes.askToDelete(stored.id)
      RegexSetIntent.CancelDelete -> commands.deletes.cancelDelete(stored.id)
      RegexSetIntent.ConfirmDelete -> commands.deletes.confirmDelete(stored.id, stored.name)
      is RegexSetIntent.ExportSet -> if (!hasChanges) exports.exportSet(stored.id, intent.target)
      is RegexSetIntent.ExportScript -> if (!hasChanges) exports.exportScript(stored.id, intent.scriptId, intent.target)
      RegexSetIntent.DismissExportNote -> exports.runs.dismiss(stored.id)
    }
  }

  private fun addFromJson(edited: EditedRegexSet, stored: RegexSet?, file: PickedFile) {
    viewModelScope.launch {
      when (val read = fileReader.read(file)) {
        RegexScriptFileRead.NotRegexScripts -> sessions.setRejectedJsonFile(edited, file.name)
        is RegexScriptFileRead.Parsed -> {
          sessions.edit(edited, stored, RegexSetEdit.AppendScripts(read.scripts))
          val count = read.scripts.size
          messages.show(AppMessage(getPluralString(Res.plurals.regex_added_from_json, count, count)))
        }
      }
    }
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  private fun pageState(route: RegexSetPageRoute): Flow<RegexSetPageState> = when (route) {
    is NewRegexSetRoute -> sessions.session(route.edited).newPageUntilSaved(
      savedAs = { session -> RegexSetRoute(route.opening.id).takeIf { session.saved } },
      savedPage = ::pageState,
      newPage = { session -> RegexSetPageState.Shown(route, stored = null, chatCount = 0, session = session) },
    )
    is RegexSetRoute -> {
      val stored = reads.follow(route) { setReads.observe(route.id) }
        .onEach { row -> if (row is StoredValue.Found) sessions.storedNow(route.edited, row.value) }
      val chatCount = countReads.flatMapLatest { setReads.observeChatCount(route.id).catch { emit(0) } }
      combine(
        stored,
        chatCount,
        sessions.session(route.edited),
        exports.runs.state(route.id),
      ) { row, count, session, export ->
        when (row) {
          StoredValue.Loading -> RegexSetPageState.Loading
          StoredValue.CouldNotLoad -> RegexSetPageState.CouldNotLoad
          StoredRow.Gone -> RegexSetPageState.Gone
          is StoredValue.Found -> RegexSetPageState.Shown(route, row.value, count, session, export = export)
        }
      }
    }
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  private fun Flow<RegexSetPageState>.withInvalidFinds(route: RegexSetPageRoute) = channelFlow {
    val upstream = MutableSharedFlow<RegexSetPageState>(replay = 1)
    val collector = launch { collect { upstream.emit(it) } }
    try {
      val invalidFlow = findChecks.follow(route) {
        upstream
          .map { state ->
            (state as? RegexSetPageState.Shown)?.draft?.scripts.orEmpty().map { it.id to it.findRegex }
          }
          .distinctUntilChanged()
          .mapLatest { pairs ->
            val scripts = pairs.map { (id, findRegex) -> blankRegexScript(id).copy(findRegex = findRegex) }
            failingAs<Set<Uuid>?>(failed = null) { validator.invalidScriptIds(scripts) }
          }
          .filterNotNull()
      }
      combine(upstream, invalidFlow) { state, invalid ->
        if (state is RegexSetPageState.Shown) state.copy(invalidScriptIds = invalid) else state
      }.collect { send(it) }
    } finally {
      collector.cancel()
    }
  }
}
