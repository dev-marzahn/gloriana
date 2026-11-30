package dev.marzahn.gloriana.ui.personas

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.app.ShippedDefaultsAtStart
import dev.marzahn.gloriana.logic.personas.Persona
import dev.marzahn.gloriana.logic.personas.PersonaLookup
import dev.marzahn.gloriana.logic.personas.PersonaRepository
import dev.marzahn.gloriana.ui.lists.DefaultAndDelete
import dev.marzahn.gloriana.ui.lists.DefaultedListing
import dev.marzahn.gloriana.ui.lists.Deleted
import dev.marzahn.gloriana.ui.lists.Listing
import dev.marzahn.gloriana.ui.lists.UserOrderMoves
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

class PersonasViewModel(
  repository: PersonaRepository,
  private val commands: PersonaCommands,
  lookup: PersonaLookup,
  shippedDefaults: ShippedDefaultsAtStart,
  sessions: PersonaSessions,
) : ViewModel() {
  val onStored: DefaultAndDelete = commands.onStored

  val moves = UserOrderMoves(viewModelScope, repository.order, repository.personas(), Persona::id)

  private val source =
    DefaultedListing(moves, lookup.default(), sessions.storedWork.rowWork, shippedDefaults.written::await)

  val lastDeleted: StateFlow<Deleted?> = commands.deletions.latest

  fun focused(delete: Deleted) = commands.deletions.handled(delete)

  val listing: StateFlow<Listing<Persona>> = source.listing.stateIn(viewModelScope, WhileCollected, Listing.Loading)

  fun retry() = source.retry()
}
