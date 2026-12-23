package dev.marzahn.gloriana.ui.regexscripts

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.regexscripts.FindRegexValidator
import dev.marzahn.gloriana.ui.state.StoredReads
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

internal class InvalidFindChecks(private val validator: FindRegexValidator) {
  private val checks = StoredReads.states<Set<Uuid>>(loading = emptySet(), failed = emptySet())

  @OptIn(ExperimentalCoroutinesApi::class)
  fun markedOn(route: RegexSetPageRoute, pages: Flow<RegexSetPageState>): Flow<RegexSetPageState> = channelFlow {
    val upstream = MutableSharedFlow<RegexSetPageState>(replay = 1)
    val collector = launch { pages.collect { upstream.emit(it) } }
    try {
      val invalidFlow = checks.follow(route) {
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
