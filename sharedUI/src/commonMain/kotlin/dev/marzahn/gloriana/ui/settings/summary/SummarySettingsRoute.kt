package dev.marzahn.gloriana.ui.settings.summary

import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.FullWidthDetailRoute
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.replaceTop
import kotlinx.serialization.Serializable

@Serializable
data object SummarySettingsRoute : FullWidthDetailRoute

fun ShellNavigator.openSummarySettings() {
  if (current != Destination.Settings) select(Destination.Settings)
  replaceTop(Destination.Settings, SummarySettingsRoute)
}
