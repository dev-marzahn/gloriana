package dev.marzahn.gloriana.ui.settings.shortcuts

import androidx.navigation3.runtime.NavKey
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.FullWidthDetailRoute
import dev.marzahn.gloriana.ui.navigation.Opening
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.replaceTop
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
data object ShortcutButtonsRoute : NavKey

@Serializable
sealed interface ShortcutButtonRoute : FullWidthDetailRoute {
  @Serializable
  data class Saved(val id: Uuid) : ShortcutButtonRoute

  @Serializable
  data class New(val opening: Opening) : ShortcutButtonRoute
}

fun ShellNavigator.openShortcutButtons() {
  if (current != Destination.Settings) select(Destination.Settings)
  replaceTop(Destination.Settings, ShortcutButtonsRoute)
}

internal fun ShellNavigator.openShortcutButton(id: Uuid) = push(ShortcutButtonRoute.Saved(id), Destination.Settings)

internal fun ShellNavigator.createShortcutButton(ids: IdFactory) =
  push(ShortcutButtonRoute.New(Opening.fresh(ids)), Destination.Settings)
