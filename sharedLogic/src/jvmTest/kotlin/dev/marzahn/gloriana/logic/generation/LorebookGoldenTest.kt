package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.contextlog.ContextLog
import dev.marzahn.gloriana.logic.contextlog.FiredLorebookEntry
import dev.marzahn.gloriana.logic.contextlog.LogOrigin
import dev.marzahn.gloriana.logic.lorebook.AttachResult
import dev.marzahn.gloriana.logic.lorebook.AttachTarget
import dev.marzahn.gloriana.logic.lorebook.DepthRole
import dev.marzahn.gloriana.logic.lorebook.EntryPosition
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookEntry
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

private const val MAIN =
  "This is an ongoing story between Ada and User. Continue it with Ada's next reply, in character."
private const val NEW_CHAT = "[The story starts here.]"
private const val EXAMPLES = "[A sample exchange, to show the style:]"
private const val GREETING = "Hello, User. I am Ada."
private const val ASKED = "Is the lantern lit, Ada?"

private const val SYSTEM = "system"
private const val USER = "user"
private const val ASSISTANT = "assistant"

private fun lorebook(name: String, vararg entries: LorebookEntryFields, global: Boolean = false) =
  Lorebook(UuidV7IdFactory.newId(), name, global, entries.map { LorebookEntry(UuidV7IdFactory.newId(), it) })

private fun lantern(comment: String, content: String) =
  LorebookEntryFields(keys = listOf("lantern"), comment = comment, content = content)

private fun constant(content: String, position: EntryPosition, order: Int = 100) =
  LorebookEntryFields(content = content, constant = true, position = position, order = order)

private fun atDepth(content: String, depth: Int, role: DepthRole, order: Int = 100) =
  constant(content, EntryPosition.AtDepth, order).copy(depth = depth, role = role)

private fun lore(words: Int, first: String) = (listOf(first) + List(words - 1) { "lore" }).joinToString(" ")

private fun JsonObject.messages(): List<Pair<String, String>> =
  getValue("body").jsonObject.getValue("messages").jsonArray
    .map { it.jsonObject.let { message -> message.text("role") to message.text("content") } }

private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content

class LorebookGoldenTest {
  @TempDir
  lateinit var directory: Path

  private val harness by lazy { ReplyHarness(directory) }

  @AfterEach
  fun close() = harness.close()

  private suspend fun attached(lorebook: Lorebook, target: AttachTarget): Lorebook {
    harness.lorebooks.created(lorebook)
    assertEquals(AttachResult.Attached, harness.lorebooks.repository.attach(lorebook.id, target))
    return lorebook
  }

  private suspend fun asked(chat: Chat, text: String = "Is the lantern lit, {{char}}?"): JsonObject {
    harness.sent(chat.id, text)
    harness.settled(chat.id)
    return harness.stub.recordedRequests().last()
  }

  private suspend fun newestLog(chat: Chat): ContextLog {
    val summary = harness.library.contextLogs.logs(chat.id).first().first()
    return assertNotNull(harness.library.contextLogs.log(summary.id).first())
  }

  @Test
  fun lorebooksOfTheChatPersonaCharacterAndGlobalFireAndGoBeforeTheCharacterLowestOrderFirst() = runBlocking {
    val chat = harness.chat()
    val other = harness.library.character(name = "Bo")
    attached(lorebook("Tides", lantern("Tides entry", "Chat lore.")), AttachTarget.Chat(chat.id))
    attached(lorebook("Sailor", lantern("Sailor entry", "Persona lore.")), AttachTarget.Persona(chat.personaId))
    val ada = AttachTarget.Character(chat.characterIds.single())
    attached(lorebook("Ada's past", lantern("Past entry", "Character lore.")), ada)
    attached(lorebook("Bo's past", lantern("Bo entry", "Other lore.")), AttachTarget.Character(other.id))
    harness.lorebooks.created(lorebook("World", lantern("World entry", "Global lore."), global = true))

    val request = asked(chat)

    assertEquals(
      listOf(
        SYSTEM to MAIN,
        SYSTEM to "Global lore.\nCharacter lore.\nPersona lore.\nChat lore.",
        SYSTEM to NEW_CHAT,
        ASSISTANT to GREETING,
        USER to ASKED,
      ),
      request.messages(),
    )
    val log = newestLog(chat)
    assertEquals(listOf("Tides", "Sailor", "Ada's past", "World"), log.used.lorebooks)
    assertEquals(
      listOf(
        FiredLorebookEntry("Tides entry", "Tides", listOf("lantern")),
        FiredLorebookEntry("Sailor entry", "Sailor", listOf("lantern")),
        FiredLorebookEntry("Past entry", "Ada's past", listOf("lantern")),
        FiredLorebookEntry("World entry", "World", listOf("lantern")),
      ),
      log.firedEntries,
    )
  }

  @Test
  fun eachPositionPutsItsEntriesWhereSillyTavernDoes() = runBlocking {
    val chat = harness.chat()
    harness.lorebooks.created(
      lorebook(
        "World",
        constant("Before high", EntryPosition.BeforeCharacter, order = 20),
        constant("Before low", EntryPosition.BeforeCharacter, order = 10),
        constant("After", EntryPosition.AfterCharacter),
        constant("Top low", EntryPosition.ExamplesTop, order = 10),
        constant("Top high<START>Top high again", EntryPosition.ExamplesTop, order = 20),
        constant("Bottom high", EntryPosition.ExamplesBottom, order = 20),
        constant("Bottom low", EntryPosition.ExamplesBottom, order = 10),
        atDepth("Deep", depth = 10, DepthRole.System),
        atDepth("One user", depth = 1, DepthRole.User, order = 100),
        atDepth("One user first", depth = 1, DepthRole.User, order = 50),
        atDepth("One assistant", depth = 1, DepthRole.Assistant),
        atDepth("Zero system", depth = 0, DepthRole.System),
        atDepth("Never", depth = -1, DepthRole.System),
        constant("Note top low", EntryPosition.AuthorsNoteTop, order = 10),
        constant("Note top high", EntryPosition.AuthorsNoteTop, order = 20),
        constant("Note bottom", EntryPosition.AuthorsNoteBottom),
        constant("Outlet", EntryPosition.Outlet).copy(outletName = "out"),
        global = true,
      ),
    )

    val request = asked(chat)

    assertEquals(
      listOf(
        SYSTEM to MAIN,
        SYSTEM to "Before low\nBefore high",
        SYSTEM to "After",
        SYSTEM to EXAMPLES,
        SYSTEM to "Top high",
        SYSTEM to EXAMPLES,
        SYSTEM to "Top high again",
        SYSTEM to EXAMPLES,
        SYSTEM to "Top low",
        SYSTEM to EXAMPLES,
        SYSTEM to "Bottom low",
        SYSTEM to EXAMPLES,
        SYSTEM to "Bottom high",
        SYSTEM to NEW_CHAT,
        SYSTEM to "Deep",
        SYSTEM to "Note top low\nNote top high\n\nNote bottom",
        ASSISTANT to GREETING,
        ASSISTANT to "One assistant",
        USER to "One user first\nOne user",
        USER to ASKED,
        SYSTEM to "Zero system",
      ),
      request.messages(),
    )
    val noteParts = newestLog(chat).sections.filter { it.text.startsWith("Note ") }
    assertEquals(
      listOf("Note top low", "Note top high", "Note bottom").map { LogOrigin.Lorebook(it) to it },
      noteParts.map { it.origin to it.text },
    )
  }

  @Test
  fun theBudgetCutsTheEntryThatReachesAQuarterOfThePromptBudgetAndEveryLaterOneThatCounts() = runBlocking {
    val chat = harness.chat { it.copy(hostContextTokens = 400) }
    fun before(content: String, order: Int, ignoreBudget: Boolean = false) =
      constant(content, EntryPosition.BeforeCharacter, order).copy(ignoreBudget = ignoreBudget)
    val first = lore(words = 20, first = "First")
    val second = lore(words = 20, first = "Second")
    val ignoring = lore(words = 30, first = "Ignoring")
    harness.lorebooks.created(
      lorebook(
        "World",
        before(first, order = 50),
        before(second, order = 40),
        before(lore(words = 40, first = "Third"), order = 30),
        before(ignoring, order = 20, ignoreBudget = true),
        before("Short", order = 10),
        global = true,
      ),
    )

    val request = asked(chat)

    assertEquals(SYSTEM to "$ignoring\n$second\n$first", request.messages()[1])
    assertEquals(3, newestLog(chat).firedEntries.size)
  }

  @Test
  fun entriesOfEqualOrderInLorebooksOfOneScopeFireByLorebookNameWhateverTheAttachOrder() = runBlocking {
    val chat = harness.chat()
    val ada = AttachTarget.Character(chat.characterIds.single())
    attached(lorebook("Zed", lantern("Zed entry", "Zed lore.")), ada)
    attached(lorebook("Abe", lantern("Abe entry", "Abe lore.")), ada)

    val request = asked(chat)

    assertEquals(SYSTEM to "Zed lore.\nAbe lore.", request.messages()[1])
    assertEquals(listOf("Abe entry", "Zed entry"), newestLog(chat).firedEntries.map { it.name })
  }

  @Test
  fun anEntryFiresOnlyInAChatWhereItsLorebookApplies() = runBlocking {
    val attachedTo = harness.chat()
    val elsewhere = harness.chat()
    attached(lorebook("Tides", lantern("Tides entry", "Chat lore.")), AttachTarget.Chat(attachedTo.id))

    val inOther = asked(elsewhere)
    val inOwn = asked(attachedTo)

    assertEquals(listOf(SYSTEM to MAIN, SYSTEM to NEW_CHAT), inOther.messages().take(2))
    assertEquals(listOf(SYSTEM to MAIN, SYSTEM to "Chat lore.", SYSTEM to NEW_CHAT), inOwn.messages().take(3))
    assertEquals(emptyList(), newestLog(elsewhere).used.lorebooks)
    assertEquals(listOf("Tides"), newestLog(attachedTo).used.lorebooks)
  }
}
