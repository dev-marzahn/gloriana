package dev.marzahn.gloriana.logic.tags

sealed interface TagChange {
  data object Keep : TagChange

  data class Replace(val names: List<String>) : TagChange
}
