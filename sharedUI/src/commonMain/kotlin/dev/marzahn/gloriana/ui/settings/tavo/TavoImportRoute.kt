package dev.marzahn.gloriana.ui.settings.tavo

import dev.marzahn.gloriana.ui.files.FileChoice
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.FullWidthDetailRoute
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.detailPage
import dev.marzahn.gloriana.ui.navigation.replaceTop
import dev.marzahn.gloriana.ui.navigation.show
import kotlinx.serialization.Serializable

@Serializable
data object TavoImportRoute : FullWidthDetailRoute

internal val TavoBackupFileChoice = FileChoice.byExtension(listOf("tbk"), several = false)

fun ShellNavigator.openTavoImport() {
  show(Destination.Settings)
  if (detailPage(Destination.Settings) != TavoImportRoute) {
    replaceTop(Destination.Settings, TavoImportRoute)
  }
}
