package dev.marzahn.gloriana.ui.regexscripts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.ui.files.ExportState
import dev.marzahn.gloriana.ui.files.SaveTarget
import dev.marzahn.gloriana.ui.state.DraftEdit
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

typealias ScriptChange = (RegexScript) -> RegexScript

sealed interface RegexSetIntent {
  sealed interface OnPage : RegexSetIntent

  sealed interface OnStored : OnPage

  data class Edit(val edit: DraftEdit<RegexSet>) : OnPage

  class ChangeScript(val scriptId: Uuid, val change: ScriptChange) : OnPage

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

    val hasChanges: Boolean get() = session.hasChanges

    val canSave: Boolean get() = session.canSave(route.edited)
  }
}

class RegexSetViewModel(
  private val pages: RegexSetPageStates,
  private val sessions: RegexSetSessions,
  private val commands: RegexSetCommands,
  private val exports: RegexSetExports,
  private val jsonAppend: RegexSetJsonAppend,
  private val ids: IdFactory,
) : ViewModel() {
  private val part = MutableStateFlow<RegexSetPart?>(null)
  private val refusals = Channel<RegexSetSaveRefusal>(Channel.CONFLATED)

  val saveRefused: Flow<RegexSetSaveRefusal> = refusals.receiveAsFlow()

  @OptIn(ExperimentalCoroutinesApi::class)
  val state: StateFlow<RegexSetPageState> = part.filterNotNull()
    .flatMapLatest { pages.of(it.page) }
    .stateIn(viewModelScope, WhileCollected, RegexSetPageState.Loading)

  fun show(route: RegexSetPart) {
    part.value = route
  }

  fun scriptNow(scriptId: Uuid): RegexScript? = (state.value as? RegexSetPageState.Shown)?.let { page ->
    val set = sessions.current(page.route.edited).unsaved?.draft ?: pages.latestStored(page)
    set?.scripts?.firstOrNull { it.id == scriptId }
  }

  fun addReplacement(): RegexReplacementRoute? {
    val page = state.value as? RegexSetPageState.Shown ?: return null
    val scriptId = ids.newId()
    val added = sessions.edit(page.route.edited, pages.latestStored(page), RegexSetEdit.AddScript(scriptId))
    return if (added) page.route.replacementRoute(scriptId) else null
  }

  fun on(intent: RegexSetIntent) {
    when (intent) {
      RegexSetIntent.Retry -> pages.retry()
      is RegexSetIntent.OnPage -> (state.value as? RegexSetPageState.Shown)?.let { onPage(it, intent) }
    }
  }

  private fun onPage(page: RegexSetPageState.Shown, intent: RegexSetIntent.OnPage) {
    val edited = page.route.edited
    val stored = pages.latestStored(page)
    when (intent) {
      is RegexSetIntent.Edit -> sessions.edit(edited, stored, intent.edit)
      is RegexSetIntent.ChangeScript -> scriptNow(intent.scriptId)?.let { script ->
        sessions.edit(edited, stored, RegexSetEdit.SetScript(intent.change(script)))
      }
      is RegexSetIntent.SetDepthValidity ->
        sessions.setDepthValidity(edited, intent.scriptId, intent.bound, intent.valid)
      RegexSetIntent.Save -> commands.save(edited, refusals::trySend)
      is RegexSetIntent.AddFromJson -> addFromJson(page, intent.file)
      RegexSetIntent.DismissSkippedImport -> sessions.importNotes.dismissSkippedImportFiles(edited)
      RegexSetIntent.DismissRejectedJson -> sessions.importNotes.dismissRejectedJsonFile(edited)
      is RegexSetIntent.OnStored -> page.stored?.let { onStored(it, sessions.current(edited).hasChanges, intent) }
    }
  }

  private fun addFromJson(page: RegexSetPageState.Shown, file: PickedFile) {
    when (val set = page.route.edited) {
      is EditedRegexSet.New -> jsonAppend.appendToNew(set, file)
      is EditedRegexSet.Stored -> viewModelScope.launch {
        jsonAppend.appendToStored(set, latestStored = { pages.latestStored(page) }, file)
      }
    }
  }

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
}
