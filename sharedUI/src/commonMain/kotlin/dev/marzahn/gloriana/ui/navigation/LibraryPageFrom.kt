package dev.marzahn.gloriana.ui.navigation

import androidx.compose.runtime.Composable
import dev.marzahn.gloriana.ui.components.BackButtonShown
import dev.marzahn.gloriana.ui.components.PageBack
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.back_to_chat
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

enum class LibraryPageFrom(val destination: Destination) {
  Library(Destination.Library),
  Chat(Destination.Chats),
  ;

  @Composable
  fun back(libraryLabel: StringResource, onBack: () -> Unit): PageBack = when (this) {
    Library -> PageBack(stringResource(libraryLabel), onBack)
    Chat -> PageBack(stringResource(Res.string.back_to_chat), onBack, BackButtonShown.OnEveryWidth)
  }
}
