package dev.marzahn.gloriana.ui.settings.writing

import androidx.navigation3.runtime.NavKey
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import kotlinx.serialization.Serializable

@Serializable
data object WritingSettingsRoute : NavKey

fun ShellNavigator.openWritingSettingsFromChat() {
  push(WritingSettingsRoute, Destination.Chats)
}
