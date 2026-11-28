package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.settings.LibrarySetting
import dev.marzahn.gloriana.logic.settings.LibrarySettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.serializer

private val StandingPanelOpen = LibrarySetting("chatSettingsPanelOpen", Boolean.serializer())

class ChatPanelChoice(private val settings: LibrarySettings) {
  val open: Flow<Boolean> = settings.observe(StandingPanelOpen).map { it ?: false }

  suspend fun keep(open: Boolean) = settings.write(StandingPanelOpen, open)
}
