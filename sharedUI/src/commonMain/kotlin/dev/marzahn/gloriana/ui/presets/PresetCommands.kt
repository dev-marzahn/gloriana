package dev.marzahn.gloriana.ui.presets

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.presets.Preset
import dev.marzahn.gloriana.logic.presets.PresetRepository
import dev.marzahn.gloriana.logic.presets.PresetSaveResult
import dev.marzahn.gloriana.ui.lists.DefaultAndDelete
import dev.marzahn.gloriana.ui.lists.LastDeleted
import dev.marzahn.gloriana.ui.lists.ShippedDefaultLibrary
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.snack_made_default_preset
import dev.marzahn.gloriana.ui.resources.snack_saved
import dev.marzahn.gloriana.ui.state.SaveFailure
import dev.marzahn.gloriana.ui.state.UnsavedSaves
import dev.marzahn.gloriana.ui.state.refusalOrWrite
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString

enum class PresetSaveRefusal { NoName }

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

  fun save(edited: EditedPreset): PresetSaveRefusal? {
    val saves = sessions.saves(edited)
    return saves.startUnless(
      ready = { session, _ -> session.canSave(edited) },
      refusal = { preset -> PresetSaveRefusal.NoName.takeIf { preset.name.isBlank() } },
      refused = { session, _ -> session.withNoNameRefused() },
      started = { it.withSaveStarted() },
    ).refusalOrWrite { draft -> startWriting(edited, saves, draft) }
  }

  private fun startWriting(edited: EditedPreset, saves: UnsavedSaves<PresetSession, Preset>, draft: Preset) {
    val preset = draft.copy(name = draft.name.trim())
    scope.launch {
      val result = when (edited) {
        is EditedPreset.New -> repository.create(preset, edited.targetFolderId)
        is EditedPreset.Stored -> repository.save(preset)
      }
      when (result) {
        PresetSaveResult.Saved -> {
          when (edited) {
            is EditedPreset.New -> sessions.finishNewSave(edited, preset)
            is EditedPreset.Stored -> saves.saved(preset)
          }
          messages.show(AppMessage(getString(Res.string.snack_saved, preset.name)))
        }
        PresetSaveResult.StorageFull -> saves.notSaved { it.copy(notSaved = SaveFailure.Storage) }
        PresetSaveResult.Gone, PresetSaveResult.Failed, is PresetSaveResult.Refused ->
          saves.notSaved { it.copy(notSaved = SaveFailure.Other) }
      }
    }
  }
}
