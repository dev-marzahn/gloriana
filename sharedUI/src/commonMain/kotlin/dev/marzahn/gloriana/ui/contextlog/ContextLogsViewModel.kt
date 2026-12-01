package dev.marzahn.gloriana.ui.contextlog

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.contextlog.ContextLogSummary
import dev.marzahn.gloriana.logic.contextlog.ContextLogs
import dev.marzahn.gloriana.ui.state.StoredReads
import dev.marzahn.gloriana.ui.state.StoredValue
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlin.uuid.Uuid

internal class ContextLogsViewModel(private val logs: ContextLogs) : ViewModel() {
  private val chatId = MutableStateFlow<Uuid?>(null)
  private val reads = StoredReads.values<List<ContextLogSummary>>()

  @OptIn(ExperimentalCoroutinesApi::class)
  val state: StateFlow<StoredValue<List<ContextLogSummary>>> = chatId.filterNotNull()
    .flatMapLatest { id -> reads.follow(id) { logs.logs(id) } }
    .stateIn(viewModelScope, WhileCollected, StoredValue.Loading)

  fun show(chatId: Uuid) {
    this.chatId.value = chatId
  }

  fun retry() = reads.retry()
}
