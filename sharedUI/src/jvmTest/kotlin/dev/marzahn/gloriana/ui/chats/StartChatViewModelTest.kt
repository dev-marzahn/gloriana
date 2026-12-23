package dev.marzahn.gloriana.ui.chats

import androidx.room.execSQL
import androidx.room.useWriterConnection
import dev.marzahn.gloriana.logic.characters.CharacterDeletes
import dev.marzahn.gloriana.logic.characters.ChatsOfDeletedCharacter
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.Greeting
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.personas.PersonaFields
import dev.marzahn.gloriana.logic.personas.PersonaRepository
import dev.marzahn.gloriana.logic.personas.PersonaSaveResult
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.MoveResult
import dev.marzahn.gloriana.logic.storage.Place
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.start_chat_character_deleted
import dev.marzahn.gloriana.ui.resources.start_chat_character_unreadable
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.importedCharacter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.jetbrains.compose.resources.getString
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalCoroutinesApi::class)
class StartChatViewModelTest {
  @BeforeTest
  fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

  @AfterTest
  fun reset() = Dispatchers.resetMain()

  private suspend fun CoroutineScope.openedSheet(library: LiveLibrary, characterId: Uuid): StartChatViewModel {
    val sheet = library.viewModel<StartChatViewModel>()
    launch(Dispatchers.Main) { sheet.state.collect {} }
    sheet.open(characterId)
    sheet.ready()
    return sheet
  }

  private fun CoroutineScope.nextOutcome(sheet: StartChatViewModel): Deferred<StartOutcome> =
    async(start = CoroutineStart.UNDISPATCHED) { withTimeout(WAIT_MILLIS) { sheet.outcome.first() } }

  private suspend fun StartChatViewModel.ready(
    until: (StartChatState.Ready) -> Boolean = { true },
  ): StartChatState.Ready = withTimeout(WAIT_MILLIS) {
    state.filterIsInstance<StartChatState.Ready>().first(until)
  }

  @Test
  fun theSheetOpensWithTheDefaultsPickedAndEveryGreeting() = LiveLibrary.use { library ->
    runBlocking {
      val id = library.importedCharacter("Ada", alternateGreetings = listOf("Back again?"))
      val connection = library.created("Work")
      val sheet = openedSheet(library, id)

      val ready = sheet.ready()
      val defaults = library.koin.get<ChatRepository>().newChatDefaults()
      assertEquals(StartPicks(Picks(defaults.personaId, defaults.presetId, connection.id)), ready.picks)
      assertEquals(listOf("Hello, {{user}}.", "Back again?"), ready.character.greetings)
      assertEquals(true, ready.canStart)
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun openingTheSameCharacterAgainKeepsWhatWasPicked() = LiveLibrary.use { library ->
    runBlocking {
      val id = library.importedCharacter("Ada", alternateGreetings = listOf("Back again?"))
      val sheet = openedSheet(library, id)
      sheet.pickGreeting(Greeting.Alternate(0))
      sheet.ready { it.picks.greeting == Greeting.Alternate(0) }

      sheet.open(id)

      assertEquals(Greeting.Alternate(0), sheet.ready().picks.greeting)
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun openingTheSameCharacterAfterAStartBeginsAFreshSheet() = LiveLibrary.use { library ->
    runBlocking {
      val id = library.importedCharacter("Ada", alternateGreetings = listOf("Back again?"))
      val sheet = openedSheet(library, id)
      val outcome = nextOutcome(sheet)
      sheet.pickGreeting(Greeting.Alternate(0))
      sheet.ready { it.picks.greeting == Greeting.Alternate(0) }
      sheet.start()
      assertIs<StartOutcome.Started>(outcome.await())
      withTimeout(WAIT_MILLIS) { sheet.state.first { it == StartChatState.Loading } }

      sheet.open(id)

      val reopened = sheet.ready { it.canStart }
      assertEquals(Greeting.First, reopened.picks.greeting)
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun startStartsTheChatWithThePickedGreeting() = LiveLibrary.use { library ->
    runBlocking {
      val id = library.importedCharacter("Ada", alternateGreetings = listOf("Back again?"))
      val sheet = openedSheet(library, id)
      val outcome = nextOutcome(sheet)

      sheet.pickGreeting(Greeting.Alternate(0))
      sheet.ready { it.picks.greeting == Greeting.Alternate(0) }
      sheet.start()

      val started = assertIs<StartOutcome.Started>(outcome.await())
      assertNotNull(library.koin.get<ChatRepository>().chat(started.chatId).first())
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun thePickersListPersonasAndConnectionsInTheOrderTheUserSet() = LiveLibrary.use { library ->
    runBlocking {
      val id = library.importedCharacter("Ada")
      val personas = library.koin.get<PersonaRepository>()
      val wren =
        assertIs<PersonaSaveResult.Saved>(personas.create(Uuid.random(), PersonaFields("Wren"), folderId = null)).id
      val alpha = library.created("Alpha")
      val beta = library.created("Beta")
      val sheet = openedSheet(library, id)
      val defaultPersona = checkNotNull(sheet.ready().picks.ids.personaId)

      assertEquals(MoveResult.Moved, personas.order.move(wren, Place.Before(defaultPersona)))
      val connections = library.koin.get<ConnectionRepository>()
      assertEquals(MoveResult.Moved, connections.order.move(beta.id, Place.Before(alpha.id)))

      sheet.ready { state ->
        state.lists.of(PickerKind.Persona).map { it.id } == listOf(wren, defaultPersona) &&
          state.lists.of(PickerKind.Connection).map { it.name } == listOf("Beta", "Alpha")
      }
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun aPickedPersonaDeletedBeforeStartIsNamedAndTheDefaultPickedAgain()= LiveLibrary.use { library ->
    runBlocking {
      val id = library.importedCharacter("Ada")
      val personas = library.koin.get<PersonaRepository>()
      val wren =
        assertIs<PersonaSaveResult.Saved>(personas.create(Uuid.random(), PersonaFields("Wren"), folderId = null)).id
      val sheet = openedSheet(library, id)
      val defaultPersona = sheet.ready().picks.ids.personaId

      sheet.pick(PickerKind.Persona, wren)
      sheet.ready { state -> state.lists.picked(PickerKind.Persona, state.picks.ids)?.name == "Wren" }
      personas.delete(wren)
      sheet.ready { state -> state.lists.of(PickerKind.Persona).none { it.id == wren } }
      sheet.start()

      val noted = sheet.ready { it.note != null }
      assertEquals(StartNote.PickedGone(PickerKind.Persona, "Wren", defaultPicked = true), noted.note)
      assertEquals(defaultPersona, noted.picks.ids.personaId)
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun theCharacterDeletedWhileShownClosesTheSheetAndSaysSo() = LiveLibrary.use { library ->
    runBlocking {
      val id = library.importedCharacter("Ada")
      val sheet = openedSheet(library, id)
      val outcome = nextOutcome(sheet)
      val message = async { withTimeout(WAIT_MILLIS) { library.koin.get<AppMessages>().messages.first() } }

      library.koin.get<CharacterDeletes>().delete(id, ChatsOfDeletedCharacter.Keep)

      assertEquals(StartOutcome.Closed, outcome.await())
      assertEquals(getString(Res.string.start_chat_character_deleted, "Ada"), message.await().text)
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun aCharacterThatCantBeReadClosesTheSheetAndSaysSo() = LiveLibrary.use { library ->
    runBlocking {
      val id = library.importedCharacter("Ada")
      makeUnreadable(library, id)
      val sheet = library.viewModel<StartChatViewModel>()
      launch(Dispatchers.Main) { sheet.state.collect {} }
      val outcome = nextOutcome(sheet)
      val message = async { withTimeout(WAIT_MILLIS) { library.koin.get<AppMessages>().messages.first() } }

      sheet.open(id)

      assertEquals(StartOutcome.Closed, outcome.await())
      assertEquals(getString(Res.string.start_chat_character_unreadable, "Ada"), message.await().text)
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun theCharacterTurningUnreadableWhileShownClosesTheSheetAndSaysSo() = LiveLibrary.use { library ->
    runBlocking {
      val id = library.importedCharacter("Ada")
      val sheet = openedSheet(library, id)
      val outcome = nextOutcome(sheet)
      val message = async { withTimeout(WAIT_MILLIS) { library.koin.get<AppMessages>().messages.first() } }

      makeUnreadable(library, id)

      assertEquals(StartOutcome.Closed, outcome.await())
      assertEquals(getString(Res.string.start_chat_character_unreadable, "Ada"), message.await().text)
      coroutineContext.cancelChildren()
    }
  }

  private suspend fun makeUnreadable(library: LiveLibrary, id: Uuid) =
    library.koin.get<GlorianaDatabase>().useWriterConnection {
      it.execSQL("UPDATE characters SET avatarHash = 'not a hash' WHERE id = X'${id.toHexString()}'")
    }
}
