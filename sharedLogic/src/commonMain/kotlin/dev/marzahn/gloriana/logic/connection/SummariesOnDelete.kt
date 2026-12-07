package dev.marzahn.gloriana.logic.connection

import kotlin.uuid.Uuid

sealed interface SummariesOnDelete {
  data object Unaffected : SummariesOnDelete

  data class MoveToDefault(val default: String) : SummariesOnDelete

  sealed interface EndOnCurrentChat : SummariesOnDelete

  data object MoveToCurrentChat : EndOnCurrentChat

  data object StayOnCurrentChat : EndOnCurrentChat
}

data class NamedConnection(val id: Uuid, val name: String)

sealed interface SummaryConnectionUse {
  fun onDelete(id: Uuid): SummariesOnDelete

  data object Unknown : SummaryConnectionUse {
    override fun onDelete(id: Uuid): SummariesOnDelete = SummariesOnDelete.Unaffected
  }

  data class Known(val chosen: Uuid?, val default: NamedConnection?) : SummaryConnectionUse {
    override fun onDelete(id: Uuid): SummariesOnDelete = when (chosen) {
      null -> SummariesOnDelete.StayOnCurrentChat
      id -> default?.takeIf { it.id != id }?.let { SummariesOnDelete.MoveToDefault(it.name) }
        ?: SummariesOnDelete.MoveToCurrentChat
      else -> SummariesOnDelete.Unaffected
    }
  }
}
