package dev.marzahn.gloriana.ui.tasks

import dev.marzahn.gloriana.ui.characters.CharacterImports
import dev.marzahn.gloriana.ui.characters.openQuestion
import dev.marzahn.gloriana.ui.characters.showLibrary
import dev.marzahn.gloriana.ui.chats.openChat
import dev.marzahn.gloriana.ui.chats.showChats
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import kotlinx.coroutines.channels.Channel

class NoticeTaps(private val imports: CharacterImports) {
  private val taps = Channel<NoticeTap>(Channel.CONFLATED)

  fun tapped(tap: NoticeTap) {
    taps.trySend(tap)
  }

  suspend fun openWhileShown(navigator: ShellNavigator) {
    for (tap in taps) open(tap, navigator)
  }

  private fun open(tap: NoticeTap, navigator: ShellNavigator) = when (tap) {
    NoticeTap.App -> Unit
    is NoticeTap.Chat -> navigator.openChat(tap.id)
    NoticeTap.Chats -> navigator.showChats()
    NoticeTap.Characters -> navigator.showLibrary()
    NoticeTap.ImportQuestion -> imports.openQuestion(navigator)
  }
}
