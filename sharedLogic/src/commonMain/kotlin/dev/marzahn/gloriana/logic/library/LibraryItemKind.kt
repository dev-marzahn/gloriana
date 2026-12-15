package dev.marzahn.gloriana.logic.library

enum class LibraryItemKind(internal val stored: String) {
  Character("character"),
  Persona("persona"),
  Lorebook("lorebook"),
  Preset("preset"),
  ;

  internal companion object {
    private val byStored = entries.associateBy { it.stored }

    fun fromStored(stored: String): LibraryItemKind =
      requireNotNull(byStored[stored]) { "Unknown library item kind: $stored" }
  }
}
