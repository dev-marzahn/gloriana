package dev.marzahn.gloriana.ui.settings.shortcuts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.shortcuts.ShortcutButton
import dev.marzahn.gloriana.logic.shortcuts.ShortcutButtons
import dev.marzahn.gloriana.ui.lists.Deleted
import dev.marzahn.gloriana.ui.lists.Listing
import dev.marzahn.gloriana.ui.lists.RowAction
import dev.marzahn.gloriana.ui.lists.UserOrderMoves
import dev.marzahn.gloriana.ui.lists.listing
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

class ShortcutButtonsViewModel(
  buttons: ShortcutButtons,
  private val commands: ShortcutCommands,
  sessions: ShortcutSessions,
) : ViewModel() {
  val moves = UserOrderMoves(viewModelScope, buttons, buttons.buttons, ShortcutButton::id)

  val listing: StateFlow<Listing<ShortcutButton>> =
    moves.listing(sessions.storedWork.rowWork).stateIn(viewModelScope, WhileCollected, Listing.Loading)

  val lastDeleted: StateFlow<Deleted?> = commands.deletions.latest

  fun focused(delete: Deleted) = commands.deletions.handled(delete)

  fun retry() = moves.retry()

  fun on(action: RowAction.Delete) = commands.deletes.on(action)
}
