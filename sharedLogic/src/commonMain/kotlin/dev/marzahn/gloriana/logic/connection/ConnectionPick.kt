package dev.marzahn.gloriana.logic.connection

import kotlin.uuid.Uuid

sealed interface ConnectionPick {
  data object CurrentChat : ConnectionPick

  data class Chosen(val id: Uuid) : ConnectionPick

  val chosenId: Uuid?
    get() = (this as? Chosen)?.id

  fun resolve(chatConnectionId: Uuid?): Uuid? = when (this) {
    CurrentChat -> chatConnectionId
    is Chosen -> id
  }

  companion object {
    fun fromStored(id: Uuid?): ConnectionPick = if (id == null) CurrentChat else Chosen(id)
  }
}
