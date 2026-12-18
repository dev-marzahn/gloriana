package dev.marzahn.gloriana.ui.settings.writing

import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.FullWidthDetailRoute
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import kotlinx.serialization.Serializable

@Serializable
data object WritingSettingsRoute : FullWidthDetailRoute

fun ShellNavigator.openWritingSettingsFromChat() {
  push(WritingSettingsRoute, Destination.Chats)
}
