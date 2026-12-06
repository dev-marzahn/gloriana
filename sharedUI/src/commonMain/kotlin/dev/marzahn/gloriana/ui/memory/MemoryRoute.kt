package dev.marzahn.gloriana.ui.memory

import androidx.navigation3.runtime.NavKey
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.replaceTop
import dev.marzahn.gloriana.ui.settings.summary.SummarySettingsRoute
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
data class MemoryRoute(val chatId: Uuid) : NavKey

fun ShellNavigator.openMemory(chatId: Uuid) {
  push(MemoryRoute(chatId), Destination.Chats)
}

internal fun ShellNavigator.openSummarySettings() {
  if (current != Destination.Settings) select(Destination.Settings)
  replaceTop(Destination.Settings, SummarySettingsRoute)
}
