package dev.marzahn.gloriana.logic.regexscripts

import dev.marzahn.gloriana.logic.characters.DesktopExportDestination
import dev.marzahn.gloriana.logic.characters.DesktopPickedFile
import dev.marzahn.gloriana.logic.chat.ChatLibrary
import dev.marzahn.gloriana.logic.chat.ChatLookup
import dev.marzahn.gloriana.logic.files.OpenedFile
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.regexscripts.export.JvmRegexZipWriter
import dev.marzahn.gloriana.logic.regexscripts.export.RegexSetExport
import dev.marzahn.gloriana.logic.regexscripts.export.RegexSetExportResult
import dev.marzahn.gloriana.logic.regexscripts.export.regexScriptExportName
import dev.marzahn.gloriana.logic.regexscripts.import.JvmRegexZipReader
import dev.marzahn.gloriana.logic.regexscripts.import.RegexScriptFileRead
import dev.marzahn.gloriana.logic.regexscripts.import.RegexScriptFileReader
import dev.marzahn.gloriana.logic.regexscripts.import.RegexSetZipImportResult
import dev.marzahn.gloriana.logic.regexscripts.import.RegexSetZipImporter
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetReads
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetRepository
import dev.marzahn.gloriana.logic.storage.TestClock
import dev.marzahn.gloriana.logic.storage.Tombstones
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.template.engine.QuickJsScriptEngine
import dev.marzahn.gloriana.logic.testing.RecordedFallbacks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class RegexSetExportAndValidationTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun validatorAcceptsValidRegexAndFlagsInvalidOnes() = runTest {
    val validator = FindRegexValidator(QuickJsScriptEngine(Dispatchers.Default))
    assertEquals(FindRegexValidation.Valid, validator.validate("/status:(\\d+)/gi"))
    assertEquals(FindRegexValidation.Valid, validator.validate("plain text"))

    val invalid = assertIs<FindRegexValidation.Invalid>(validator.validate("/[unclosed/g"))
    val syntax = assertIs<FindRegexProblem.InvalidSyntax>(invalid.problem)
    assertTrue(!syntax.detail.isNullOrBlank())
    assertEquals(3, RegexPlacement.SlashCommand.code)

    val good = RegexScript(id = UuidV7IdFactory.newId(), scriptName = "Good", findRegex = "/ok/g", replaceString = "OK")
    val bad = RegexScript(id = UuidV7IdFactory.newId(), scriptName = "Bad", findRegex = "/[oops/g", replaceString = "")
    assertEquals(setOf(bad.id), validator.invalidScriptIds(listOf(good, bad)))
  }

  @Test
  fun exportedZipAndSingleScriptRoundTripThroughImporters() = runTest {
    val first = RegexScript(
      id = UuidV7IdFactory.newId(),
      scriptName = "Status panel",
      findRegex = "/<status>(.*?)<\\/status>/gs",
      replaceString = "<div>$1</div>",
      placement = listOf(RegexPlacement.AiOutput.code),
      markdownOnly = true,
    )
    val second = RegexScript(
      id = UuidV7IdFactory.newId(),
      scriptName = "Trim tags",
      findRegex = "/\\[ooc\\]/gi",
      replaceString = "",
      placement = listOf(RegexPlacement.UserInput.code, RegexPlacement.AiOutput.code),
      promptOnly = true,
    )
    val set = RegexSet(id = UuidV7IdFactory.newId(), name = "Fantasy UI", scripts = listOf(first, second))

    withDatabase { repository, _, _ ->
      repository.save(set)
      val exporter = RegexSetExport(repository, JvmRegexZipWriter())

      val zipFile = directory.resolve("Fantasy UI.zip")
      assertEquals(RegexSetExportResult.Exported, exporter.exportSet(set.id, DesktopExportDestination(zipFile)))

      val importer = RegexSetZipImporter(JvmRegexZipReader(), repository, UuidV7IdFactory)
      val imported = assertIs<RegexSetZipImportResult.Imported>(importer.import(DesktopPickedFile(zipFile)))
      assertEquals("Fantasy UI", imported.set.name)
      assertEquals(listOf("Status panel", "Trim tags"), imported.set.scripts.map(RegexScript::scriptName))
      assertEquals(listOf(first.findRegex, second.findRegex), imported.set.scripts.map(RegexScript::findRegex))

      val jsonFile = directory.resolve("${regexScriptExportName(first.scriptName)}.json")
      assertEquals(
        RegexSetExportResult.Exported,
        exporter.exportScript(set.id, first.id, DesktopExportDestination(jsonFile)),
      )
      val reader = RegexScriptFileReader(UuidV7IdFactory)
      val readBack = assertIs<RegexScriptFileRead.Parsed>(reader.read(DesktopPickedFile(jsonFile)))
      assertEquals(1, readBack.scripts.size)
      assertEquals(first.scriptName, readBack.scripts.single().scriptName)
      assertEquals(first.findRegex, readBack.scripts.single().findRegex)
      assertEquals(first.replaceString, readBack.scripts.single().replaceString)
    }
  }

  @Test
  fun aScriptFileThatFailsToOpenIsNoRegexScriptAndLeavesItsCause() = runTest {
    val refused = object : PickedFile {
      override val name = "refused.json"

      override fun open(): OpenedFile = throw SecurityException("no access")
    }
    RecordedFallbacks().use { fallbacks ->
      assertEquals(RegexScriptFileRead.NotRegexScripts, RegexScriptFileReader(UuidV7IdFactory).read(refused))
      assertContains(fallbacks.entries.single(), "java.lang.SecurityException")
    }
  }

  @Test
  fun observeNewestFirstReportsOrderAndLiveChatCounts() = runTest {
    val older = RegexSet(id = UuidV7IdFactory.newId(), name = "Older")
    val newer = RegexSet(id = UuidV7IdFactory.newId(), name = "Newer")

    withDatabase { repository, reads, (chatA, chatB) ->
      repository.save(older)
      repository.save(newer)
      repository.attachToChat(chatA, older.id)
      repository.attachToChat(chatB, older.id)

      val listed = reads.observeNewestFirst().first()
      assertEquals(listOf("Newer", "Older"), listed.map { it.set.name })
      assertEquals(listOf(0, 2), listed.map { it.chatCount })
      assertEquals(2, reads.observeListed(older.id).first()?.chatCount)
      assertEquals(0, reads.chatCount(newer.id))
    }
  }

  private suspend fun withDatabase(block: suspend (RegexSetRepository, RegexSetReads, Pair<Uuid, Uuid>) -> Unit) {
    ChatLibrary(directory).use { chats ->
      val character = chats.character()
      val chatA = chats.started(chats.newChat(character)).id
      val chatB = chats.started(chats.newChat(character)).id
      val clock = UpdatedAtClock(TestClock(epochMillis = 1_000))
      val repo = RegexSetRepository(
        database = chats.database,
        dao = chats.database.regexSetDao(),
        chats = ChatLookup(chats.database.chatDao()),
        clock = clock,
        tombstones = Tombstones(chats.database, clock),
      )
      block(repo, RegexSetReads(chats.database.regexSetDao()), chatA to chatB)
    }
  }
}
