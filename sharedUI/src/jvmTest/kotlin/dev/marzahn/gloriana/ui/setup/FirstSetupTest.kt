package dev.marzahn.gloriana.ui.setup

import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.NewChat
import dev.marzahn.gloriana.logic.chat.StartChatResult
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.setup_end_not_saved
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.importedCharacter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

private const val WAIT_MILLIS = 10_000L

class FirstSetupTest {
  private fun LiveLibrary.decidedGate(): SetupGate = runBlocking {
    withTimeout(WAIT_MILLIS) { koin.get<FirstSetup>().gate.first { it != SetupGate.Checking } }
  }

  @Test
  fun aFreshLibraryShowsTheSetup() = LiveLibrary.use(firstSetupShown = true) { library ->
    assertEquals(SetupGate.Shown, library.decidedGate())
  }

  @Test
  fun anEndedSetupStaysEndedAfterARestart() = LiveLibrary.use(firstSetupShown = true) { library ->
    assertEquals(SetupGate.Shown, library.decidedGate())

    val written = library.koin.get<FirstSetup>().end()
    assertEquals(SetupGate.Ended, library.koin.get<FirstSetup>().gate.value)
    runBlocking { written.join() }

    library.restart()
    assertEquals(SetupGate.Ended, library.decidedGate())
  }

  @Test
  fun anEndThatCannotBeSavedSaysSo() = LiveLibrary.use(firstSetupShown = true) { library ->
    assertEquals(SetupGate.Shown, library.decidedGate())
    library.refuseChangesTo("library_settings")

    runBlocking { library.koin.get<FirstSetup>().end().join() }

    val message = runBlocking { withTimeout(WAIT_MILLIS) { library.koin.get<AppMessages>().messages.first() } }
    assertEquals(runBlocking { getString(Res.string.setup_end_not_saved) }, message.text)
  }

  @Test
  fun aLibraryWithAChatSkipsTheSetup() = LiveLibrary.use(firstSetupShown = true) { library ->
    runBlocking {
      val chats = library.koin.get<ChatRepository>()
      val defaults = chats.newChatDefaults()
      val chat = NewChat(
        library.importedCharacter("Ada"),
        checkNotNull(defaults.personaId),
        checkNotNull(defaults.presetId),
        defaults.connectionId,
      )
      assertIs<StartChatResult.Started>(chats.start(chat))
    }

    assertEquals(SetupGate.Ended, library.decidedGate())
  }

  @Test
  fun anUnreadableLibraryDoesNotHoldTheAppInTheSetup() = LiveLibrary.use(firstSetupShown = true) { library ->
    library.makeUnreadable("library_settings")

    assertEquals(SetupGate.Ended, library.decidedGate())
  }
}
