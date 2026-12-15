package dev.marzahn.gloriana.ui.state

import dev.marzahn.gloriana.ui.components.markedDefaultId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlin.uuid.Uuid

data class DefaultMarked<T>(val row: T, val isDefault: Boolean, val showDefaultMark: Boolean)

data class DefaultIds(val defaultId: Uuid?, val markedId: Uuid?)

fun <T : Any> Flow<T?>.markedDefaultWhen(id: Uuid, defaults: Flow<DefaultIds>): Flow<DefaultMarked<T>?> =
  combine(this, defaults) { row, ids ->
    row?.let {
      DefaultMarked(
        row = it,
        isDefault = ids.defaultId == id,
        showDefaultMark = ids.markedId == id,
      )
    }
  }

fun <S> defaultIdsOf(
  all: Flow<List<S>>,
  default: Flow<Uuid?>,
  id: (S) -> Uuid,
  name: (S) -> String,
): Flow<DefaultIds> = combine(all, default) { items, defaultId ->
  DefaultIds(defaultId, items.markedDefaultId(defaultId, id, name))
}
