package dev.marzahn.gloriana.ui.contextlog

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.contextlog.ContextLog
import dev.marzahn.gloriana.logic.tokens.CountKind
import dev.marzahn.gloriana.ui.state.StoredReads
import dev.marzahn.gloriana.ui.state.StoredRow
import dev.marzahn.gloriana.ui.state.StoredValue
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlin.uuid.Uuid

internal class LoggedPage(val log: ContextLog, val failureWords: LogFailureWords) {
  val rows: List<PromptRow> = promptRows(log.sections)
  val hasEstimate: Boolean =
    log.summary.total.kind == CountKind.Estimate || log.dropped.any { it.count.kind == CountKind.Estimate }
}

internal sealed interface ContextLogPageState {
  data object Loading : ContextLogPageState

  data object CouldNotLoad : ContextLogPageState

  data object Gone : ContextLogPageState

  data class Shown(val page: LoggedPage, val folded: Set<Int>) : ContextLogPageState {
    val allFolded: Boolean get() = folded.size == page.rows.size

    fun foldedAfter(intent: ContextLogIntent.Folding): Set<Int> = when (intent) {
      is ContextLogIntent.Fold -> if (intent.row in folded) folded - intent.row else folded + intent.row
      ContextLogIntent.FoldAll -> if (allFolded) emptySet() else page.rows.indices.toSet()
    }
  }
}

internal sealed interface ContextLogIntent {
  sealed interface Folding : ContextLogIntent

  data object Retry : ContextLogIntent

  data class Fold(val row: Int) : Folding

  data object FoldAll : Folding
}

internal fun interface ContextLogReader {
  fun log(id: Uuid): Flow<ContextLog?>
}

internal class ContextLogViewModel(
  private val logs: ContextLogReader,
  private val failures: LogFailureReader,
) : ViewModel() {
  private val route = MutableStateFlow<ContextLogRoute?>(null)
  private val reads = StoredReads.rows<LoggedPage>()
  private val folded = MutableStateFlow(emptySet<Int>())

  @OptIn(ExperimentalCoroutinesApi::class)
  val state: StateFlow<ContextLogPageState> = route.filterNotNull()
    .flatMapLatest { combine(drawn(it), folded, ::pageState) }
    .stateIn(viewModelScope, WhileCollected, ContextLogPageState.Loading)

  fun show(route: ContextLogRoute) {
    if (this.route.value != route) folded.value = emptySet()
    this.route.value = route
  }

  fun on(intent: ContextLogIntent) {
    when (intent) {
      ContextLogIntent.Retry -> reads.retry()
      is ContextLogIntent.Folding -> (state.value as? ContextLogPageState.Shown)?.let { shown ->
        folded.update { shown.copy(folded = it).foldedAfter(intent) }
      }
    }
  }

  private fun drawn(route: ContextLogRoute): Flow<StoredRow<LoggedPage>> =
    reads.follow(route) {
      combine(logs.log(route.logId), failures.words(route)) { log, words -> log?.let { LoggedPage(it, words) } }
    }
      .scan<StoredRow<LoggedPage>, StoredRow<LoggedPage>?>(null) { shown, row ->
        if (row == StoredRow.Gone && shown is StoredValue.Found) shown else row
      }
      .filterNotNull()

  private fun pageState(row: StoredRow<LoggedPage>, folded: Set<Int>): ContextLogPageState = when (row) {
    StoredValue.Loading -> ContextLogPageState.Loading
    StoredValue.CouldNotLoad -> ContextLogPageState.CouldNotLoad
    StoredRow.Gone -> ContextLogPageState.Gone
    is StoredValue.Found -> ContextLogPageState.Shown(row.value, folded)
  }
}
