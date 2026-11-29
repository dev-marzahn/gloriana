package dev.marzahn.gloriana.logic.settings

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class Tab {
  @SerialName("chats")
  Chats,

  @SerialName("library")
  Library,

  @SerialName("settings")
  Settings,
}

sealed interface StartTab {
  data object LastTabUsed : StartTab

  data class Fixed(val tab: Tab) : StartTab

  companion object {
    val Default: StartTab = LastTabUsed

    val choices: List<StartTab> = listOf(LastTabUsed) + Tab.entries.map(::Fixed)

    internal fun fixedOrLastTabUsed(fixed: Tab?): StartTab = fixed?.let(::Fixed) ?: LastTabUsed
  }
}

enum class StartTabFailure { NotChanged, NoStorage }
