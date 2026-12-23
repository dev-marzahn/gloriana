package dev.marzahn.gloriana.ui.summary

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.summary.SnippetRepository
import dev.marzahn.gloriana.logic.summary.SnippetWriteResult
import dev.marzahn.gloriana.logic.summary.SummaryScheduler
import dev.marzahn.gloriana.ui.state.SaveFailure
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

sealed interface SummaryIntent {
  data object RetryLoad : SummaryIntent

  data object TryNow : SummaryIntent

  data class StartEdit(val snippetId: Uuid) : SummaryIntent

  data class TypeEdit(val text: String) : SummaryIntent

  data object CancelEdit : SummaryIntent

  data object SaveEdit : SummaryIntent

  data class RequestRegenerate(val snippetId: Uuid) : SummaryIntent

  data object ConfirmDiscard : SummaryIntent

  data object ConfirmRegenerate : SummaryIntent

  data object DismissConfirm : SummaryIntent

  data object DiscardForLeave : SummaryIntent
}

private class LoadKey(val chatId: Uuid, val attempt: Int)

private data class LocalUi(val edit: SnippetEdit? = null, val confirm: SummaryConfirm? = null)

@OptIn(ExperimentalCoroutinesApi::class)
class SummaryViewModel(
  private val source: SummaryPageSource,
  private val snippets: SnippetRepository,
  private val scheduler: SummaryScheduler,
) : ViewModel() {
  private val loadKey = MutableStateFlow<LoadKey?>(null)
  private val local = MutableStateFlow(LocalUi())

  private val load: StateFlow<SummaryLoad> = loadKey
    .flatMapLatest { key -> if (key == null) flowOf(SummaryLoad.Loading) else source.observe(key.chatId) }
    .stateIn(viewModelScope, SharingStarted.Eagerly, SummaryLoad.Loading)

  val state: StateFlow<SummaryUiState> = combine(load, local, ::toUiState)
    .stateIn(viewModelScope, SharingStarted.Eagerly, SummaryUiState.Loading)

  fun show(chatId: Uuid) {
    if (loadKey.value?.chatId == chatId) return
    local.value = LocalUi()
    loadKey.value = LoadKey(chatId, attempt = 0)
  }

  fun losesEditsOnLeave(): Boolean = currentPage()?.edit?.changed == true

  fun on(intent: SummaryIntent) {
    when (intent) {
      SummaryIntent.RetryLoad -> loadKey.value?.let { loadKey.value = LoadKey(it.chatId, it.attempt + 1) }
      SummaryIntent.TryNow -> tryNow()
      is SummaryIntent.StartEdit -> startEdit(intent.snippetId)
      is SummaryIntent.TypeEdit -> local.update { it.withTyped(intent.text) }
      SummaryIntent.CancelEdit -> local.update { it.afterCancel(currentPage()?.edit) }
      SummaryIntent.SaveEdit -> saveEdit()
      is SummaryIntent.RequestRegenerate -> requestRegenerate(intent.snippetId)
      SummaryIntent.ConfirmDiscard -> confirmDiscard()
      SummaryIntent.ConfirmRegenerate -> confirmRegenerate()
      SummaryIntent.DismissConfirm -> local.update { it.copy(confirm = null) }
      SummaryIntent.DiscardForLeave -> local.value = LocalUi()
    }
  }

  private fun tryNow() {
    val page = currentPage() ?: return
    if (!page.readOnly && !page.running) {
      viewModelScope.launch { scheduler.onMessageSaved(page.chatId) }
    }
  }

  private fun startEdit(snippetId: Uuid) {
    val page = currentPage()?.takeIf { !it.readOnly && it.regeneratingId != snippetId } ?: return
    val open = page.edit
    when {
      open != null && (open.snippetId == snippetId || open.saving) -> Unit
      open != null && open.changed ->
        local.update { it.copy(confirm = SummaryConfirm.DiscardEdit(AfterDiscard.StartEdit(snippetId))) }
      else -> page.findSnippet(snippetId)?.let { snippet ->
        local.value = LocalUi(edit = SnippetEdit(snippetId, savedText = snippet.text, typed = snippet.text))
      }
    }
  }

  private fun saveEdit() {
    val page = currentPage() ?: return
    val edit = page.edit?.takeUnless { it.saving || it.gone } ?: return
    when {
      edit.typed.isBlank() -> local.update { it.copy(edit = edit.copy(emptyError = true)) }
      !edit.changed -> local.value = LocalUi()
      else -> {
        local.update { it.copy(edit = edit.copy(saving = true, saveError = null, emptyError = false)) }
        viewModelScope.launch {
          val result = snippets.updateText(edit.snippetId, edit.typed)
          local.update { ui -> ui.afterSave(edit.snippetId, result) }
        }
      }
    }
  }

  private fun requestRegenerate(snippetId: Uuid) {
    val page = currentPage()?.takeIf { !it.readOnly && !it.running } ?: return
    val open = page.edit
    when {
      open != null && open.saving -> Unit
      open != null && open.changed ->
        local.update { it.copy(confirm = SummaryConfirm.DiscardEdit(AfterDiscard.Regenerate(snippetId))) }
      else -> {
        if (open != null) local.update { it.copy(edit = null) }
        proceedToRegenerate(page, snippetId)
      }
    }
  }

  private fun proceedToRegenerate(page: SummaryPage, snippetId: Uuid) {
    val snippet = page.findSnippet(snippetId) ?: return
    if (snippet.edited) {
      local.update { it.copy(confirm = SummaryConfirm.RegenerateEdited(snippetId, snippet.range)) }
    } else {
      viewModelScope.launch { scheduler.regenerate(snippetId) }
    }
  }

  private fun confirmDiscard() {
    val discard = local.value.confirm as? SummaryConfirm.DiscardEdit ?: return
    local.value = LocalUi()
    val page = currentPage() ?: return
    when (val after = discard.after) {
      AfterDiscard.CloseEdit -> Unit
      is AfterDiscard.StartEdit -> page.findSnippet(after.snippetId)?.let { snippet ->
        local.value = LocalUi(edit = SnippetEdit(after.snippetId, savedText = snippet.text, typed = snippet.text))
      }
      is AfterDiscard.Regenerate -> proceedToRegenerate(page, after.snippetId)
    }
  }

  private fun confirmRegenerate() {
    val regen = local.value.confirm as? SummaryConfirm.RegenerateEdited ?: return
    local.update { it.copy(confirm = null) }
    viewModelScope.launch { scheduler.regenerate(regen.snippetId) }
  }

  private fun currentPage(): SummaryPage? = (toUiState(load.value, local.value) as? SummaryUiState.Shown)?.page
}

private fun LocalUi.withTyped(text: String): LocalUi {
  val current = edit?.takeUnless { it.saving } ?: return this
  val next = current.copy(typed = text, emptyError = current.emptyError && text.isBlank(), saveError = null)
  return copy(edit = next)
}

private fun LocalUi.afterCancel(shownEdit: SnippetEdit?): LocalUi {
  val current = shownEdit?.takeUnless { it.saving } ?: return this
  return if (current.changed && !current.gone) {
    copy(confirm = SummaryConfirm.DiscardEdit(AfterDiscard.CloseEdit))
  } else {
    LocalUi()
  }
}

private fun LocalUi.afterSave(snippetId: Uuid, result: SnippetWriteResult): LocalUi {
  val current = edit?.takeIf { it.snippetId == snippetId } ?: return this
  return when (result) {
    SnippetWriteResult.Saved -> LocalUi()
    SnippetWriteResult.Gone -> copy(edit = current.copy(saving = false))
    SnippetWriteResult.StorageFull -> copy(edit = current.copy(saving = false, saveError = SaveFailure.Storage))
    SnippetWriteResult.Failed -> copy(edit = current.copy(saving = false, saveError = SaveFailure.Other))
  }
}

private fun toUiState(load: SummaryLoad, ui: LocalUi): SummaryUiState = when (load) {
  SummaryLoad.Loading -> SummaryUiState.Loading
  SummaryLoad.Gone -> SummaryUiState.Gone
  SummaryLoad.CouldNotLoad -> SummaryUiState.CouldNotLoad
  is SummaryLoad.Ready -> SummaryUiState.Shown(buildPage(load.chatId, load.stored, load.live, ui))
}

private fun buildPage(chatId: Uuid, data: ChatAndStored, runtime: SchedulerSnapshot, ui: LocalUi): SummaryPage {
  val layers = buildSummaryLayers(data.snippets, data.messages)
  val allIds = data.snippets.mapTo(mutableSetOf()) { it.id }
  val activeEdit = ui.edit?.takeUnless { data.readOnly }?.let { open ->
    if (open.snippetId in allIds) open else open.copy(saving = false, gone = true)
  }
  val topCount = layers.sumOf { it.snippets.size }
  val presetLeftOut = data.preset
    ?.takeIf { !data.readOnly && runtime.summaryLeftOut?.presetId == it.id && topCount > 0 }
    ?.let { PresetLeftOut(it.id, it.name, topCount) }
  return SummaryPage(
    chatId = chatId,
    readOnly = data.readOnly,
    snippetMessages = data.settings.snippetMessages,
    countdown = data.countdown,
    running = runtime.running,
    regeneratingId = runtime.regeneratingId,
    chatFailure = runtime.chatFailure.takeUnless { data.readOnly },
    presetLeftOut = presetLeftOut,
    keptLogs = runtime.keptLogs,
    layers = layers,
    edit = activeEdit,
    regenerationFailures = if (data.readOnly) emptyMap() else runtime.regenerationFailures,
    confirm = if (data.readOnly) null else ui.confirm,
  )
}
