package dev.marzahn.gloriana.logic.search

import androidx.room.Room
import dev.marzahn.gloriana.logic.characters.CharacterNote
import dev.marzahn.gloriana.logic.characters.NoteRole
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.characters.storage.CharacterEntity
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.SwipeState
import dev.marzahn.gloriana.logic.chat.storage.ChatCharacterEntity
import dev.marzahn.gloriana.logic.chat.storage.ChatEntity
import dev.marzahn.gloriana.logic.chat.storage.MessageEntity
import dev.marzahn.gloriana.logic.chat.storage.SwipeEntity
import dev.marzahn.gloriana.logic.personas.storage.PersonaEntity
import dev.marzahn.gloriana.logic.presets.storage.PresetEntity
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.storage.buildGlorianaDatabase
import dev.marzahn.gloriana.logic.summary.storage.SnippetEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class ChatSearchTest {
  @TempDir
  lateinit var tempDir: Path

  @Test
  fun activeSearchUpdatesWhenChatTitleOrSummaryChanges() = runTest {
    val database = Room.databaseBuilder<GlorianaDatabase>(
      name = tempDir.resolve("chats-live.db").toString(),
    ).buildGlorianaDatabase()
    try {
      val chatId = seedSingleChat(database)
      val chatSearch = ChatSearch(database, database.searchDao())

      val titleResults = MutableStateFlow<List<ChatSearchHit>?>(null)
      val titleJob = backgroundScope.launch(Dispatchers.Default) {
        chatSearch.chats(ChatSearchQuery(text = "starlightharbor")).collect { titleResults.value = it }
      }
      assertEquals(
        emptyList(),
        withContext(Dispatchers.Default) { withTimeout(5_000L) { titleResults.filterNotNull().first() } },
      )

      database.chatDao().setTitle(chatId, "StarlightHarbor Watch", now = 20_000L)
      val renamedHits = withContext(Dispatchers.Default) {
        withTimeout(5_000L) {
          titleResults.filterNotNull().first { hits ->
            hits.any { it.chat.id == chatId && it.chat.title == "StarlightHarbor Watch" }
          }
        }
      }
      assertEquals(listOf(chatId), renamedHits.map { it.chat.id })
      titleJob.cancel()

      val summaryResults = MutableStateFlow<List<ChatSearchHit>?>(null)
      val summaryJob = backgroundScope.launch(Dispatchers.Default) {
        chatSearch.chats(ChatSearchQuery(text = "lanternbeacon")).collect { summaryResults.value = it }
      }
      assertEquals(
        emptyList(),
        withContext(Dispatchers.Default) { withTimeout(5_000L) { summaryResults.filterNotNull().first() } },
      )

      database.snippetDao().insert(
        SnippetEntity(
          id = UuidV7IdFactory.newId(),
          chatId = chatId,
          layer = 0,
          position = 0,
          text = "The lanternbeacon shone over the reef.",
          staleMark = null,
          edited = false,
          firstPosition = 0,
          lastPosition = 0,
          coveredBy = null,
          updatedAt = 21_000L,
        ),
      )
      val summaryHits = withContext(Dispatchers.Default) {
        withTimeout(5_000L) {
          summaryResults.filterNotNull().first { hits -> hits.any { it.chat.id == chatId } }
        }
      }
      assertEquals(listOf(chatId), summaryHits.map { it.chat.id })
      assertTrue("lanternbeacon" in summaryHits.single().matchedSummaryText.orEmpty())
      summaryJob.cancel()
    } finally {
      database.close()
    }
  }

  private suspend fun seedSingleChat(database: GlorianaDatabase): Uuid {
    val characterId = seedCharacter(database)
    val personaId = seedPersona(database)
    val presetId = seedPreset(database)
    val chatId = UuidV7IdFactory.newId()
    val messageId = UuidV7IdFactory.newId()
    database.chatDao().insert(
      ChatEntity(
        id = chatId,
        title = "Harbor Watch",
        personaId = personaId,
        presetId = presetId,
        connectionId = null,
        updatedAt = 1_000L,
      ),
    )
    database.chatDao().insert(ChatCharacterEntity(chatId, characterId, position = 0, updatedAt = 1_000L))
    database.chatDao().insert(
      MessageEntity(
        id = messageId,
        chatId = chatId,
        position = 0,
        role = MessageRole.Character,
        speakingCharacterId = characterId,
        hidden = false,
        shownSwipe = 0,
        updatedAt = 1_000L,
      ),
    )
    database.chatDao().insert(
      SwipeEntity(
        id = UuidV7IdFactory.newId(),
        messageId = messageId,
        swipeIndex = 0,
        text = "Hello",
        reasoning = "",
        state = SwipeState.Complete,
        failedLogId = null,
        updatedAt = 1_000L,
      ),
    )
    return chatId
  }

  private suspend fun seedCharacter(database: GlorianaDatabase): Uuid {
    val characterId = UuidV7IdFactory.newId()
    database.characterDao().insert(
      CharacterEntity(
        id = characterId,
        name = "Kestrel Vance",
        nickname = "",
        description = "",
        personality = "",
        scenario = "",
        firstMessage = "",
        exampleMessages = "",
        creator = "",
        characterVersion = "1.0",
        creatorNotes = "",
        systemPrompt = "",
        postHistoryInstructions = "",
        characterNote = CharacterNote("", 4, NoteRole.System),
        pronouns = Pronouns(),
        avatarHash = null,
        keptFields = "{}",
        cardJson = "{}",
        nameKey = "Kestrel Vance",
        creatorKey = "",
        importedAt = 1L,
        updatedAt = 1L,
        cardLorebookNone = false,
      ),
    )
    return characterId
  }

  private suspend fun seedPersona(database: GlorianaDatabase): Uuid {
    val personaId = UuidV7IdFactory.newId()
    database.personaDao().insert(
      PersonaEntity(
        id = personaId,
        name = "Avery Lind",
        description = "",
        personaLabel = "",
        personaNote = "",
        pronouns = Pronouns(),
        avatarHash = null,
        position = 1L,
        updatedAt = 1L,
      ),
    )
    return personaId
  }

  private suspend fun seedPreset(database: GlorianaDatabase): Uuid {
    val presetId = UuidV7IdFactory.newId()
    database.presetDao().insert(
      PresetEntity(
        id = presetId,
        name = "Default",
        position = 0,
        wrappers = "{}",
        sourceJson = "{}",
        updatedAt = 1L,
      ),
    )
    return presetId
  }
}
