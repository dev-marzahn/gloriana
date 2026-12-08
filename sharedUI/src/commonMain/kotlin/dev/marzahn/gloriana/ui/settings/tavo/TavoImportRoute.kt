package dev.marzahn.gloriana.ui.settings.tavo

import androidx.navigation3.runtime.NavKey
import dev.marzahn.gloriana.ui.files.FileChoice
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.detailPage
import dev.marzahn.gloriana.ui.navigation.replaceTop
import kotlinx.serialization.Serializable

@Serializable
data object TavoImportRoute : NavKey

internal val TavoBackupFileChoice = FileChoice.byExtension(listOf("tbk"), several = false)

fun ShellNavigator.openTavoImport() {
  if (current == Destination.Settings && detailPage(Destination.Settings) == TavoImportRoute) return
  select(Destination.Settings)
  if (detailPage(Destination.Settings) != TavoImportRoute) {
    replaceTop(Destination.Settings, TavoImportRoute)
  }
}
