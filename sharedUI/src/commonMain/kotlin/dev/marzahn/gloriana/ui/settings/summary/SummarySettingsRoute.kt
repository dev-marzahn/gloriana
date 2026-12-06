package dev.marzahn.gloriana.ui.settings.summary

import androidx.navigation3.runtime.NavKey
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.replaceTop
import kotlinx.serialization.Serializable

@Serializable
data object SummarySettingsRoute : NavKey

fun ShellNavigator.openSummarySettings() {
  if (current != Destination.Settings) select(Destination.Settings)
  replaceTop(Destination.Settings, SummarySettingsRoute)
}
