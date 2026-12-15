package dev.marzahn.gloriana.ui.presets

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.presets.Preset
import dev.marzahn.gloriana.logic.presets.PresetContent
import dev.marzahn.gloriana.logic.presets.PresetRepository
import dev.marzahn.gloriana.logic.presets.PresetSaveResult
import dev.marzahn.gloriana.ui.lists.DefaultAndDelete
import dev.marzahn.gloriana.ui.lists.LastDeleted
import dev.marzahn.gloriana.ui.lists.ShippedDefaultLibrary
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.new_preset
import dev.marzahn.gloriana.ui.resources.snack_made_default_preset
import dev.marzahn.gloriana.ui.resources.snack_saved
import dev.marzahn.gloriana.ui.state.SaveFailure
import dev.marzahn.gloriana.ui.state.UnsavedSaves
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString

class PresetCommands(
  private val repository: PresetRepository,
  private val sessions: PresetSessions,
  private val scope: ApplicationScope,
  private val messages: AppMessages,
) {
  val deletions = LastDeleted()

  val onStored = DefaultAndDelete(
    ShippedDefaultLibrary(repository),
    sessions.storedWork,
    deletions,
    scope,
    messages,
    Res.string.snack_made_default_preset,
  )

  fun save(edited: EditedPreset.New) = startSave(edited) { draft, saves ->
    val name = getString(Res.string.new_preset)
    finishSave(saves, name, repository.create(Preset(edited.id, name, draft))) {
      sessions.finishNewSave(edited, draft)
    }
  }

  fun save(stored: Preset) = startSave(EditedPreset.Stored(stored.id)) { draft, saves ->
    finishSave(saves, stored.name, repository.save(stored.copy(content = draft))) {
      saves.saved(draft)
    }
  }

  private fun startSave(
    edited: EditedPreset,
    run: suspend (PresetContent, UnsavedSaves<PresetSession, PresetContent>) -> Unit,
  ) {
    val saves = sessions.saves(edited)
    val draft = saves.start(
      ready = { session, _ -> session.canSave(edited) },
      started = { it.copy(notSaved = null) },
    ) ?: return
    scope.launch { run(draft, saves) }
  }

  private suspend fun finishSave(
    saves: UnsavedSaves<PresetSession, PresetContent>,
    name: String,
    result: PresetSaveResult,
    onSaved: () -> Unit,
  ) {
    when (result) {
      PresetSaveResult.Saved -> {
        onSaved()
        messages.show(AppMessage(getString(Res.string.snack_saved, name)))
      }
      PresetSaveResult.StorageFull -> saves.notSaved { it.copy(notSaved = SaveFailure.Storage) }
      PresetSaveResult.Gone, PresetSaveResult.Failed, is PresetSaveResult.Refused ->
        saves.notSaved { it.copy(notSaved = SaveFailure.Other) }
    }
  }
}
