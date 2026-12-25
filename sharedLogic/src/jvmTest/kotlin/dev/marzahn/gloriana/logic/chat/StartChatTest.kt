package dev.marzahn.gloriana.logic.chat

import dev.marzahn.gloriana.logic.characters.ChatsOfDeletedCharacter
import dev.marzahn.gloriana.logic.connection.draft
import dev.marzahn.gloriana.logic.debug.RenderingFixtures
import dev.marzahn.gloriana.logic.lorebook.ChatCast
import dev.marzahn.gloriana.logic.presets.StoredPreset
import dev.marzahn.gloriana.logic.prompt.ChatInPrompt
import dev.marzahn.gloriana.logic.prompt.PromptAsk
import dev.marzahn.gloriana.logic.prompt.PromptAssembly
import dev.marzahn.gloriana.logic.prompt.PromptSource
import dev.marzahn.gloriana.logic.prompt.lengthCounter
import dev.marzahn.gloriana.logic.prompt.macros.fixedMoments
import dev.marzahn.gloriana.logic.prompt.target
import dev.marzahn.gloriana.logic.settings.ChatsOnDelete
import dev.marzahn.gloriana.logic.settings.MakeDefaultResult
import dev.marzahn.gloriana.logic.template.ejs.ejsInTests
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class StartChatTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun aChatStartsWithTheDefaultConnectionPersonaAndPresetAndTheGreetingAsItsFirstMessage() = runTest {
    ChatLibrary(directory).use { library ->
      val connection = library.connections.created(draft())
      assertEquals(MakeDefaultResult.Made, library.connections.repository.makeDefault(connection.id))
      val ada = library.character()
      val newChat = library.newChat(ada)

      val chat = library.started(newChat)

      assertEquals(
        Chat(chat.id, "Ada", listOf(ada.id), newChat.personaId, newChat.presetId, connection.id),
        chat,
      )
      val greeting = library.messages(chat.id).single()
      assertEquals(
        ChatMessage(
          id = greeting.id,
          position = 0,
          role = MessageRole.Character,
          speakingCharacterId = ada.id,
          hidden = false,
          shown = Swipe(greeting.shown.id, 0, "Hello, User. I am Ada.", reasoning = "", SwipeEnd.Complete),
          swipeCount = 1,
          failedNewSwipe = null,
        ),
        greeting,
      )
    }
  }

  @Test
  fun aChatStartsWithNoConnectionWhenNoneIsTheDefault() = runTest {
    ChatLibrary(directory).use { library ->
      val chat = library.started(library.newChat(library.character()))

      assertNull(chat.connectionId)
    }
  }

  @Test
  fun theNameMacrosAreFilledInAnyCaseWithTheCharactersNameAndThePersonasName() = runTest {
    ChatLibrary(directory).use { library ->
      val ada = library.character(firstMessage = "{{CHAR}} waves at {{User}}; {{char}} smiles.")

      val chat = library.started(library.newChat(ada))

      assertEquals("Ada waves at User; Ada smiles.", library.messages(chat.id).single().shown.text)
    }
  }

  @Test
  fun anEmptyGreetingStartsAChatWithNoMessages() = runTest {
    ChatLibrary(directory).use { library ->
      val chat = library.started(library.newChat(library.character(firstMessage = "")))

      assertEquals(emptyList(), library.messages(chat.id))
    }
  }

  @Test
  fun anAlternateGreetingCanOpenTheChat() = runTest {
    ChatLibrary(directory).use { library ->
      val ada = library.character(alternateGreetings = listOf("First other.", "Second other, {{user}}."))

      val chat = library.started(library.newChat(ada).copy(greeting = Greeting.Alternate(1)))

      assertEquals("Second other, User.", library.messages(chat.id).single().shown.text)
    }
  }

  @Test
  fun eachSettingThatIsGoneRefusesTheStartAndStoresNoChat() = runTest {
    ChatLibrary(directory).use { library ->
      val newChat = library.newChat(library.character())
      val refusals = mapOf(
        newChat.copy(characterId = Uuid.random()) to StartChatResult.CharacterGone,
        newChat.copy(personaId = Uuid.random()) to StartChatResult.PersonaGone,
        newChat.copy(greeting = Greeting.Alternate(0)) to StartChatResult.GreetingGone,
        newChat.copy(presetId = Uuid.random()) to StartChatResult.PresetGone,
        newChat.copy(connectionId = Uuid.random()) to StartChatResult.ConnectionGone,
      )

      refusals.forEach { (chat, refused) -> assertEquals(refused, library.repository.start(chat)) }
      assertEquals(ChatsOnDelete.None, library.personas.repository.chatsOnDelete(newChat.personaId))
    }
  }

  @Test
  fun aCharacterThatCantBeReadRefusesTheStartAsUnreadableAndStoresNoChat() = runTest {
    ChatLibrary(directory).use { library ->
      val newChat = library.newChat(library.character())
      library.makeUnreadable(newChat.characterId)

      assertEquals(StartChatResult.CharacterUnreadable, library.repository.start(newChat))

      assertEquals(ChatsOnDelete.None, library.personas.repository.chatsOnDelete(newChat.personaId))
    }
  }

  @Test
  fun aStartThatFailsPartWayStoresNeitherTheChatNorItsGreeting() = runTest {
    ChatLibrary(directory).use { library ->
      val newChat = library.newChat(library.character())
      library.faults.failing = ChatWritePoint.StartGreetingWritten

      assertEquals(StartChatResult.Failed, library.repository.start(newChat))

      assertEquals(ChatsOnDelete.None, library.presets.repository.chatsOnDelete(newChat.presetId))
    }
  }

  @Test
  fun aStartThatFailsPartWayKeepsNoneOfItsGreetingsVariables() = runTest {
    ChatLibrary(directory).use { library ->
      val newChat = library.newChat(library.character(firstMessage = "{{incglobalvar::visits}}Hello."))
      library.faults.failing = ChatWritePoint.StartGreetingWritten

      assertEquals(StartChatResult.Failed, library.repository.start(newChat))

      assertEquals(emptyMap(), library.variables.global())
    }
  }

  @Test
  fun ejsWithMacrosFixtureGreetingRendersEjsBeforeMacrosAndAppearsRenderedInNextPrompt() = runTest {
    ChatLibrary(directory).use { library ->
      val fixture = RenderingFixtures.byName("ejs-with-macros")
      val golden = RenderingFixtures.golden("ejs-with-macros")
      val data = fixture.card.getValue("data").jsonObject
      val character = library.character(
        name = data.getValue("name").jsonPrimitive.content,
        firstMessage = data.getValue("first_mes").jsonPrimitive.content,
        description = data.getValue("description").jsonPrimitive.content,
      )

      val chat = library.started(library.newChat(character))
      val greeting = library.messages(chat.id).single()

      assertEquals(golden.greetingText, greeting.shown.text)
      assertFalse("<%" in greeting.shown.text)
      assertFalse("{{" in greeting.shown.text)
      assertFalse(library.greetingEjsChecker.hasError(greeting.shown.text, chat))

      val preset = (library.presets.repository.preset(chat.presetId).first() as StoredPreset.Readable).preset.content
      val persona = checkNotNull(library.personas.prompts.persona(chat.personaId))
      val userMessage = ChatMessage(
        id = Uuid.random(),
        position = 1,
        role = MessageRole.User,
        speakingCharacterId = null,
        hidden = false,
        shown = Swipe(Uuid.random(), 0, "Hello", "", SwipeEnd.Complete),
        swipeCount = 1,
        failedNewSwipe = null,
      )
      val source = PromptSource(
        character = character.fields,
        characterPronouns = character.pronouns,
        persona = persona,
        preset = preset,
        lorebooks = emptyList(),
        cast = ChatCast.of(setOf(character.id), emptySet()),
      )
      val assembled = PromptAssembly(lengthCounter(), ejsInTests).assemble(
        source = source,
        chat = ChatInPrompt(chat.id, listOf(greeting, userMessage), library.variables.inChat(chat.id)),
        ask = PromptAsk.NextReply,
        moment = fixedMoments.now(),
        target = target(Int.MAX_VALUE),
      )
      val sentTexts = assembled.sections.map { it.section.text }
      assertTrue(sentTexts.any { golden.greetingText in it }, "expected rendered greeting in prompt: $sentTexts")
      assertTrue(sentTexts.none { "<%" in it || "{{" in it }, "raw EJS or macro leaked into prompt: $sentTexts")
    }
  }

  @Test
  fun brokenEjsFixtureGreetingStaysAsWrittenAndRecordsAnEjsErrorUntilEdited() = runTest {
    ChatLibrary(directory).use { library ->
      val fixture = RenderingFixtures.byName("broken-ejs")
      val golden = RenderingFixtures.golden("broken-ejs")
      val data = fixture.card.getValue("data").jsonObject
      val character = library.character(
        name = data.getValue("name").jsonPrimitive.content,
        firstMessage = data.getValue("first_mes").jsonPrimitive.content,
        description = data.getValue("description").jsonPrimitive.content,
      )

      val chat = library.started(library.newChat(character))
      val greeting = library.messages(chat.id).single()

      assertEquals(golden.greetingText, greeting.shown.text)
      assertTrue(library.greetingEjsChecker.hasError(greeting.shown.text, chat))

      val recalled = assertIs<RecallResult.Recalled>(library.messageActions.recall(chat.id, greeting.id))
      assertEquals(MessageActionResult.Done, library.messageActions.undoRecall(recalled.undo))
      val restored = library.messages(chat.id).single()
      assertTrue(library.greetingEjsChecker.hasError(restored.shown.text, chat))

      assertEquals(MessageActionResult.Done, library.messageActions.editMessage(restored.id, "Fixed greeting."))
      val edited = library.messages(chat.id).single()
      assertFalse(library.greetingEjsChecker.hasError(edited.shown.text, chat))
    }
  }

  @Test
  fun aCharacterDeletedBetweenOpeningAndInsertRefusesAsCharacterGone() = runTest {
    ChatLibrary(directory).use { library ->
      val ada = library.character()
      val newChat = library.newChat(ada)

      val result = library.chatWrites.start(
        chat = newChat,
        opening = { chat, chatId ->
          val opened = library.chatOpenings.opening(chat, chatId)
          library.characters.deletes.delete(ada.id, ChatsOfDeletedCharacter.Keep)
          opened
        },
        refusal = library.chatOpenings::refusal,
      )

      assertEquals(StartChatResult.CharacterGone, result)
      assertEquals(ChatsOnDelete.None, library.personas.repository.chatsOnDelete(newChat.personaId))
    }
  }
}
