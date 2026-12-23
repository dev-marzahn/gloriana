package dev.marzahn.gloriana.ui.folders

import dev.marzahn.gloriana.logic.app.fallingBackTo
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class)
internal fun <T> Flow<Uuid?>.readOfStoredItem(whenNotStored: T, read: (Uuid) -> Flow<T>): Flow<T> =
  distinctUntilChanged().flatMapLatest { id ->
    if (id == null) flowOf(whenNotStored) else read(id).fallingBackTo(whenNotStored)
  }
