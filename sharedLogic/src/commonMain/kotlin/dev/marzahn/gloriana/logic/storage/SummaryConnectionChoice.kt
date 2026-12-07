package dev.marzahn.gloriana.logic.storage

import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

interface SummaryConnectionChoice {
  fun observeChosen(): Flow<Uuid?>

  suspend fun onConnectionDeleted(deletedId: Uuid, fallback: Uuid?)
}
