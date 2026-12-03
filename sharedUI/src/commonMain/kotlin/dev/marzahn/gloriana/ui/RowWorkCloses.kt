package dev.marzahn.gloriana.ui

import androidx.compose.runtime.Composable
import dev.marzahn.gloriana.ui.connections.ConnectionRoute
import dev.marzahn.gloriana.ui.connections.ConnectionSessions
import dev.marzahn.gloriana.ui.lists.RowWorkClosesWhenHidden
import dev.marzahn.gloriana.ui.lorebooks.EditedLorebook
import dev.marzahn.gloriana.ui.lorebooks.LorebookPart
import dev.marzahn.gloriana.ui.lorebooks.LorebookSessions
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LibraryKind
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.personas.PersonaRoute
import dev.marzahn.gloriana.ui.personas.PersonaSessions
import dev.marzahn.gloriana.ui.presets.PresetPart
import dev.marzahn.gloriana.ui.presets.PresetSessions
import org.koin.compose.koinInject

@Composable
internal fun RowWorkClosesWhenListsHide(navigator: ShellNavigator) {
  RowWorkClosesWhenHidden(
    koinInject<PresetSessions>().storedWork,
    shown = { navigator.showsLibrary(LibraryKind.Presets) },
    openPages = { navigator.stack(Destination.Library).filterIsInstance<PresetPart>().map { it.presetId }.toSet() },
  )
  RowWorkClosesWhenHidden(
    koinInject<PersonaSessions>().storedWork,
    shown = { navigator.showsLibrary(LibraryKind.Personas) },
    openPages = {
      navigator.stack(Destination.Library).filterIsInstance<PersonaRoute.Saved>().map { it.id }.toSet()
    },
  )
  RowWorkClosesWhenHidden(
    koinInject<LorebookSessions>().storedWork,
    shown = { navigator.showsLibrary(LibraryKind.Lorebooks) },
    openPages = {
      navigator.stack(Destination.Library).filterIsInstance<LorebookPart>()
        .map { it.edited }.filterIsInstance<EditedLorebook.Stored>().map { it.id }.toSet()
    },
  )
  RowWorkClosesWhenHidden(
    koinInject<ConnectionSessions>().storedWork,
    shown = { navigator.current == Destination.Settings },
    openPages = {
      Destination.entries.flatMap(navigator::stack)
        .filterIsInstance<ConnectionRoute.Saved>()
        .map { it.id }
        .toSet()
    },
  )
}

private fun ShellNavigator.showsLibrary(kind: LibraryKind): Boolean =
  current == Destination.Library && libraryKind == kind
