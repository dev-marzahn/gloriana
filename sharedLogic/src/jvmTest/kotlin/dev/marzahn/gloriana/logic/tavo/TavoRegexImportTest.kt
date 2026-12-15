package dev.marzahn.gloriana.logic.tavo

import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryChoice
import dev.marzahn.gloriana.logic.characters.CardFixtures
import dev.marzahn.gloriana.logic.characters.DesktopPickedFile
import dev.marzahn.gloriana.logic.importing.ImportOutcome
import dev.marzahn.gloriana.logic.regexscripts.RegexPlacement
import dev.marzahn.gloriana.logic.regexscripts.RegexSubstituteMode
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TavoRegexImportTest {
  @TempDir
  lateinit var directory: Path

  private lateinit var harness: TavoTestHarness

  @BeforeEach
  fun setUp() {
    harness = TavoTestHarness(directory.resolve("library"))
  }

  @AfterEach
  fun tearDown() {
    harness.close()
  }

  @Test
  fun importsActiveRegexSetsInOrderWithAllFieldsAndChatAttachmentsLeavingRecycledOut() = runTest {
    val db = SyntheticObjectBoxBuilder().apply {
      addCharacter(simpleCharacter(1L, "Aria"))
      addRegex(10L, "Formatting", FORMATTING_ENTRIES, recycledAt = 0L)
      addRegex(11L, "Prompt Rules", PROMPT_RULES_ENTRIES, recycledAt = 0L)
      addRegex(12L, "Recycled Set", FORMATTING_ENTRIES, recycledAt = 999L)
      addConversation(TavoConversationRow(100L, "Both Sets", 0L, 0L, listOf(1L), emptyList(), emptyList()))
      addConversation(TavoConversationRow(101L, "One Set", 0L, 0L, listOf(1L), emptyList(), emptyList()))
      addConversation(TavoConversationRow(102L, "No Sets", 0L, 0L, listOf(1L), emptyList(), emptyList()))
      addMessage(TavoMessageRow(1001L, 100L, 1L, "Hello", "", hidden = false))
      addMessage(TavoMessageRow(1002L, 101L, 1L, "Hi", "", hidden = false))
      addMessage(TavoMessageRow(1003L, 102L, 1L, "Hey", "", hidden = false))
      addRegexConversationRef(200L, conversationId = 100L, regexIds = listOf(10L, 11L, 12L))
      addRegexConversationRef(201L, conversationId = 101L, regexIds = listOf(11L))
    }.build()
    val tbk = writeBackup(
      "regex-sets.tbk",
      CardFixtures.zip("backup_info.txt" to backupInfo(), "objectbox/data.mdb" to db),
    )

    val outcome = harness.importer().import(tbk, { error("unexpected duplicate") })
    val report = assertIs<ImportOutcome.Completed<TavoBackupImportReport>>(outcome).report

    assertEquals(emptyList(), report.failed)
    val importedRegex = report.imported.filter { it.kind == TavoItemKind.RegexSet }
    assertEquals(listOf("Formatting", "Prompt Rules"), importedRegex.map { it.name })

    val storedSets = harness.chats.characters.regexSets.all()
    assertEquals(listOf("Formatting", "Prompt Rules"), storedSets.map { it.name })
    assertFormattingScripts(storedSets[0].scripts)
    assertPromptRuleScripts(storedSets[1].scripts)

    val chatsByName = report.imported.filter { it.kind == TavoItemKind.Chat }.associate { it.name to it.id }
    assertEquals(
      listOf(storedSets[0].id, storedSets[1].id),
      harness.chats.characters.regexSets.forChat(chatsByName.getValue("Both Sets")).map { it.id },
    )
    assertEquals(
      listOf(storedSets[1].id),
      harness.chats.characters.regexSets.forChat(chatsByName.getValue("One Set")).map { it.id },
    )
    assertEquals(
      emptyList(),
      harness.chats.characters.regexSets.forChat(chatsByName.getValue("No Sets")),
    )
  }

  private fun assertFormattingScripts(scripts: List<RegexScript>) {
    assertEquals(listOf("Display rule", "Send and display", "Edit and receive"), scripts.map { it.scriptName })
    assertEquals("fmt-1", scripts[0].sourceId)
    assertEquals("/<status>([\\s\\S]*?)<\\/status>/g", scripts[0].findRegex)
    assertEquals("<div class=\"status\">$1</div>", scripts[0].replaceString)
    assertEquals(listOf(RegexPlacement.AiOutput.code, RegexPlacement.Reasoning.code), scripts[0].placement)
    assertFalse(scripts[0].disabled)
    assertTrue(scripts[0].markdownOnly)
    assertFalse(scripts[0].promptOnly)
    assertFalse(scripts[0].runOnEdit)
    assertEquals(RegexSubstituteMode.None.code, scripts[0].substituteRegex)
    assertEquals(0, scripts[0].minDepth)
    assertEquals(5, scripts[0].maxDepth)
    assertEquals(listOf("<status>", "</status>"), scripts[0].trimStrings)

    assertEquals("fmt-2", scripts[1].sourceId)
    assertTrue(scripts[1].disabled)
    assertTrue(scripts[1].markdownOnly)
    assertTrue(scripts[1].promptOnly)
    assertFalse(scripts[1].runOnEdit)
    assertEquals(RegexSubstituteMode.Raw.code, scripts[1].substituteRegex)
    assertEquals(listOf(RegexPlacement.UserInput.code, RegexPlacement.WorldInfo.code), scripts[1].placement)

    assertNull(scripts[2].sourceId)
    assertFalse(scripts[2].markdownOnly)
    assertFalse(scripts[2].promptOnly)
    assertTrue(scripts[2].runOnEdit)
    assertEquals(RegexSubstituteMode.Escaped.code, scripts[2].substituteRegex)
  }

  private fun assertPromptRuleScripts(scripts: List<RegexScript>) {
    assertEquals(listOf("Send only", "Receive default"), scripts.map { it.scriptName })
    assertFalse(scripts[0].markdownOnly)
    assertTrue(scripts[0].promptOnly)
    assertFalse(scripts[0].runOnEdit)
    assertEquals(listOf(RegexPlacement.WorldInfo.code), scripts[0].placement)
    assertFalse(scripts[1].markdownOnly)
    assertFalse(scripts[1].promptOnly)
    assertFalse(scripts[1].runOnEdit)
  }

  @Test
  fun unknownEnumOrDamagedEntriesFailOnlyThatRegexSetAndKeepTheRest() = runTest {
    val db = SyntheticObjectBoxBuilder().apply {
      addRegex(1L, "Bad Placement", """[{"name":"r","placements":["unknownPlace"]}]""")
      addRegex(2L, "Bad Timing", """[{"name":"r","timing":"whenever"}]""")
      addRegex(3L, "Bad Substitution", """[{"name":"r","substitution":"magic"}]""")
      addRegex(4L, "Broken Json", "not-json")
      addRegex(5L, "Valid Set", PROMPT_RULES_ENTRIES)
    }.build()
    val tbk = writeBackup(
      "regex-errors.tbk",
      CardFixtures.zip("backup_info.txt" to backupInfo(), "objectbox/data.mdb" to db),
    )

    val outcome = harness.importer().import(tbk, { error("unexpected duplicate") })
    val report = assertIs<ImportOutcome.Completed<TavoBackupImportReport>>(outcome).report

    assertEquals(listOf("Valid Set"), report.imported.map { it.name })
    assertEquals(
      listOf(
        TavoFailedItem(
          "Bad Placement",
          TavoItemKind.RegexSet,
          TavoItemFailure.UnknownEnumValue("placements", "unknownPlace"),
        ),
        TavoFailedItem(
          "Bad Timing",
          TavoItemKind.RegexSet,
          TavoItemFailure.UnknownEnumValue("timing", "whenever"),
        ),
        TavoFailedItem(
          "Bad Substitution",
          TavoItemKind.RegexSet,
          TavoItemFailure.UnknownEnumValue("substitution", "magic"),
        ),
        TavoFailedItem("Broken Json", TavoItemKind.RegexSet, TavoItemFailure.Damaged),
      ),
      report.failed,
    )
    assertEquals(listOf("Valid Set"), harness.chats.characters.regexSets.all().map { it.name })
  }

  @Test
  fun failedRegexSetAttachmentRollsBackChatAndContinuesRemainingChats() = runTest {
    val db = SyntheticObjectBoxBuilder().apply {
      addCharacter(simpleCharacter(1L, "Aria"))
      addRegex(10L, "Formatting", FORMATTING_ENTRIES, recycledAt = 0L)
      addConversation(
        TavoConversationRow(100L, "Broken Attachment Chat", 0L, 0L, listOf(1L), emptyList(), emptyList()),
      )
      addConversation(TavoConversationRow(101L, "Healthy Chat", 0L, 0L, listOf(1L), emptyList(), emptyList()))
      addMessage(TavoMessageRow(1001L, 100L, 1L, "Hello", "", hidden = false))
      addMessage(TavoMessageRow(1002L, 101L, 1L, "Still imports", "", hidden = false))
      addRegexConversationRef(200L, conversationId = 100L, regexIds = listOf(10L))
    }.build()
    val tbk = writeBackup(
      "regex-attach-fail.tbk",
      CardFixtures.zip("backup_info.txt" to backupInfo(), "objectbox/data.mdb" to db),
    )
    val failingOpener = object : TavoDatabaseOpener {
      override fun open(archive: TavoBackupArchive): TavoDatabaseOpenResult =
        when (val opened = harness.databaseOpener.open(archive)) {
          is TavoDatabaseOpenResult.Opened -> TavoDatabaseOpenResult.Opened(
            object : TavoDatabase by opened.database {
              override fun readMessage(id: Long): TavoMessageRow? {
                if (id == 1001L) {
                  runBlocking {
                    harness.chats.characters.regexSets.all().forEach {
                      harness.chats.characters.regexSets.delete(it.id)
                    }
                  }
                }
                return opened.database.readMessage(id)
              }
            },
          )
          else -> opened
        }
    }

    val outcome = harness.importer(dbOpener = failingOpener).import(tbk, { error("unexpected duplicate") })
    val report = assertIs<ImportOutcome.Completed<TavoBackupImportReport>>(outcome).report

    assertEquals(
      listOf(TavoFailedItem("Broken Attachment Chat", TavoItemKind.Chat, TavoItemFailure.CouldNotSave)),
      report.failed,
    )
    assertEquals(listOf("Healthy Chat"), report.imported.filter { it.kind == TavoItemKind.Chat }.map { it.name })
    assertEquals(listOf("Healthy Chat"), harness.chats.repository.chats().first().map { it.title })
  }

  @Test
  fun reimportingBackupWithNewChatAndExistingRegexSetAttachesExistingSetToNewChat() = runTest {
    val firstDb = SyntheticObjectBoxBuilder().apply {
      addCharacter(simpleCharacter(1L, "Aria"))
      addRegex(10L, "Formatting", FORMATTING_ENTRIES, recycledAt = 0L)
      addConversation(TavoConversationRow(100L, "First Chat", 0L, 0L, listOf(1L), emptyList(), emptyList()))
      addMessage(TavoMessageRow(1001L, 100L, 1L, "Hello", "", hidden = false))
      addRegexConversationRef(200L, conversationId = 100L, regexIds = listOf(10L))
    }.build()
    val firstTbk = writeBackup(
      "first.tbk",
      CardFixtures.zip("backup_info.txt" to backupInfo(), "objectbox/data.mdb" to firstDb),
    )
    val firstReport = assertIs<ImportOutcome.Completed<TavoBackupImportReport>>(
      harness.importer().import(firstTbk, { error("unexpected duplicate") }),
    ).report
    val existingSetId = firstReport.imported.first { it.kind == TavoItemKind.RegexSet }.id

    val secondDb = SyntheticObjectBoxBuilder().apply {
      addCharacter(simpleCharacter(1L, "Aria"))
      addRegex(10L, "Formatting", FORMATTING_ENTRIES, recycledAt = 0L)
      addConversation(TavoConversationRow(101L, "Brand New Chat", 0L, 0L, listOf(1L), emptyList(), emptyList()))
      addMessage(TavoMessageRow(1002L, 101L, 1L, "Fresh story", "", hidden = false))
      addRegexConversationRef(201L, conversationId = 101L, regexIds = listOf(10L))
    }.build()
    val secondTbk = writeBackup(
      "second.tbk",
      CardFixtures.zip("backup_info.txt" to backupInfo(), "objectbox/data.mdb" to secondDb),
    )
    val secondReport = assertIs<ImportOutcome.Completed<TavoBackupImportReport>>(
      harness.importer().import(
        secondTbk,
        {
          AlreadyInLibraryAnswer(
            AlreadyInLibraryChoice.Cancel,
            forTheRestOfThePick = true,
          )
        },
      ),
    ).report

    assertEquals(emptyList(), secondReport.failed)
    assertTrue(
      secondReport.skipped.any {
        it.kind == TavoItemKind.RegexSet && it.reason == TavoSkipReason.AlreadyInLibrary
      },
    )
    val newChatId = secondReport.imported.single { it.kind == TavoItemKind.Chat }.id
    assertEquals(listOf(existingSetId), harness.chats.characters.regexSets.forChat(newChatId).map { it.id })
    assertEquals(1, harness.chats.characters.regexSets.all().size)
  }

  private fun writeBackup(name: String, bytes: ByteArray): DesktopPickedFile {
    val file = directory.resolve(name)
    Files.write(file, bytes)
    return DesktopPickedFile(file)
  }
}

private val FORMATTING_ENTRIES = """
  [
    {
      "identifier": "fmt-1",
      "name": "Display rule",
      "enabled": true,
      "findRegex": "/<status>([\\s\\S]*?)<\\/status>/g",
      "replaceString": "<div class=\"status\">$1</div>",
      "placements": ["char", "reasoning"],
      "timing": "display",
      "substitution": "none",
      "minDepth": 0,
      "maxDepth": 5,
      "trimStrings": ["<status>", "</status>"]
    },
    {
      "identifier": "fmt-2",
      "name": "Send and display",
      "enabled": false,
      "findRegex": "/{{user}}/gi",
      "replaceString": "Hero",
      "placements": ["user", "lorebook"],
      "timing": "sendAndDisplay",
      "substitution": "raw"
    },
    {
      "identifier": "",
      "name": "Edit and receive",
      "enabled": true,
      "findRegex": "/foo/g",
      "replaceString": "bar",
      "placements": ["char"],
      "timing": "editAndReceive",
      "substitution": "escaped"
    }
  ]
""".trimIndent()

private val PROMPT_RULES_ENTRIES = """
  [
    {
      "identifier": "p-1",
      "name": "Send only",
      "enabled": true,
      "findRegex": "/note/g",
      "replaceString": "",
      "placements": ["worldInfo"],
      "timing": "send",
      "substitution": "none"
    },
    {
      "identifier": "p-2",
      "name": "Receive default",
      "enabled": true,
      "findRegex": "/raw/g",
      "replaceString": "clean",
      "placements": ["char"],
      "timing": "receive"
    }
  ]
""".trimIndent()

private fun backupInfo(): ByteArray = """
  app_version: 1.15.0
  database_format: 2
  minimum_restore_version: 1.15.0
""".trimIndent().encodeToByteArray()

private fun simpleCharacter(id: Long, name: String) = TavoCharacterRow(
  id = id,
  name = name,
  personality = "",
  scenario = "",
  firstMessage = "",
  exampleMessages = "",
  avatar = "",
  description = "",
  creatorNotes = "",
  systemPrompt = "",
  postHistoryInstructions = "",
  alternateGreetings = emptyList(),
  tags = emptyList(),
  creator = "",
  characterVersion = "",
  extensionsJson = "",
  nickname = "",
  source = emptyList(),
  groupOnlyGreetings = emptyList(),
  creationDate = null,
  modificationDate = null,
  creatorNotesMultilingualJson = "",
)
