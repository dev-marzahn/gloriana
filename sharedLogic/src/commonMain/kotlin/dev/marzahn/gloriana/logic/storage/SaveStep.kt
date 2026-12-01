package dev.marzahn.gloriana.logic.storage

import kotlin.uuid.Uuid

internal fun interface SaveStep {
  suspend fun inSaveOf(id: Uuid)

  companion object {
    val None = SaveStep {}
  }
}
