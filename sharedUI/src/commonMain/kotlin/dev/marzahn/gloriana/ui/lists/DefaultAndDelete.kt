package dev.marzahn.gloriana.ui.lists

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.settings.LibraryWithShippedDefault
import dev.marzahn.gloriana.logic.settings.MakeDefaultResult
import dev.marzahn.gloriana.ui.components.NotDeleted
import dev.marzahn.gloriana.ui.components.notDeleted
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.snack_deleted
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import kotlin.uuid.Uuid

interface DeletableLibrary {
  suspend fun idsInListOrder(): List<Uuid>

  suspend fun deleteImpact(id: Uuid): DeleteImpact

  suspend fun delete(id: Uuid): NotDeleted?
}

interface DefaultedLibrary : DeletableLibrary {
  suspend fun makeDefault(id: Uuid): MakeDefaultResult
}

class ShippedDefaultLibrary(private val library: LibraryWithShippedDefault) : DefaultedLibrary {
  override suspend fun idsInListOrder() = library.idsInListOrder()

  override suspend fun deleteImpact(id: Uuid) = readDeleteImpact { library.chatsOnDelete(id) }

  override suspend fun makeDefault(id: Uuid) = library.makeDefault(id)

  override suspend fun delete(id: Uuid) = library.delete(id).notDeleted()
}

sealed interface RowAction {
  sealed interface Delete : RowAction

  data class MakeDefault(val id: Uuid, val name: String) : RowAction

  data class AskToDelete(val id: Uuid) : Delete

  data class CancelDelete(val id: Uuid) : Delete

  data class ConfirmDelete(val id: Uuid, val name: String) : Delete
}

class StoredDeletes(
  private val library: DeletableLibrary,
  private val sessions: ItemWorkSessions,
  private val deletions: LastDeleted,
  private val scope: ApplicationScope,
  private val messages: AppMessages,
) {
  fun on(action: RowAction.Delete) = when (action) {
    is RowAction.AskToDelete -> askToDelete(action.id)
    is RowAction.CancelDelete -> cancelDelete(action.id)
    is RowAction.ConfirmDelete -> confirmDelete(action.id, action.name)
  }

  fun askToDelete(id: Uuid) {
    sessions.claimWhenActing(id) { it } ?: return
    scope.launch {
      val impact = library.deleteImpact(id)
      sessions.claimWhenActing(id) { it.copy(activity = ItemActivity.ConfirmingDelete(impact), notDeleted = null) }
    }
  }

  fun cancelDelete(id: Uuid) = sessions.changeWork(id) { work ->
    if (work.activity is ItemActivity.ConfirmingDelete) work.copy(activity = ItemActivity.Idle) else work
  }

  fun confirmDelete(id: Uuid, name: String) {
    sessions.claimWork(id) { work, _ ->
      (work.activity as? ItemActivity.ConfirmingDelete)?.let { confirming ->
        work.copy(activity = ItemActivity.Deleting(confirming.impact)) to confirming
      }
    } ?: return
    scope.launch {
      val index = failingAs(emptyList()) { library.idsInListOrder() }.indexOf(id)
      when (val refused = library.delete(id)) {
        null -> {
          sessions.deleted(id)
          deletions.record(Deleted(id, index.coerceAtLeast(0)))
          messages.show(AppMessage(getString(Res.string.snack_deleted, name)))
        }
        else -> sessions.changeWork(id) { it.copy(activity = ItemActivity.Idle, notDeleted = refused) }
      }
    }
  }
}

class DefaultAndDelete(
  private val library: DefaultedLibrary,
  private val sessions: ItemWorkSessions,
  deletions: LastDeleted,
  private val scope: ApplicationScope,
  private val messages: AppMessages,
  private val madeDefault: StringResource,
) {
  val deletes = StoredDeletes(library, sessions, deletions, scope, messages)

  fun on(action: RowAction) = when (action) {
    is RowAction.MakeDefault -> makeDefault(action.id, action.name)
    is RowAction.Delete -> deletes.on(action)
  }

  fun makeDefault(id: Uuid, name: String) {
    sessions.claimWhenActing(id) { it.copy(notMadeDefault = false) } ?: return
    scope.launch {
      when (library.makeDefault(id)) {
        MakeDefaultResult.Made -> messages.show(AppMessage(getString(madeDefault, name)))
        MakeDefaultResult.Gone, MakeDefaultResult.Failed -> sessions.changeWork(id) { it.copy(notMadeDefault = true) }
      }
    }
  }
}

private fun ItemWorkSessions.claimWhenActing(id: Uuid, change: (ItemWork) -> ItemWork): Unit? =
  claimWork(id) { work, canAct -> if (canAct) change(work) to Unit else null }

private fun ItemWorkSessions.changeWork(id: Uuid, change: (ItemWork) -> ItemWork) {
  claimWork(id) { work, _ -> change(work) to Unit }
}
