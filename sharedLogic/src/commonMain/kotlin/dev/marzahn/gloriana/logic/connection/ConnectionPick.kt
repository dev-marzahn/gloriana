package dev.marzahn.gloriana.logic.connection

import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
sealed interface ConnectionPick {
  @Serializable
  data object CurrentChat : ConnectionPick

  @Serializable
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
