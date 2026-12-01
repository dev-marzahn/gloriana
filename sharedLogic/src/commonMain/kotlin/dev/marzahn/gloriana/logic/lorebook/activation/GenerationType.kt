package dev.marzahn.gloriana.logic.lorebook.activation

enum class GenerationType(internal val trigger: String) {
  Normal("normal"),
  Swipe("swipe"),
  Continue("continue"),
  Impersonate("impersonate"),
}
