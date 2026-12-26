package dev.marzahn.gloriana.ui.settings.summary

import androidx.compose.runtime.mutableStateOf
import dev.marzahn.gloriana.ui.chats.ChatRoute
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LibraryKind
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.UnsavedPage
import dev.marzahn.gloriana.ui.navigation.replaceTop
import dev.marzahn.gloriana.ui.settings.shortcuts.ShortcutButtonsRoute
import dev.marzahn.gloriana.ui.summary.openSummary
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.uuid.Uuid

class SummarySettingsRouteTest {
  private val chatId = Uuid.random()

  private val navigator = ShellNavigator(
    Destination.entries.associateWith { mutableListOf(it.root) },
    mutableStateOf(Destination.Chats),
    mutableStateOf(LibraryKind.Characters),
  ).apply {
    replaceTop(Destination.Settings, ShortcutButtonsRoute)
    push(ChatRoute(chatId))
  }

  private fun assertBackReturnsHereWithSettingsUntouched(open: () -> Unit) {
    val chats = navigator.stack(Destination.Chats).toList()
    val settings = navigator.stack(Destination.Settings).toList()

    open()

    val shown = assertIs<SummarySettingsRoute>(navigator.stack(navigator.current).last())
    assertEquals(settings, navigator.stack(Destination.Settings))
    navigator.pop(shown.from.destination)
    assertEquals(Destination.Chats, navigator.current)
    assertEquals(chats, navigator.stack(Destination.Chats))
  }

  @Test
  fun `back from settings opened on the Summary returns to the Summary`() {
    navigator.openSummary(chatId)
    assertBackReturnsHereWithSettingsUntouched { navigator.openSummarySettingsFromSummary() }
  }

  @Test
  fun `back from settings opened on a chat's warning returns to that chat`() {
    assertBackReturnsHereWithSettingsUntouched { navigator.openSummarySettingsFromChat() }
  }

  @Test
  fun `the same unsaved settings open from Settings and from a chat are named once when quitting`() {
    listOf(SummarySettingsFrom.Settings, SummarySettingsFrom.Chat).forEach { from ->
      navigator.unsaved.guard(SummarySettingsRoute(from)) { UnsavedPage("", "", "Summary settings") {} }
    }
    assertEquals(listOf("Summary settings"), navigator.unsavedPages.map { it.quittingName })
  }
}
