package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.characters.CharacterWritePoint
import dev.marzahn.gloriana.logic.characters.ChatsOfDeletedCharacter
import dev.marzahn.gloriana.logic.characters.DeleteResult
import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.chat.ChatDeleteResult
import dev.marzahn.gloriana.logic.chat.ChatWritePoint
import dev.marzahn.gloriana.logic.connection.HeaderDraft
import dev.marzahn.gloriana.logic.connection.KeyInput
import dev.marzahn.gloriana.logic.connection.draft
import dev.marzahn.gloriana.logic.connection.entered
import dev.marzahn.gloriana.logic.contextlog.CharacterPart
import dev.marzahn.gloriana.logic.contextlog.ContextLog
import dev.marzahn.gloriana.logic.contextlog.LogOrigin
import dev.marzahn.gloriana.logic.contextlog.RequestFailure
import dev.marzahn.gloriana.logic.contextlog.RequestKind
import dev.marzahn.gloriana.logic.roles.PromptRole
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.readBytes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private const val MARKER_KEY = "sk-marker-5d2a9c7e1b3f"
private const val MARKER_HEADER_VALUE = "hv-marker-0e6b4d8f2a1c"
private const val MARKER_MESSAGE = "msg-marker-7c1e3a5b9d0f"

class ContextLogCaptureTest {
  @TempDir
  lateinit var directory: Path

  private val harness by lazy { ReplyHarness(directory) }

  @AfterEach
  fun close() = harness.close()

  private suspend fun loggedReply(chat: Chat, text: String = "Hello, {{char}}."): ContextLog {
    harness.sent(chat.id, text)
    harness.settled(chat.id)
    val summary = harness.library.contextLogs.logs(chat.id).first().first()
    return assertNotNull(harness.library.contextLogs.log(summary.id).first())
  }

  @Test
  fun aLogsSectionsJoinedInOrderAreThePromptTheHostReceived() = runBlocking {
    val chat = harness.chat(description = "{{char}} keeps a lighthouse.")

    val log = loggedReply(chat)

    assertEquals(promptText(harness.stub.recordedRequests().single()), log.sections.joinToString("\n\n") { it.text })
    assertEquals(RequestKind.Reply, log.summary.kind)
    assertEquals(null, log.summary.failure)
    assertEquals("127.0.0.1", log.host)
    assertEquals("model-1", log.summary.model)
    assertEquals(log.sections.sumOf { it.count.tokens }, log.summary.total.tokens)
    assertTrue(!log.used.preset.isNullOrBlank())
  }

  @Test
  fun eachSectionNamesWhereItCameFrom() = runBlocking {
    val chat = harness.chat(description = "{{char}} keeps a lighthouse.")

    val log = loggedReply(chat)
    val origins = log.sections.map { it.origin }

    assertEquals("Ada", log.characterName)
    assertTrue(LogOrigin.Character(CharacterPart.Description) in origins)
    assertTrue(LogOrigin.NewChat in origins)
    assertTrue(origins.any { it is LogOrigin.PresetEntry })
    val messages = origins.filter { it is LogOrigin.Greeting || it is LogOrigin.Message }
    assertIs<LogOrigin.Greeting>(messages.first())
    assertTrue(messages.drop(1).all { it is LogOrigin.Message })
  }

  @Test
  fun aChatWithNoGreetingLogsItsFirstReplyAsAMessage() = runBlocking {
    val chat = harness.chat(greeting = "")
    loggedReply(chat, "Hi Ada")

    val log = loggedReply(chat, "Still there?")
    val history = log.sections.filter { it.origin is LogOrigin.FromChat }

    assertEquals(listOf(PromptRole.User, PromptRole.Assistant, PromptRole.User), history.map { it.role })
    assertTrue(history.all { it.origin == LogOrigin.Message })
  }

  @Test
  fun aRequestTheHostFailsKeepsItsLogMarkedFailed() = runBlocking {
    val log = loggedReply(harness.chat("500"))

    assertEquals(RequestFailure.HostError, log.summary.failure)
    assertTrue(log.sections.isNotEmpty())
  }

  @Test
  fun noKeyOrHeaderValueReachesTheLogFileWhenTheHostEchoesThem() = runBlocking {
    val chat = harness.chatOn(
      draft(
        baseUrl = harness.stub.host.baseUrl("key-echo"),
        key = KeyInput.Entered(MARKER_KEY),
        headers = listOf(HeaderDraft("X-Marker", entered(MARKER_HEADER_VALUE))),
      ),
    )

    val log = loggedReply(chat, MARKER_MESSAGE)

    assertEquals(RequestFailure.KeyRejected, log.summary.failure)
    assertTrue(logFilesHold(MARKER_MESSAGE), "the search sees what the log holds")
    assertFalse(logFilesHold(MARKER_KEY), "the log file holds the key")
    assertFalse(logFilesHold(MARKER_HEADER_VALUE), "the log file holds the header value")
  }

  @Test
  fun aChatKeepsItsLatestTwentyLogs() = runBlocking {
    val chat = harness.chat()
    val first = loggedReply(chat, "Reply 1")
    (2..21).forEach { loggedReply(chat, "Reply $it") }

    val kept = harness.library.contextLogs.logs(chat.id).first()

    assertEquals(20, kept.size)
    assertFalse(first.summary.id in kept.map { it.id })
    assertEquals("Reply 21", kept.first { it.kind == RequestKind.Reply }.latestMessage)
  }

  @Test
  fun aDeletedChatLeavesNoLogs() = runBlocking {
    val chat = harness.chat()
    loggedReply(chat)

    assertEquals(ChatDeleteResult.Deleted, harness.library.repository.delete(chat.id))

    assertEquals(emptyList(), harness.library.contextLogs.logs(chat.id).first())
  }

  @Test
  fun aReplyThatCouldNotBeSavedLeavesItsLogUnmarked() = runBlocking {
    val chat = harness.chat()
    harness.library.faults.failing = ChatWritePoint.DraftSwipeWritten

    val log = loggedReply(chat)

    assertEquals(null, log.summary.failure)
  }

  @Test
  fun aDeletedCharacterTakesTheLogsOfItsDeletedChats() = runBlocking {
    val chat = harness.chat()
    loggedReply(chat)

    val result = harness.characterDeletes().delete(chat.characterIds.single(), ChatsOfDeletedCharacter.Delete)

    assertEquals(DeleteResult.Deleted, result)
    assertEquals(emptyList(), harness.library.contextLogs.logs(chat.id).first())
  }

  @Test
  fun aCharacterDeleteThatFailsPartWayKeepsTheLogsOfItsChats() = runBlocking {
    val chat = harness.chat()
    loggedReply(chat)
    harness.library.faults.failing = CharacterWritePoint.DeleteChildrenRemoved

    val result = harness.characterDeletes().delete(chat.characterIds.single(), ChatsOfDeletedCharacter.Delete)

    assertEquals(DeleteResult.Failed, result)
    assertEquals(chat.id, harness.library.repository.chat(chat.id).first()?.id)
    assertEquals(1, harness.library.contextLogs.logs(chat.id).first().size)
  }

  private fun logFilesHold(marker: String): Boolean {
    val forms = listOf(Charsets.UTF_8, Charsets.UTF_16LE, Charsets.UTF_16BE)
      .map { String(marker.toByteArray(it), Charsets.ISO_8859_1) }
    return directory.resolve("library").listDirectoryEntries("logs.db*")
      .map { String(it.readBytes(), Charsets.ISO_8859_1) }
      .any { content -> forms.any { it in content } }
  }
}
