package dev.marzahn.gloriana.ui.lists

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import dev.marzahn.gloriana.ui.components.DefaultDeletion
import dev.marzahn.gloriana.ui.components.RowSelection
import dev.marzahn.gloriana.ui.components.listMotion
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import kotlinx.coroutines.flow.filter
import kotlin.uuid.Uuid

data class RowAtWork<T>(val row: T, val work: ItemWork)

data class RowsShown(val selected: Uuid?, val pageInDetail: Uuid?) {
  fun onlyOnWorkbench(isWorkbench: Boolean): RowsShown = if (isWorkbench) this else None

  companion object {
    val None = RowsShown(null, null)
  }
}

class RowState(val isDefault: Boolean, val showDefaultMark: Boolean, selected: Boolean) {
  val selection: RowSelection = if (selected) RowSelection.Selected else RowSelection.Unselected
}

class StoredRows<T>(
  val identity: RowIdentity<T>,
  val deletion: DefaultDeletion,
  val question: @Composable (row: T, work: ItemWork, onConfirm: () -> Unit, onDismiss: () -> Unit) -> Unit,
) {
  fun atWork(rows: List<T>, work: Map<Uuid, ItemWork>, pageShown: Uuid?): List<RowAtWork<T>> = rows.mapNotNull { row ->
    val id = identity.id(row)
    work[id]?.takeUnless { id == pageShown || it.holdsNothing }?.let { RowAtWork(row, it) }
  }

  fun makeDefault(row: T) = RowAction.MakeDefault(identity.id(row), identity.name(row))

  fun askToDelete(row: T) = RowAction.AskToDelete(identity.id(row))
}

fun <T> LazyListScope.rowWorkNotes(rows: List<RowAtWork<T>>, kind: StoredRows<T>, onAction: (RowAction) -> Unit) {
  noteRows(rows, kind) { atWork, modifier -> RowWorkNote(atWork, kind, onAction, modifier) }
}

fun <T> LazyListScope.rowDeleteNotes(
  rows: List<RowAtWork<T>>,
  kind: StoredRows<T>,
  onAction: (RowAction.Delete) -> Unit,
) {
  noteRows(rows.filter { it.work.notDeleted != null }, kind) { atWork, modifier ->
    ItemNotDeletedNote(
      atWork.work,
      kind.identity.name(atWork.row),
      kind.deletion,
      onAskToDelete = { onAction(kind.askToDelete(atWork.row)) },
      modifier,
    )
  }
}

private fun <T> LazyListScope.noteRows(
  rows: List<RowAtWork<T>>,
  kind: StoredRows<T>,
  note: @Composable (RowAtWork<T>, Modifier) -> Unit,
) {
  items(rows, key = { "work-${kind.identity.id(it.row)}" }) { atWork ->
    note(atWork, Modifier.listMotion(this).padding(bottom = GlorianaTheme.spacing.s8))
  }
}

@Composable
fun <T> RowWorkNote(
  atWork: RowAtWork<T>,
  kind: StoredRows<T>,
  onAction: (RowAction) -> Unit,
  modifier: Modifier = Modifier,
) {
  ItemWorkNotes(
    atWork.work,
    kind.identity.name(atWork.row),
    kind.deletion,
    onMakeDefault = { onAction(kind.makeDefault(atWork.row)) },
    onAskToDelete = { onAction(kind.askToDelete(atWork.row)) },
    modifier,
  )
}

@Composable
fun <T> RowDeleteQuestions(rows: List<RowAtWork<T>>, kind: StoredRows<T>, onAction: (RowAction.Delete) -> Unit) {
  rows.forEach { (row, work) ->
    val id = kind.identity.id(row)
    kind.question(
      row,
      work,
      { onAction(RowAction.ConfirmDelete(id, kind.identity.name(row))) },
      { onAction(RowAction.CancelDelete(id)) },
    )
  }
}

@Composable
fun <T> StoredRowMenu(row: T, state: RowState, kind: StoredRows<T>, onAction: (RowAction) -> Unit) {
  DefaultAndDeleteMenu(
    kind.identity.name(row),
    state.isDefault,
    kind.deletion,
    onMakeDefault = { onAction(kind.makeDefault(row)) },
    onDelete = { onAction(kind.askToDelete(row)) },
  )
}

@Composable
fun RowWorkClosesWhenHidden(sessions: ItemWorkSessions, shown: () -> Boolean, openPages: () -> Set<Uuid>) {
  val isShown by rememberUpdatedState(shown)
  val pages by rememberUpdatedState(openPages)
  LaunchedEffect(sessions) {
    snapshotFlow { isShown() }.filter { !it }.collect { sessions.closedExcept(pages()) }
  }
  DisposableEffect(sessions) {
    onDispose { if (!isShown()) sessions.closedExcept(pages()) }
  }
}
