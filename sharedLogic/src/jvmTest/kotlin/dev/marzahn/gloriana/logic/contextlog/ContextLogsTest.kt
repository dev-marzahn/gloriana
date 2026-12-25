package dev.marzahn.gloriana.logic.contextlog

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.CharacterWritePoint
import dev.marzahn.gloriana.logic.characters.ChatsOfDeletedCharacter
import dev.marzahn.gloriana.logic.characters.DeleteResult
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.chat.ChatDeleteResult
import dev.marzahn.gloriana.logic.chat.ChatLibrary
import dev.marzahn.gloriana.logic.chat.ChatWritePoint
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionFields
import dev.marzahn.gloriana.logic.connection.ConnectionTemplate
import dev.marzahn.gloriana.logic.connection.api.TextSection
import dev.marzahn.gloriana.logic.generation.LoggedFailure
import dev.marzahn.gloriana.logic.generation.ReplyFailure
import dev.marzahn.gloriana.logic.lorebook.ChatCast
import dev.marzahn.gloriana.logic.lorebook.activation.Activation
import dev.marzahn.gloriana.logic.personas.PersonaInPrompt
import dev.marzahn.gloriana.logic.presets.ContinuePostfix
import dev.marzahn.gloriana.logic.presets.PresetContent
import dev.marzahn.gloriana.logic.presets.WrapperPrompts
import dev.marzahn.gloriana.logic.prompt.AssembledPrompt
import dev.marzahn.gloriana.logic.prompt.CountedSection
import dev.marzahn.gloriana.logic.prompt.PromptSource
import dev.marzahn.gloriana.logic.prompt.SectionOrigin
import dev.marzahn.gloriana.logic.prompt.SentSections
import dev.marzahn.gloriana.logic.prompt.TimedStateWrite
import dev.marzahn.gloriana.logic.roles.PromptRole
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.testing.guardedContextLogDatabase
import dev.marzahn.gloriana.logic.tokens.CountKind
import dev.marzahn.gloriana.logic.tokens.TokenCount
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

private const val SECTION_CHARACTERS = 16 * 1024
private const val CAP_BYTES = 128L * 1024L

private fun sent(
  chatId: Uuid,
  at: Long,
  text: String = "Hello",
  origin: SectionOrigin = SectionOrigin.Message(Uuid.random(), MessageRole.User),
): SentRequest {
  val section = CountedSection.Single(
    TextSection(PromptRole.User, text),
    origin,
    TokenCount(1, CountKind.Exact),
    ejsErrors = emptyList(),
  )
  return SentRequest(
    RequestHeader(
      chatId,
      Instant.fromEpochMilliseconds(at),
      ConnectionFields("Host", ApiFormat.OpenAiChatCompletions, "https://api.example.com/v1", "model-1"),
    ),
    RequestKind.Reply,
    "Default",
    PromptSource(
      CharacterFields("Mira"),
      Pronouns(),
      PersonaInPrompt("You", "", Pronouns()),
      PresetContent(emptyList(), WrapperPrompts.Defaults, ContinuePostfix.Default),
      lorebooks = emptyList(),
      cast = ChatCast.Empty,
    ),
    greetingId = null,
    AssembledPrompt(
      SentSections(listOf(section), dropped = emptyList(), section.count),
      Activation(scanned = emptyList(), fired = emptyList(), TimedStateWrite.Unchanged, failedKeys = emptyList()),
      variableChanges = emptyList(),
      seed = 7,
    ),
  )
}

class ContextLogsTest {
  @TempDir
  lateinit var directory: Path

  private val problems = mutableListOf<String>()

  private fun <T> withLogs(limits: ContextLogLimits = ContextLogLimits(), use: suspend (ContextLogs) -> T): T {
    val database = guardedContextLogDatabase(directory)
    return try {
      val problemLog = ProblemLog { message, _ -> problems += message }
      runBlocking { use(ContextLogs(database, problemLog, UuidV7IdFactory, limits)) }
    } finally {
      database.close()
    }
  }

  private suspend fun ContextLogs.oneLargeLogEach(): List<Uuid> = List(20) { Uuid.random() }.onEachIndexed { at, chat ->
    capture().sent(sent(chat, at.toLong(), "x".repeat(SECTION_CHARACTERS)))
  }

  @Test
  fun aLogStoredWhenChatOriginsCarriedTheirMessagesIdStillReads() {
    val stored = sent(Uuid.random(), at = 0).logged(Uuid.random()).toEntity()

    val log = stored.copy(details = legacyDetails(Uuid.random(), Uuid.random())).toLog()

    assertEquals(listOf(LogOrigin.Greeting, LogOrigin.Message), log.sections.map { it.origin })
    assertEquals(listOf("The lamp is lit.", "Hello"), log.sections.map { it.text })
  }

  @Test
  fun aLorebookEntryPlacedByAMarkerReadsBackWithBothNames() {
    val placed = sent(Uuid.random(), at = 0, origin = SectionOrigin.MarkedLore("World Info (before)", "Lighthouse"))

    val log = placed.logged(Uuid.random()).toEntity().toLog()

    assertEquals(listOf(LogOrigin.MarkedLore("World Info (before)", "Lighthouse")), log.sections.map { it.origin })
  }

  private fun legacyDetails(greetingId: Uuid, messageId: Uuid): String {
    fun section(type: String, id: Uuid, role: String, text: String) =
      """{"origin":{"type":"$type","id":"$id"},"role":"$role","text":"$text","tokens":4,"kind":"Exact"}"""
    val sections = listOf(
      section("greeting", greetingId, "Assistant", "The lamp is lit."),
      section("message", messageId, "User", "Hello"),
    )
    return """{"host":"api.example.com","budget":8000,"characterName":"Mira",""" +
      """"used":{"preset":"Default","lorebooks":[],"regexScripts":[]},""" +
      """"sections":[${sections.joinToString(",")}],"dropped":[],"firedEntries":[]}"""
  }

  @Test
  fun aChatKeepsTheTwentyLogsWrittenLastEvenWhenTheClockRunsBackwards() = withLogs { logs ->
    val chat = Uuid.random()
    (21L downTo 1L).forEach { at -> logs.capture().sent(sent(chat, at)) }

    val kept = logs.logs(chat).first().map { it.sentAt.toEpochMilliseconds() }

    assertEquals((1L..20L).toList(), kept)
  }

  @Test
  fun overTheFileCapTheOldestLogsGoFirst() = withLogs(ContextLogLimits(fileBytes = CAP_BYTES)) { logs ->
    val chats = logs.oneLargeLogEach()

    val kept = chats.map { logs.logs(it).first().size }

    assertTrue(kept.first() == 0, "the oldest log is gone: $kept")
    assertEquals(1, kept.last())
    assertEquals(List(kept.count { it == 0 }) { 0 } + List(kept.count { it == 1 }) { 1 }, kept)
    assertEquals(emptyList(), problems)
  }

  @Test
  fun aHeldFailureGoesWithItsLog() = withLogs(ContextLogLimits(perChat = 1)) { logs ->
    val chat = Uuid.random()
    val other = Uuid.random()
    val connection = Connection(Uuid.random(), ConnectionTemplate.entries.first().fields(), null, emptyList())
    val held = LoggedFailure(ReplyFailure.Refused, connection, hadText = false)
    suspend fun failedIn(chatId: Uuid, at: Long) = logs.capture().also {
      it.sent(sent(chatId, at))
      it.failed(RequestFailure.Refused, held)
    }
    val replaced = failedIn(chat, 1)
    val removed = failedIn(other, 2)
    assertEquals(held, logs.failureOf(replaced.id).first())

    logs.capture().sent(sent(chat, 3))
    logs.removeOf(setOf(other))

    assertNull(logs.failureOf(replaced.id).first())
    assertNull(logs.failureOf(removed.id).first())
  }

  @Test
  fun underTheFileCapNoLogGoes() = withLogs { logs ->
    val chats = logs.oneLargeLogEach()

    assertEquals(List(20) { 1 }, chats.map { logs.logs(it).first().size })
  }

  @Test
  fun atStartTheLogsOfChatsThatNoLongerExistAreRemoved() {
    ChatLibrary(directory).use { library ->
      runBlocking {
        val chat = library.started(library.newChat(library.character()))
        val orphan = Uuid.random()
        library.contextLogs.capture().sent(sent(chat.id, 1))
        library.contextLogs.capture().sent(sent(orphan, 2))

        library.sweepContextLogsAtStart()

        assertEquals(1, library.contextLogs.logs(chat.id).first().size)
        assertEquals(emptyList(), library.contextLogs.logs(orphan).first())
        assertEquals(emptyList(), library.problems)
      }
    }
  }

  @Test
  fun logsLeftByADeleteCutOffAfterItsCommitGoAtTheNextStart() {
    ChatLibrary(directory).use { library ->
      runBlocking {
        val chat = library.started(library.newChat(library.character()))
        library.contextLogs.capture().sent(sent(chat.id, 1))
        library.faults.failing = ChatWritePoint.DeleteCommitted

        assertEquals(ChatDeleteResult.Failed, library.repository.delete(chat.id))
        assertEquals(null, library.repository.chat(chat.id).first())
        assertEquals(1, library.contextLogs.logs(chat.id).first().size)

        library.sweepContextLogsAtStart()

        assertEquals(emptyList(), library.contextLogs.logs(chat.id).first())
      }
    }
  }

  @Test
  fun logsLeftByACharacterDeleteCutOffAfterItsCommitGoAtTheNextStart() {
    ChatLibrary(directory).use { library ->
      runBlocking {
        val character = library.character()
        val chat = library.started(library.newChat(character))
        library.contextLogs.capture().sent(sent(chat.id, 1))
        library.faults.failing = CharacterWritePoint.DeleteCommitted

        val deleted = library.characters.deletes.delete(character.id,ChatsOfDeletedCharacter.Delete)

        assertEquals(DeleteResult.Failed, deleted)
        assertEquals(null, library.repository.chat(chat.id).first())
        assertEquals(1, library.contextLogs.logs(chat.id).first().size)

        library.sweepContextLogsAtStart()

        assertEquals(emptyList(), library.contextLogs.logs(chat.id).first())
      }
    }
  }
}
