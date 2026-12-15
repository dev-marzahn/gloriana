package dev.marzahn.gloriana.logic.favourites

enum class FavouriteKind {
  Character,
  Persona,
  Lorebook,
}

sealed interface FavouriteToggleResult {
  data class Updated(val favourite: Boolean) : FavouriteToggleResult

  data object Gone : FavouriteToggleResult
}
