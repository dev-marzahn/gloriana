package dev.marzahn.gloriana.ui.bulkimport

import dev.marzahn.gloriana.ui.files.FileChoice
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.FullWidthDetailRoute
import dev.marzahn.gloriana.ui.navigation.LibraryKind
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.detailPage
import dev.marzahn.gloriana.ui.navigation.replaceTop
import dev.marzahn.gloriana.ui.navigation.show
import kotlinx.serialization.Serializable

@Serializable
enum class BulkImportOrigin {
  Library,
  Settings,
}

@Serializable
data class BulkImportRoute(val origin: BulkImportOrigin) : FullWidthDetailRoute

internal val BulkZipFileChoice = FileChoice.byExtension(listOf("zip"), several = false)

fun ShellNavigator.openBulkImport(origin: BulkImportOrigin) {
  val destination = when (origin) {
    BulkImportOrigin.Library -> {
      show(Destination.Library)
      showLibraryKind(LibraryKind.Characters)
      Destination.Library
    }
    BulkImportOrigin.Settings -> {
      show(Destination.Settings)
      Destination.Settings
    }
  }
  val route = BulkImportRoute(origin)
  if (detailPage(destination) != route) {
    replaceTop(destination, route)
  }
}
