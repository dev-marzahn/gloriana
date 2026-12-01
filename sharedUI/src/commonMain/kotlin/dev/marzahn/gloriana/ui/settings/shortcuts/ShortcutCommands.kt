package dev.marzahn.gloriana.ui.settings.shortcuts

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.shortcuts.ShortcutButtons
import dev.marzahn.gloriana.logic.shortcuts.ShortcutDeleteResult
import dev.marzahn.gloriana.logic.shortcuts.ShortcutFields
import dev.marzahn.gloriana.logic.shortcuts.ShortcutRefusal
import dev.marzahn.gloriana.logic.shortcuts.ShortcutSaveResult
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
import dev.marzahn.gloriana.ui.state.SaveStart
import dev.marzahn.gloriana.ui.state.UnsavedSaves
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import kotlin.uuid.Uuid

private class ShortcutLibrary(private val buttons: ShortcutButtons) : DeletableLibrary {
  override suspend fun idsInListOrder() = buttons.idsInListOrder()

  override suspend fun deleteImpact(id: Uuid) = DeleteImpact.NoChats

  override suspend fun delete(id: Uuid): NotDeleted? = when (buttons.delete(id)) {
    ShortcutDeleteResult.Deleted, ShortcutDeleteResult.Gone -> null
    ShortcutDeleteResult.Failed -> NotDeleted.Failed
  }
}

class ShortcutCommands(
  private val buttons: ShortcutButtons,
  private val sessions: ShortcutSessions,
  private val scope: ApplicationScope,
  private val messages: AppMessages,
) {
  val deletions = LastDeleted()

  val deletes = StoredDeletes(ShortcutLibrary(buttons), sessions.storedWork, deletions, scope, messages)

  fun save(route: ShortcutButtonRoute): Set<ShortcutRefusal> {
    val saves = sessions.saves(route)
    val start = saves.startUnless(
      ready = { session, _ -> session.canSave(route) },
      refusal = { fields -> fields.refusals.takeIf { it.isNotEmpty() } },
      refused = { session, refusals -> session.copy(refusals = refusals) },
      started = { it.copy(notSaved = null, refusals = emptySet()) },
    )
    return when (start) {
      is SaveStart.Started -> {
        startWriting(route, saves, start.draft.normalised())
        emptySet()
      }
      is SaveStart.Refused -> start.reason
      null -> emptySet()
    }
  }

  private fun startWriting(
    route: ShortcutButtonRoute,
    saves: UnsavedSaves<ShortcutSession, ShortcutFields>,
    fields: ShortcutFields,
  ) {
    scope.launch {
      when (val result = write(route, fields)) {
        is ShortcutSaveResult.Saved -> {
          saves.saved(fields) { it.copy(unsaved = null, saved = route is ShortcutButtonRoute.New) }
          messages.show(AppMessage(getString(Res.string.snack_saved, fields.label)))
        }
        is ShortcutSaveResult.Refused -> saves.notSaved { it.copy(refusals = result.refusals) }
        ShortcutSaveResult.StorageFull -> saves.notSaved { it.copy(notSaved = SaveFailure.Storage) }
        ShortcutSaveResult.Gone, ShortcutSaveResult.Failed -> saves.notSaved { it.copy(notSaved = SaveFailure.Other) }
      }
    }
  }

  private suspend fun write(route: ShortcutButtonRoute, fields: ShortcutFields): ShortcutSaveResult = when (route) {
    is ShortcutButtonRoute.New -> buttons.create(route.opening.id, fields)
    is ShortcutButtonRoute.Saved -> buttons.update(route.id, fields)
  }
}
