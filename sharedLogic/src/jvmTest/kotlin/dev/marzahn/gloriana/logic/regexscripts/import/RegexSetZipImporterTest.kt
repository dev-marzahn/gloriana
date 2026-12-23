package dev.marzahn.gloriana.logic.regexscripts.import

import dev.marzahn.gloriana.logic.characters.CardFixtures
import dev.marzahn.gloriana.logic.characters.CharacterLibrary
import dev.marzahn.gloriana.logic.characters.DesktopPickedFile
import dev.marzahn.gloriana.logic.debug.RenderingFixtures
import dev.marzahn.gloriana.logic.files.ByteSource
import dev.marzahn.gloriana.logic.files.OpenedFile
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.files.ZipFixtures
import dev.marzahn.gloriana.logic.files.ZipLimits
import dev.marzahn.gloriana.logic.regexscripts.RegexScriptJson
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class RegexSetZipImporterTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun importsSillyTavernRegexJsonZipAsOneSetFieldForFieldAndSkipsInvalidFiles() = runTest {
    val fixtureScript = RenderingFixtures.byName("regex-to-html").regexScripts.single().script
    val customScriptText = """
      {
        "id": "custom-script-2",
        "scriptName": "Highlight Quotes",
        "findRegex": "/\"([^\"]+)\"/g",
        "replaceString": "<q>$1</q>",
        "trimStrings": ["\""],
        "placement": [1, 2, 6],
        "disabled": true,
        "markdownOnly": true,
        "promptOnly": false,
        "runOnEdit": true,
        "substituteRegex": 2,
        "minDepth": 1,
        "maxDepth": 8,
        "futureField": "preserved"
      }
    """.trimIndent()
    val customScriptJson = Json.parseToJsonElement(customScriptText).jsonObject
    val zipBytes = CardFixtures.zip(
      "01-fixture.json" to fixtureScript.toString().encodeToByteArray(),
      "notes.txt" to "not json".encodeToByteArray(),
      "broken.json" to """{"scriptName":"missing findRegex"}""".encodeToByteArray(),
      "array.json" to "[$customScriptText]".encodeToByteArray(),
      "bad-utf8.json" to byteArrayOf(0xFF.toByte(), 0xFE.toByte()),
      "../escape.json" to customScriptText.encodeToByteArray(),
      "nested/02-custom.json" to customScriptText.encodeToByteArray(),
    )
    val zipPath = directory.resolve("Story Formatting.zip")
    Files.write(zipPath, zipBytes)

    CharacterLibrary(directory.resolve("library")).use { library ->
      val importer = RegexSetZipImporter(JvmRegexZipReader(), library.regexSets, UuidV7IdFactory)
      val outcome = importer.import(DesktopPickedFile(zipPath))

      val imported = assertIs<RegexSetZipImportResult.Imported>(outcome)
      assertEquals("Story Formatting", imported.set.name)
      assertEquals(2, imported.set.scripts.size)
      assertEquals(fixtureScript, RegexScriptJson.toJsonObject(imported.set.scripts[0]))
      assertEquals(customScriptJson, RegexScriptJson.toJsonObject(imported.set.scripts[1]))
      assertEquals(
        listOf(
          SkippedRegexZipEntry("notes.txt", RegexZipSkipReason.NotARegexScript),
          SkippedRegexZipEntry("broken.json", RegexZipSkipReason.NotARegexScript),
          SkippedRegexZipEntry("array.json", RegexZipSkipReason.NotARegexScript),
          SkippedRegexZipEntry("bad-utf8.json", RegexZipSkipReason.NotARegexScript),
          SkippedRegexZipEntry("../escape.json", RegexZipSkipReason.Unsafe),
        ),
        imported.skippedFiles,
      )
      assertEquals(listOf(imported.set), library.regexSets.all())
    }
  }

  @Test
  fun importsFromStreamingPickedFileAndReportsNoValidScriptsWhenAllEntriesInvalid() = runTest {
    val validJson = """
      {
        "id": "stream-1",
        "scriptName": "Streamed",
        "findRegex": "/a/g",
        "replaceString": "b",
        "trimStrings": [],
        "placement": [2],
        "disabled": false,
        "markdownOnly": true,
        "promptOnly": false,
        "runOnEdit": false,
        "substituteRegex": 0,
        "minDepth": null,
        "maxDepth": null
      }
    """.trimIndent()
    val validZip = CardFixtures.zip("rule.json" to validJson.encodeToByteArray())
    val invalidZip = CardFixtures.zip(
      "readme.md" to "hello".encodeToByteArray(),
      "empty.json" to "[]".encodeToByteArray(),
    )

    CharacterLibrary(directory.resolve("library")).use { library ->
      val importer = RegexSetZipImporter(JvmRegexZipReader(), library.regexSets, UuidV7IdFactory)

      val streamed = assertIs<RegexSetZipImportResult.Imported>(
        importer.import(streamOnlyFile("Streamed Set.ZIP", validZip)),
      )
      assertEquals("Streamed Set", streamed.set.name)
      assertEquals(
        Json.parseToJsonElement(validJson).jsonObject,
        RegexScriptJson.toJsonObject(streamed.set.scripts.single()),
      )
      assertEquals(emptyList(), streamed.skippedFiles)

      val emptyOutcome = assertIs<RegexSetZipImportResult.NoValidScripts>(
        importer.import(streamOnlyFile("No Scripts.zip", invalidZip)),
      )
      assertEquals(
        listOf(
          SkippedRegexZipEntry("readme.md", RegexZipSkipReason.NotARegexScript),
          SkippedRegexZipEntry("empty.json", RegexZipSkipReason.NotARegexScript),
        ),
        emptyOutcome.skippedFiles,
      )
      assertEquals(1, library.regexSets.all().size)
    }
  }

  @Test
  fun aTooLargeAndADamagedFileAreSkippedWithTheirReasons() = runTest {
    val script = """{"scriptName": "Tides", "findRegex": "/tide/g", "replaceString": "wave"}""".encodeToByteArray()
    val honest = CardFixtures.zip("huge.json" to script, "torn.json" to script, "tides.json" to script)
    val oversized = ZipFixtures.declareSizes(
      honest,
      entryName = "huge.json",
      size = ZipLimits.REGEX_SCRIPT_BYTES + 1,
      compressedSize = ZipLimits.REGEX_SCRIPT_BYTES,
    )
    val zipPath = directory.resolve("Harbour.zip")
    Files.write(zipPath, ZipFixtures.corruptCentralCrc(oversized, "torn.json"))

    CharacterLibrary(directory.resolve("library")).use { library ->
      val importer = RegexSetZipImporter(JvmRegexZipReader(), library.regexSets, UuidV7IdFactory)

      val imported = assertIs<RegexSetZipImportResult.Imported>(importer.import(DesktopPickedFile(zipPath)))

      assertEquals(listOf("Tides"), imported.set.scripts.map { it.scriptName })
      assertEquals(
        listOf(
          SkippedRegexZipEntry("huge.json", RegexZipSkipReason.TooLarge),
          SkippedRegexZipEntry("torn.json", RegexZipSkipReason.Damaged),
        ),
        imported.skippedFiles,
      )
    }
  }

  @Test
  fun damagedOrUnavailableZipFailsWithoutSavingAnything() = runTest {
    val badPath = directory.resolve("corrupt.zip")
    Files.writeString(badPath, "not a zip archive")
    val unavailable = object : PickedFile {
      override val name = "missing.zip"

      override fun open(): OpenedFile = OpenedFile.Unavailable
    }

    CharacterLibrary(directory.resolve("library")).use { library ->
      val importer = RegexSetZipImporter(JvmRegexZipReader(), library.regexSets, UuidV7IdFactory)

      assertEquals(
        RegexSetZipImportResult.Failed(RegexSetZipImportFailure.Damaged),
        importer.import(DesktopPickedFile(badPath)),
      )
      assertEquals(
        RegexSetZipImportResult.Failed(RegexSetZipImportFailure.CantBeOpened),
        importer.import(unavailable),
      )
      assertEquals(emptyList(), library.regexSets.all())
    }
  }
}

private fun streamOnlyFile(name: String, bytes: ByteArray): PickedFile = object : PickedFile {
  override val name: String = name

  override fun open(): OpenedFile = OpenedFile.Opened(
    object : ByteSource {
      private val input = ByteArrayInputStream(bytes)

      override fun read(into: ByteArray, offset: Int, length: Int): Int = input.read(into, offset, length)

      override fun close() = input.close()
    },
  )
}
