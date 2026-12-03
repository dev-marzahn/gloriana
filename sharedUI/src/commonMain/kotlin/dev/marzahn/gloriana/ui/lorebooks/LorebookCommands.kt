package dev.marzahn.gloriana.ui.lorebooks

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookDeleteResult
import dev.marzahn.gloriana.logic.lorebook.LorebookPlacesReads
import dev.marzahn.gloriana.logic.lorebook.LorebookRepository
import dev.marzahn.gloriana.logic.lorebook.LorebookSaveResult
import dev.marzahn.gloriana.ui.components.NotDeleted
import dev.marzahn.gloriana.ui.lists.DeletableLibrary
import dev.marzahn.gloriana.ui.lists.DeleteImpact
import dev.marzahn.gloriana.ui.lists.LastDeleted
import dev.marzahn.gloriana.ui.lists.StoredDeletes
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.snack_saved
import dev.marzahn.gloriana.ui.state.SaveFailure
import dev.marzahn.gloriana.ui.state.UnsavedSaves
import dev.marzahn.gloriana.ui.state.refusalOrWrite
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import kotlin.uuid.Uuid

enum class LorebookSaveRefusal { NoName }

private class LorebookLibrary(
  private val repository: LorebookRepository,
  private val places: LorebookPlacesReads,
) : DeletableLibrary {
  override suspend fun idsInListOrder(): List<Uuid> = places.idsNewestFirst()

  override suspend fun deleteImpact(id: Uuid): DeleteImpact = DeleteImpact.NoChats

  override suspend fun delete(id: Uuid): NotDeleted? = when (repository.delete(id)) {
    LorebookDeleteResult.Deleted, LorebookDeleteResult.Gone -> null
    LorebookDeleteResult.Failed -> NotDeleted.Failed
  }
}

class LorebookCommands(
  private val repository: LorebookRepository,
  places: LorebookPlacesReads,
  private val sessions: LorebookSessions,
  private val scope: ApplicationScope,
  private val messages: AppMessages,
) {
  val deletions = LastDeleted()

  val deletes = StoredDeletes(LorebookLibrary(repository, places), sessions.storedWork, deletions, scope, messages)

  fun save(edited: EditedLorebook): LorebookSaveRefusal? {
    val saves = sessions.saves(edited)
    return saves.startUnless(
      ready = { session, _ -> session.canSave(edited) },
      refusal = { lorebook -> LorebookSaveRefusal.NoName.takeIf { lorebook.name.isBlank() } },
      refused = { session, _ -> session.copy(nameMissing = true) },
      started = { it.copy(notSaved = null, nameMissing = false) },
    ).refusalOrWrite { startWriting(edited, saves, it) }
  }

  private fun startWriting(edited: EditedLorebook, saves: UnsavedSaves<LorebookSession, Lorebook>, draft: Lorebook) {
    val lorebook = draft.copy(name = draft.name.trim())
    scope.launch {
      when (write(edited, lorebook)) {
        is LorebookSaveResult.Saved -> {
          saves.saved(lorebook) { session ->
            if (edited is EditedLorebook.New) session.copy(unsaved = null, saved = true) else session
          }
          messages.show(AppMessage(getString(Res.string.snack_saved, lorebook.name)))
        }
        LorebookSaveResult.StorageFull -> saves.notSaved { it.copy(notSaved = SaveFailure.Storage) }
        LorebookSaveResult.Gone, LorebookSaveResult.Failed, is LorebookSaveResult.EntriesOfAnotherLorebook ->
          saves.notSaved { it.copy(notSaved = SaveFailure.Other) }
      }
    }
  }

  private suspend fun write(edited: EditedLorebook, lorebook: Lorebook): LorebookSaveResult = when (edited) {
    is EditedLorebook.New -> repository.create(lorebook)
    is EditedLorebook.Stored -> repository.save(lorebook)
  }
}
