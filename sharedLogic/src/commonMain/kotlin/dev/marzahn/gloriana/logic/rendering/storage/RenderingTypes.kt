package dev.marzahn.gloriana.logic.rendering.storage

enum class RenderingTier {
  Native,
  Web,
}

sealed interface BlockKind {
  data object Reasoning : BlockKind

  data class Html(val summary: String) : BlockKind
}
