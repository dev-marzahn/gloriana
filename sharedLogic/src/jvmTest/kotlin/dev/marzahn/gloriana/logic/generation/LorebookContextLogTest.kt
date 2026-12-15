package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.contextlog.ContextLog
import dev.marzahn.gloriana.logic.contextlog.FailedLorebookKey
import dev.marzahn.gloriana.logic.contextlog.FiredLorebookEntry
import dev.marzahn.gloriana.logic.contextlog.LogOrigin
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.lorebook.AttachResult
import dev.marzahn.gloriana.logic.lorebook.AttachTarget
import dev.marzahn.gloriana.logic.lorebook.CharacterFilter
import dev.marzahn.gloriana.logic.lorebook.EntryPosition
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookEntry
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.logic.lorebook.activation.KeyFailure
import dev.marzahn.gloriana.logic.prompt.macros.fixedMoment
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private fun lorebook(name: String, vararg entries: LorebookEntryFields, global: Boolean = false) =
  Lorebook(UuidV7IdFactory.newId(), name, global, entries.map { LorebookEntry(UuidV7IdFactory.newId(), it) })

private fun lantern(comment: String, content: String) =
  LorebookEntryFields(keys = listOf("lantern"), comment = comment, content = content)

private fun constant(content: String, position: EntryPosition, order: Int = 100) =
  LorebookEntryFields(content = content, constant = true, position = position, order = order)

private fun lore(words: Int, first: String) = (listOf(first) + List(words - 1) { "lore" }).joinToString(" ")

class LorebookContextLogTest {
  @TempDir
  lateinit var directory: Path

  private val harness by lazy { ReplyHarness(directory) }

  @AfterEach
  fun close() = harness.close()

  private suspend fun attached(lorebook: Lorebook, target: AttachTarget) {
    harness.lorebooks.created(lorebook)
    assertEquals(AttachResult.Attached, harness.lorebooks.repository.attach(lorebook.id, target))
  }

  private suspend fun asked(chat: Chat) {
    harness.sent(chat.id, "Is the lantern lit, {{char}}?")
    harness.settled(chat.id)
  }

  private suspend fun newestLog(chat: Chat): ContextLog {
    val summary = harness.library.contextLogs.logs(chat.id).first().first()
    return assertNotNull(harness.library.contextLogs.log(summary.id).first())
  }

  @Test
  fun theContextLogNamesTheLorebooksUsedAndTheEntriesFiredChatScopeFirst() = runBlocking {
    val chat = harness.chat()
    val other = harness.library.character(name = "Bo")
    attached(lorebook("Tides", lantern("Tides entry", "Chat lore.")), AttachTarget.Chat(chat.id))
    attached(lorebook("Sailor", lantern("Sailor entry", "Persona lore.")), AttachTarget.Persona(chat.personaId))
    val ada = AttachTarget.Character(chat.characterIds.single())
    attached(lorebook("Ada's past", lantern("Past entry", "Character lore.")), ada)
    attached(lorebook("Bo's past", lantern("Bo entry", "Other lore.")), AttachTarget.Character(other.id))
    harness.lorebooks.created(lorebook("World", lantern("World entry", "Global lore."), global = true))

    asked(chat)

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
  fun characterFilterMatchesChatCharactersStoredTagsInAnyCase() = runBlocking {
    val chat = harness.chat()
    val characterId = chat.characterIds.single()
    harness.library.characters.tags.replaceTagNames(LibraryItemKind.Character, characterId, listOf("Sailor"))
    harness.lorebooks.created(
      lorebook(
        "Harbor",
        LorebookEntryFields(
          comment = "Included",
          content = "Sailor lore.",
          constant = true,
          characterFilter = CharacterFilter(tags = listOf("SAILOR")),
        ),
        LorebookEntryFields(
          comment = "Excluded",
          content = "Land lore.",
          constant = true,
          characterFilter = CharacterFilter(tags = listOf("sailor"), exclude = true),
        ),
        LorebookEntryFields(
          comment = "Unknown",
          content = "Ghost lore.",
          constant = true,
          characterFilter = CharacterFilter(tags = listOf("ghost")),
        ),
        global = true,
      ),
    )

    asked(chat)

    assertEquals(listOf("Included"), newestLog(chat).firedEntries.map { it.name })
  }

  @Test
  fun theContextLogKeepsEachAuthorsNoteEntryAsItsOwnLorebookSection() = runBlocking {
    val chat = harness.chat()
    harness.lorebooks.created(
      lorebook(
        "World",
        constant("Note top low", EntryPosition.AuthorsNoteTop, order = 10),
        constant("Note top high", EntryPosition.AuthorsNoteTop, order = 20),
        constant("Note bottom", EntryPosition.AuthorsNoteBottom),
        global = true,
      ),
    )

    asked(chat)

    val noteParts = newestLog(chat).sections.filter { it.text.startsWith("Note ") }
    assertEquals(
      listOf("Note top low", "Note top high", "Note bottom").map { LogOrigin.Lorebook(it) to it },
      noteParts.map { it.origin to it.text },
    )
  }

  @Test
  fun theContextLogListsOnlyTheEntriesTheBudgetLetThrough() = runBlocking {
    val chat = harness.chat { it.copy(hostContextTokens = 400) }
    fun before(content: String, order: Int, ignoreBudget: Boolean = false) =
      constant(content, EntryPosition.BeforeCharacter, order).copy(ignoreBudget = ignoreBudget)
    harness.lorebooks.created(
      lorebook(
        "World",
        before(lore(words = 20, first = "First"), order = 50),
        before(lore(words = 20, first = "Second"), order = 40),
        before(lore(words = 40, first = "Third"), order = 30),
        before(lore(words = 30, first = "Ignoring"), order = 20, ignoreBudget = true),
        before("Short", order = 10),
        global = true,
      ),
    )

    asked(chat)

    assertEquals(3, newestLog(chat).firedEntries.size)
  }

  @Test
  fun aRegexKeyOverItsTimeLimitDoesNotFireAndTheContextLogNamesIt() = runBlocking {
    val chat = harness.chat()
    val slow = LorebookEntryFields(keys = listOf("/(a+)+\$/"), comment = "Slow", content = "Slow lore.")
    harness.lorebooks.created(lorebook("World", slow, lantern("Lantern", "Lantern lore."), global = true))

    harness.sent(chat.id, "Is the lantern lit? ${"a".repeat(22)}!")
    harness.settled(chat.id)

    val log = newestLog(chat)
    assertEquals(listOf("Lantern"), log.firedEntries.map { it.name })
    assertEquals(listOf(FailedLorebookKey("Slow", "World", "/(a+)+\$/", KeyFailure.OutOfTime)), log.failedLoreKeys)
  }

  @Test
  fun theContextLogRecordsTheSeedTheLorebookDrawsCameFrom() = runBlocking {
    val chat = harness.chat()

    asked(chat)

    assertEquals(fixedMoment.seed, newestLog(chat).seed)
  }

  @Test
  fun equalOrderEntriesFireInAttachOrderAndReachThePromptInReverse() = runBlocking {
    val chat = harness.chat()
    val ada = AttachTarget.Character(chat.characterIds.single())
    attached(lorebook("Zed", lantern("Zed entry", "Zed lore.")), ada)
    attached(lorebook("Abe", lantern("Abe entry", "Abe lore.")), ada)

    asked(chat)

    val log = newestLog(chat)
    assertEquals(listOf("Zed entry", "Abe entry"), log.firedEntries.map { it.name })
    val prompt = log.sections.joinToString("\n") { it.text }
    assertTrue(prompt.indexOf("Abe lore.") in 0..<prompt.indexOf("Zed lore."), prompt)
  }

  @Test
  fun theContextLogOfAChatWhereNoLorebookAppliesNamesNone() = runBlocking {
    val attachedTo = harness.chat()
    val elsewhere = harness.chat()
    attached(lorebook("Tides", lantern("Tides entry", "Chat lore.")), AttachTarget.Chat(attachedTo.id))

    asked(elsewhere)
    asked(attachedTo)

    assertEquals(emptyList(), newestLog(elsewhere).used.lorebooks)
    assertEquals(listOf("Tides"), newestLog(attachedTo).used.lorebooks)
  }
}
