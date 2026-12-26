package dev.marzahn.gloriana.ui.presets

import dev.marzahn.gloriana.logic.presets.Preset
import dev.marzahn.gloriana.logic.presets.PresetLookup
import dev.marzahn.gloriana.logic.presets.PresetRepository
import dev.marzahn.gloriana.logic.presets.PresetSummary
import dev.marzahn.gloriana.logic.presets.StoredPreset
import dev.marzahn.gloriana.ui.itempages.newPageUntilSaved
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.new_preset
import dev.marzahn.gloriana.ui.state.DefaultMarked
import dev.marzahn.gloriana.ui.state.StoredReads
import dev.marzahn.gloriana.ui.state.StoredRow
import dev.marzahn.gloriana.ui.state.StoredValue
import dev.marzahn.gloriana.ui.state.defaultIdsOf
import dev.marzahn.gloriana.ui.state.markedDefaultWhen
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import org.jetbrains.compose.resources.getString
import kotlin.uuid.Uuid

class PresetPageStates(
  private val repository: PresetRepository,
  private val lookup: PresetLookup,
  private val exports: PresetExports,
  private val sessions: PresetSessions,
) {
  private val reads = StoredReads.rows<DefaultMarked<StoredPreset>>()

  fun retry() = reads.retry()

  fun latestStored(page: PresetPageState.Shown): Preset = when (page) {
    is PresetPageState.Shown.New -> page.preset
    is PresetPageState.Shown.Stored -> reads.latest(page.stored.id)?.readablePreset() ?: page.stored
  }

  fun of(route: PresetPageRoute): Flow<PresetPageState> = when (route) {
    is NewPresetRoute -> newPage(route)
    is PresetRoute -> storedPage(route)
  }

  private fun newPage(route: NewPresetRoute): Flow<PresetPageState> = flow {
    val defaultName = getString(Res.string.new_preset)
    emitAll(
      sessions.openNew(route.edited) {
        Preset(route.opening.id, defaultName, repository.defaultContent())
      }.newPageUntilSaved(
        savedAs = { session -> PresetRoute(route.opening.id).takeIf { session.saved } },
        savedPage = ::storedPage,
        newPage = { session ->
          session.unsaved?.let { PresetPageState.Shown.New(route, it, session) } ?: PresetPageState.Loading
        },
      ),
    )
  }

  private fun storedPage(route: PresetRoute): Flow<PresetPageState> = combine(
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

  private fun follow(id: Uuid): Flow<StoredRow<DefaultMarked<StoredPreset>>> =
    reads.follow(id) {
      val defaults = defaultIdsOf(repository.presets(), lookup.default(), PresetSummary::id, PresetSummary::name)
      repository.preset(id).markedDefaultWhen(id, defaults)
    }.onEach { row -> row.readablePreset()?.let { sessions.storedNow(id, it) } }
}

private fun StoredRow<DefaultMarked<StoredPreset>>.readablePreset(): Preset? =
  ((this as? StoredValue.Found)?.value?.row as? StoredPreset.Readable)?.preset
