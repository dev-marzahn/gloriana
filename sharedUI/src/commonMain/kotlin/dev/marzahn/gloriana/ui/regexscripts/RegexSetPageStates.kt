package dev.marzahn.gloriana.ui.regexscripts

import dev.marzahn.gloriana.logic.regexscripts.FindRegexValidator
import dev.marzahn.gloriana.logic.regexscripts.storage.ListedRegexSet
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetReads
import dev.marzahn.gloriana.ui.itempages.newPageUntilSaved
import dev.marzahn.gloriana.ui.state.StoredReads
import dev.marzahn.gloriana.ui.state.StoredRow
import dev.marzahn.gloriana.ui.state.StoredValue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onEach

class RegexSetPageStates(
  private val setReads: RegexSetReads,
  private val sessions: RegexSetSessions,
  private val exports: RegexSetExports,
  validator: FindRegexValidator,
) {
  private val reads = StoredReads.rows<ListedRegexSet>()
  private val findChecks = InvalidFindChecks(validator)

  fun retry() = reads.retry()

  fun latestStored(page: RegexSetPageState.Shown): RegexSet? =
    (reads.latest(page.route) as? StoredValue.Found)?.value?.set ?: page.stored

  fun of(route: RegexSetPageRoute): Flow<RegexSetPageState> = findChecks.markedOn(route, unchecked(route))

  private fun unchecked(route: RegexSetPageRoute): Flow<RegexSetPageState> = when (route) {
    is NewRegexSetRoute -> sessions.session(route.edited).newPageUntilSaved(
      savedAs = { session -> RegexSetRoute(route.opening.id).takeIf { session.saved } },
      savedPage = ::unchecked,
      newPage = { session -> RegexSetPageState.Shown(route, stored = null, chatCount = 0, session = session) },
    )
    is RegexSetRoute -> {
      val stored = reads.follow(route) { setReads.observeListed(route.id) }
        .onEach { row -> if (row is StoredValue.Found) sessions.storedNow(route.edited, row.value.set) }
      combine(stored, sessions.session(route.edited), exports.runs.state(route.id)) { row, session, export ->
        when (row) {
          StoredValue.Loading -> RegexSetPageState.Loading
          StoredValue.CouldNotLoad -> RegexSetPageState.CouldNotLoad
          StoredRow.Gone -> RegexSetPageState.Gone
          is StoredValue.Found ->
            RegexSetPageState.Shown(route, row.value.set, row.value.chatCount, session, export = export)
        }
      }
    }
  }
}
