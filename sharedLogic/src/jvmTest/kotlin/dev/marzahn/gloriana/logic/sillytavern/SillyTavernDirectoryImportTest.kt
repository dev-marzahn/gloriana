package dev.marzahn.gloriana.logic.sillytavern

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.assets.AvatarPicker
import dev.marzahn.gloriana.logic.bulkimport.BulkFileClassifier
import dev.marzahn.gloriana.logic.bulkimport.BulkImportProblem
import dev.marzahn.gloriana.logic.bulkimport.BulkImportReport
import dev.marzahn.gloriana.logic.bulkimport.BulkImportSource
import dev.marzahn.gloriana.logic.bulkimport.BulkImportedDetail
import dev.marzahn.gloriana.logic.bulkimport.BulkImporter
import dev.marzahn.gloriana.logic.bulkimport.BulkImports
import dev.marzahn.gloriana.logic.bulkimport.BulkItemKind
import dev.marzahn.gloriana.logic.bulkimport.BulkSkipReason
import dev.marzahn.gloriana.logic.bulkimport.BulkSourceKind
import dev.marzahn.gloriana.logic.bulkimport.BulkWriterStores
import dev.marzahn.gloriana.logic.bulkimport.ControllableKeepAlive
import dev.marzahn.gloriana.logic.bulkimport.DesktopPickedFolder
import dev.marzahn.gloriana.logic.bulkimport.JvmBulkZipOpener
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryChoice
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryQuestion
import dev.marzahn.gloriana.logic.characters.files.JvmAvatarFiles
import dev.marzahn.gloriana.logic.characters.files.JvmCardReader
import dev.marzahn.gloriana.logic.chat.ChatImport
import dev.marzahn.gloriana.logic.chat.ChatLibrary
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.storage.ChatWrites
import dev.marzahn.gloriana.logic.files.ByteSink
import dev.marzahn.gloriana.logic.files.ExportDestination
import dev.marzahn.gloriana.logic.files.ExportWrite
import dev.marzahn.gloriana.logic.files.stripFileExtension
import dev.marzahn.gloriana.logic.fixtures.ImportSearchFixtures
import dev.marzahn.gloriana.logic.importing.ImportOutcome
import dev.marzahn.gloriana.logic.importing.ImportTaskState
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.lorebook.ChatCast
import dev.marzahn.gloriana.logic.lorebook.LorebookExport
import dev.marzahn.gloriana.logic.lorebook.LorebookExportResult
import dev.marzahn.gloriana.logic.lorebook.LorebookLibrary
import dev.marzahn.gloriana.logic.lorebook.file.CharacterFileNames
import dev.marzahn.gloriana.logic.lorebook.file.LorebookFileRead
import dev.marzahn.gloriana.logic.lorebook.file.LorebookJson
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookLinkSaves
import dev.marzahn.gloriana.logic.personas.PersonaImport
import dev.marzahn.gloriana.logic.personas.storage.PersonaWrites
import dev.marzahn.gloriana.logic.presets.PresetExportResult
import dev.marzahn.gloriana.logic.presets.file.PresetJsonReader
import dev.marzahn.gloriana.logic.regexscripts.import.JvmRegexZipReader
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetLinkSaves
import dev.marzahn.gloriana.logic.storage.Tombstones
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.storage.attachmentRows
import dev.marzahn.gloriana.logic.storage.characterLookup
import dev.marzahn.gloriana.logic.storage.lorebookLinkRemoval
import dev.marzahn.gloriana.logic.storage.tagLinkStore
import dev.marzahn.gloriana.logic.storage.variableRowWrites
import dev.marzahn.gloriana.logic.tags.TagRepository
import dev.marzahn.gloriana.logic.tags.tagKey
import dev.marzahn.gloriana.logic.tasks.TaskRunner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.stream.Collectors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SillyTavernDirectoryImportTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun importsFixtureWithManifestCountsSkippedKindsAndSamplers() = runTest {
    val manifest = readFixtureManifest()
    val counts = manifest.getValue("counts").jsonObject
    val expectedSamplers = manifest.getValue("presetWithSamplers").jsonObject

    SillyTavernHarness(directory.resolve("d1")).use { harness ->
      val outcome = harness.importer.import(
        source = BulkImportSource.SillyTavernDataFolder(
          DesktopPickedFolder(ImportSearchFixtures.sillyTavernDataDir),
        ),
        alreadyInLibrary = failIfAsked(),
      )
      val report = assertIs<ImportOutcome.Completed<BulkImportReport>>(outcome).report

      assertTrue(report.failed.isEmpty(), "Expected no failures, got ${report.failed}")
      assertEquals(counts.intOf("characters"), report.importedCount(BulkItemKind.Character))
      assertEquals(counts.intOf("personas"), report.importedCount(BulkItemKind.Persona))
      assertEquals(counts.intOf("lorebooks"), report.importedCount(BulkItemKind.Lorebook))
      assertEquals(counts.intOf("presets"), report.importedCount(BulkItemKind.Preset))
      assertEquals(counts.intOf("regexSets"), report.importedCount(BulkItemKind.RegexSet))
      assertEquals(counts.intOf("chats"), report.importedCount(BulkItemKind.Chat))

      val regexDetail = assertIs<BulkImportedDetail.RegexSet>(
        report.imported.single { it.kind == BulkItemKind.RegexSet }.detail,
      )
      assertEquals(counts.intOf("regexScripts"), regexDetail.replacementCount)

      assertEquals(
        counts.intOf("skippedGroupChats"),
        report.skipped.count { it.kind == BulkItemKind.Chat && it.reason is BulkSkipReason.GroupChat },
      )
      assertEquals(
        counts.intOf("skippedOrphanChats"),
        report.skippedCount(BulkItemKind.Chat, BulkSkipReason.MissingCharacter),
      )
      assertEquals(
        counts.intOf("skippedThemes"),
        report.skippedCount(BulkItemKind.Theme, BulkSkipReason.UnsupportedKind),
      )
      assertEquals(
        counts.intOf("skippedSettings"),
        report.skippedCount(BulkItemKind.Settings, BulkSkipReason.UnsupportedKind),
      )
      assertEquals(
        counts.intOf("skippedSecrets"),
        report.skippedCount(BulkItemKind.ApiKeys, BulkSkipReason.SecretsNotImported),
      )
      assertEquals(1, report.skippedCount(BulkItemKind.Group, BulkSkipReason.UnsupportedKind))

      val voyagerOffer = report.samplerOffers.single { it.presetName == "Voyager" }
      val voyagerSamplers = voyagerOffer.samplers.onConnection
      assertEquals(expectedSamplers.getValue("temperature").jsonPrimitive.double, voyagerSamplers.temperature)
      assertEquals(expectedSamplers.getValue("topP").jsonPrimitive.double, voyagerSamplers.topP)
      assertEquals(expectedSamplers.getValue("topK").jsonPrimitive.int.toLong(), voyagerSamplers.topK)
      assertEquals(expectedSamplers.getValue("frequencyPenalty").jsonPrimitive.double, voyagerSamplers.frequencyPenalty)
      assertEquals(expectedSamplers.getValue("presencePenalty").jsonPrimitive.double, voyagerSamplers.presencePenalty)
      assertEquals(expectedSamplers.getValue("seed").jsonPrimitive.int.toLong(), voyagerSamplers.seed)

      val importedPersonas = harness.chats.personas.repository.personas().first()
      val rowan = importedPersonas.first { it.fields.name == "Rowan" }
      val sage = importedPersonas.first { it.fields.name == "Sage" }
      assertNotNull(rowan.fields.avatar)
      assertNotNull(sage.fields.avatar)
    }
  }

  @Test
  fun keepsProxyCustomEndpointAndSecretsMarkersOutOfStorageAndExports() = runTest {
    val manifest = readFixtureManifest()
    val markers = manifest.getValue("markers").jsonObject.values.map { it.jsonPrimitive.content }

    val appDir = directory.resolve("d2-d3")
    SillyTavernHarness(appDir).use { harness ->
      val outcome = harness.importer.import(
        source = BulkImportSource.SillyTavernDataFolder(
          DesktopPickedFolder(ImportSearchFixtures.sillyTavernDataDir),
        ),
        alreadyInLibrary = failIfAsked(),
      )
      val report = assertIs<ImportOutcome.Completed<BulkImportReport>>(outcome).report

      val voyagerItem = report.imported.single { it.kind == BulkItemKind.Preset && it.name == "Voyager" }
      val voyagerDetail = assertIs<BulkImportedDetail.Preset>(voyagerItem.detail)
      assertTrue(voyagerDetail.credentialsSkipped)
      assertTrue(voyagerDetail.hasSamplers)

      val secretsSkipped = report.skipped.single { it.kind == BulkItemKind.ApiKeys }
      assertEquals(BulkSkipReason.SecretsNotImported, secretsSkipped.reason)

      val exportedTexts = mutableListOf<String>()
      for (preset in report.imported.filter { it.kind == BulkItemKind.Preset }) {
        val bytes = captureExport { dest ->
          assertEquals(PresetExportResult.Exported, harness.chats.presets.repository.export(preset.id, dest))
        }
        exportedTexts += bytes.decodeToString()
      }
      for (lorebook in report.imported.filter { it.kind == BulkItemKind.Lorebook }) {
        val bytes = captureExport { dest ->
          assertEquals(LorebookExportResult.Exported, harness.lorebookExport.export(lorebook.id, dest))
        }
        exportedTexts += bytes.decodeToString()
      }

      for (marker in markers) {
        for (exported in exportedTexts) {
          assertFalse(marker in exported, "Marker $marker leaked into export")
        }
        assertNoMarkerOnDisk(appDir, marker)
      }
    }
  }

  @Test
  fun exportsLorebookWithEveryEntryFieldEqualToSource() = runTest {
    SillyTavernHarness(directory.resolve("d4")).use { harness ->
      val outcome = harness.importer.import(
        source = BulkImportSource.SillyTavernDataFolder(
          DesktopPickedFolder(ImportSearchFixtures.sillyTavernDataDir),
        ),
        alreadyInLibrary = failIfAsked(),
      )
      val report = assertIs<ImportOutcome.Completed<BulkImportReport>>(outcome).report

      val mistItem = report.imported.single { it.kind == BulkItemKind.Lorebook && it.name == "Mist Valleys" }
      val exportedText = captureExport { dest ->
        assertEquals(LorebookExportResult.Exported, harness.lorebookExport.export(mistItem.id, dest))
      }.decodeToString()
      val sourceText = Files.readString(ImportSearchFixtures.sillyTavernDataDir.resolve("worlds/MistValleys.json"))
      val emptyNames = CharacterFileNames(emptyList())
      val sourceParsed = assertIs<LorebookFileRead.Read>(
        LorebookJson.read(sourceText, "Mist Valleys", UuidV7IdFactory, emptyNames),
      ).lorebook
      val exportedParsed = assertIs<LorebookFileRead.Read>(
        LorebookJson.read(exportedText, "Mist Valleys", UuidV7IdFactory, emptyNames),
      ).lorebook
      assertEquals(sourceParsed.name, exportedParsed.name)
      assertEquals(sourceParsed.entries.map { it.fields }, exportedParsed.entries.map { it.fields })
      assertLorebookJsonEntriesMatch(
        sourceJson = sourceText,
        exportedJson = exportedText,
        ignoreCharacterFilter = false,
      )

      val harborItem = report.imported.single { it.kind == BulkItemKind.Lorebook && it.name == "Harbor Chronicles" }
      val harborExported = captureExport { dest ->
        assertEquals(LorebookExportResult.Exported, harness.lorebookExport.export(harborItem.id, dest))
      }.decodeToString()
      val harborSource = Files.readString(
        ImportSearchFixtures.sillyTavernDataDir.resolve("worlds/HarborChronicles.json"),
      )
      assertLorebookJsonEntriesMatch(
        sourceJson = harborSource,
        exportedJson = harborExported,
        ignoreCharacterFilter = true,
      )
    }
  }

  private fun assertLorebookJsonEntriesMatch(
    sourceJson: String,
    exportedJson: String,
    ignoreCharacterFilter: Boolean,
  ) {
    val sourceRoot = Json.parseToJsonElement(sourceJson).jsonObject
    val exportedRoot = Json.parseToJsonElement(exportedJson).jsonObject
    assertEquals(sourceRoot["name"], exportedRoot["name"])
    for ((entryKey, rawEntry) in sourceRoot.getValue("entries").jsonObject) {
      val sourceFields = rawEntry.jsonObject
      val exportedFields = exportedRoot.getValue("entries").jsonObject.getValue(entryKey).jsonObject
      for ((fieldKey, fieldValue) in sourceFields) {
        when (fieldKey) {
          "characterFilter" -> if (!ignoreCharacterFilter) assertEquals(fieldValue, exportedFields[fieldKey])
          "role" -> assertEquals(0, exportedFields[fieldKey]?.jsonPrimitive?.int)
          "delayUntilRecursion" -> assertEquals(0, exportedFields[fieldKey]?.jsonPrimitive?.int)
          else -> assertEquals(fieldValue, exportedFields[fieldKey], "Entry $entryKey field '$fieldKey' differed")
        }
      }
    }
  }

  @Test
  fun importsChatsInOrderBoundToCharacterAndPersonaWithSwipesAndHiddenFlags() = runTest {
    val manifest = readFixtureManifest()
    val expectedChats = manifest.getValue("chats").jsonArray

    SillyTavernHarness(directory.resolve("d5")).use { harness ->
      val outcome = harness.importer.import(
        source = BulkImportSource.SillyTavernDataFolder(
          DesktopPickedFolder(ImportSearchFixtures.sillyTavernDataDir),
        ),
        alreadyInLibrary = failIfAsked(),
      )
      val report = assertIs<ImportOutcome.Completed<BulkImportReport>>(outcome).report

      val characterIdByName = report.imported
        .filter { it.kind == BulkItemKind.Character }
        .associate { it.name to it.id }
      val personaIdByName = report.imported
        .filter { it.kind == BulkItemKind.Persona }
        .associate { it.name to it.id }
      val chatItems = report.imported.filter { it.kind == BulkItemKind.Chat }
      assertEquals(expectedChats.size, chatItems.size)

      for (entry in expectedChats) {
        val obj = entry.jsonObject
        val expectedCharName = obj.getValue("character").jsonPrimitive.content
        val expectedFile = obj.getValue("file").jsonPrimitive.content
        val expectedTitle = stripFileExtension(expectedFile.substringAfterLast('/'))
        val expectedCount = obj.getValue("messageCount").jsonPrimitive.int

        val chatItem = chatItems.single { it.name == expectedTitle }
        val detail = assertIs<BulkImportedDetail.ChatMessages>(chatItem.detail)
        assertEquals(expectedCount, detail.messageCount)

        val storedChat = assertNotNull(harness.chats.repository.chat(chatItem.id).first())
        assertEquals(listOf(characterIdByName.getValue(expectedCharName)), storedChat.characterIds)
        val expectedPersonaName = if (expectedCharName == "Bryn") "Sage" else "Rowan"
        assertEquals(personaIdByName.getValue(expectedPersonaName), storedChat.personaId)

        val messages = harness.chats.repository.messages(chatItem.id).first()
        assertEquals(expectedCount, messages.size)
        assertEquals(messages.map { it.position }.sorted(), messages.map { it.position })
      }

      val aldenFirst = chatItems.single { it.name == "Alden - 2026-11-01@10h00m00s" }
      val aldenFirstMessages = harness.chats.repository.messages(aldenFirst.id).first()
      assertEquals(
        listOf(MessageRole.Character, MessageRole.User, MessageRole.Character),
        aldenFirstMessages.map { it.role },
      )
      assertEquals(2, aldenFirstMessages[0].swipeCount)
      assertEquals("The lantern is trimmed for the night.", aldenFirstMessages[0].shown.text)
      assertEquals("Did the packet boat clear the bar?", aldenFirstMessages[1].shown.text)
      assertEquals("Half an hour ago, under reefed sail.", aldenFirstMessages[2].shown.text)

      val aldenSecond = chatItems.single { it.name == "Alden - 2026-11-02@14h30m00s" }
      val aldenSecondMessages = harness.chats.repository.messages(aldenSecond.id).first()
      assertFalse(aldenSecondMessages[0].hidden)
      assertTrue(aldenSecondMessages[1].hidden)
      assertEquals("Hidden note about the barometer.", aldenSecondMessages[1].shown.text)
    }
  }

  @Test
  fun mapsCharacterTagsCaseInsensitivelyAndLorebookTagFilterIdsToTagNames() = runTest {
    val manifest = readFixtureManifest()
    val expectedCharacterTags = manifest.getValue("characterTags").jsonObject
    val expectedFilters = manifest.getValue("lorebookTagFilters").jsonArray

    SillyTavernHarness(directory.resolve("d6")).use { harness ->
      val outcome = harness.importer.import(
        source = BulkImportSource.SillyTavernDataFolder(
          DesktopPickedFolder(ImportSearchFixtures.sillyTavernDataDir),
        ),
        alreadyInLibrary = failIfAsked(),
      )
      val report = assertIs<ImportOutcome.Completed<BulkImportReport>>(outcome).report

      val characterIdByName = report.imported
        .filter { it.kind == BulkItemKind.Character }
        .associate { it.name to it.id }

      for ((charName, rawExpected) in expectedCharacterTags) {
        val expectedKeys = rawExpected.jsonArray.map { tagKey(it.jsonPrimitive.content) }.toSet()
        val actualTags = harness.tags.currentTagsOf(LibraryItemKind.Character, characterIdByName.getValue(charName))
        val actualKeys = actualTags.map { tagKey(it.name) }.toSet()
        assertEquals(expectedKeys, actualKeys, "Tags for $charName did not match")
        assertEquals(actualKeys.size, actualTags.size, "Duplicate case-variant tags found for $charName")
      }

      val allTags = harness.tags.tags().first()
      assertEquals(allTags.map { tagKey(it.name) }.toSet().size, allTags.size)

      val harborId = report.imported.single { it.kind == BulkItemKind.Lorebook && it.name == "Harbor Chronicles" }.id
      val harbor = assertNotNull(harness.lorebooks.repository.lorebook(harborId).first())
      val entryByComment = harbor.entries.associateBy { it.fields.comment }

      for (rawFilter in expectedFilters) {
        val obj = rawFilter.jsonObject
        val comment = obj.getValue("comment").jsonPrimitive.content
        val exclude = obj.getValue("exclude").jsonPrimitive.boolean
        val expectedNames = obj.getValue("expectedTagNames").jsonArray.map { it.jsonPrimitive.content }
        val filter = entryByComment.getValue(comment).fields.characterFilter
        assertEquals(exclude, filter.exclude, "Exclude mismatch for $comment")
        assertEquals(expectedNames, filter.tags, "Mapped tag names mismatch for $comment")
      }

      val sextantFilter = entryByComment.getValue("Navigator sextant").fields.characterFilter
      assertEquals(listOf(characterIdByName.getValue("Bryn")), sextantFilter.characterIds)

      val aldenId = characterIdByName.getValue("Alden")
      val caelId = characterIdByName.getValue("Cael")
      val daraId = characterIdByName.getValue("Dara")
      val aldenCast = ChatCast.of(
        setOf(aldenId),
        harness.tags.currentTagsOf(LibraryItemKind.Character, aldenId).map { it.name },
      )
      val caelCast = ChatCast.of(
        setOf(caelId),
        harness.tags.currentTagsOf(LibraryItemKind.Character, caelId).map { it.name },
      )
      val daraCast = ChatCast.of(
        setOf(daraId),
        harness.tags.currentTagsOf(LibraryItemKind.Character, daraId).map { it.name },
      )
      assertTrue(entryByComment.getValue("Harbor belltower").fields.characterFilter.admits(aldenCast))
      assertFalse(entryByComment.getValue("Harbor belltower").fields.characterFilter.admits(daraCast))
      assertTrue(entryByComment.getValue("Restricted tide chart").fields.characterFilter.admits(aldenCast))
      assertFalse(entryByComment.getValue("Restricted tide chart").fields.characterFilter.admits(caelCast))
    }
  }

  @Test
  fun skipsGroupChatWithMembersOrphanChatAndChatOfLeftOutCharacter() = runTest {
    SillyTavernHarness(directory.resolve("d7")).use { harness ->
      val firstOutcome = harness.importer.import(
        source = BulkImportSource.SillyTavernDataFolder(
          DesktopPickedFolder(ImportSearchFixtures.sillyTavernDataDir),
        ),
        alreadyInLibrary = failIfAsked(),
      )
      val firstReport = assertIs<ImportOutcome.Completed<BulkImportReport>>(firstOutcome).report

      val groupSkip = firstReport.skipped.single {
        it.kind == BulkItemKind.Chat && it.reason is BulkSkipReason.GroupChat
      }
      assertEquals("Alden, Bryn", groupSkip.name)
      assertEquals(listOf("Alden", "Bryn"), assertIs<BulkSkipReason.GroupChat>(groupSkip.reason).members)

      val orphanSkip = firstReport.skipped.single {
        it.kind == BulkItemKind.Chat && it.reason == BulkSkipReason.MissingCharacter
      }
      assertEquals("MissingCharacter", orphanSkip.name)

      val secondOutcome = harness.importer.import(
        source = BulkImportSource.SillyTavernDataFolder(
          DesktopPickedFolder(ImportSearchFixtures.sillyTavernDataDir),
        ),
        alreadyInLibrary = AlreadyInLibraryQuestion {
          AlreadyInLibraryAnswer(AlreadyInLibraryChoice.Cancel, forTheRestOfThePick = true)
        },
      )
      val secondReport = assertIs<ImportOutcome.Completed<BulkImportReport>>(secondOutcome).report
      assertTrue(secondReport.imported.isEmpty())
      assertEquals(4, secondReport.skippedCount(BulkItemKind.Character, BulkSkipReason.DuplicateLeftOut))
      assertEquals(2, secondReport.skippedCount(BulkItemKind.Persona, BulkSkipReason.AlreadyInLibrary))
      assertEquals(2, secondReport.skippedCount(BulkItemKind.Lorebook, BulkSkipReason.AlreadyInLibrary))
      assertEquals(2, secondReport.skippedCount(BulkItemKind.Preset, BulkSkipReason.AlreadyInLibrary))
      assertEquals(1, secondReport.skippedCount(BulkItemKind.RegexSet, BulkSkipReason.AlreadyInLibrary))
      assertEquals(3, secondReport.skippedCount(BulkItemKind.Chat, BulkSkipReason.CharacterNotImported))
    }
  }

  @Test
  fun autoDetectsSillyTavernFolderAndRejectsNonSillyTavernFolderWhenRequested() = runTest {
    SillyTavernHarness(directory.resolve("detect")).use { harness ->
      val autoOutcome = harness.importer.import(
        source = BulkImportSource.Folder(
          DesktopPickedFolder(ImportSearchFixtures.sillyTavernDataDir),
        ),
        alreadyInLibrary = failIfAsked(),
      )
      val autoReport = assertIs<ImportOutcome.Completed<BulkImportReport>>(autoOutcome).report
      assertEquals(4, autoReport.importedCount(BulkItemKind.Character))
      assertEquals(3, autoReport.importedCount(BulkItemKind.Chat))

      val plainDir = Files.createDirectories(directory.resolve("plain-folder"))
      Files.writeString(plainDir.resolve("notes.txt"), "hello")
      val rejected = harness.importer.import(
        source = BulkImportSource.SillyTavernDataFolder(DesktopPickedFolder(plainDir)),
        alreadyInLibrary = failIfAsked(),
      )
      assertEquals(ImportOutcome.Failed(BulkImportProblem.NotASillyTavernDataFolder), rejected)
    }
  }

  @Test
  fun bindsChatsByAvatarFileStemWhenTwoCharactersShareDisplayName() = runTest {
    val stDir = Files.createDirectories(directory.resolve("two-cards-same-name"))
    val charsDir = Files.createDirectories(stDir.resolve("characters"))
    val aldenCard = ImportSearchFixtures.sillyTavernDataDir.resolve("characters/Alden.png")
    Files.copy(aldenCard, charsDir.resolve("Alden.png"))
    Files.copy(aldenCard, charsDir.resolve("Alden1.png"))
    Files.writeString(stDir.resolve("settings.json"), "{}")
    val aldenChatDir = Files.createDirectories(stDir.resolve("chats/Alden"))
    Files.writeString(
      aldenChatDir.resolve("first.jsonl"),
      """
      {"user_name":"Rowan","character_name":"Alden"}
      {"name":"Alden","is_user":false,"is_system":false,"mes":"From Alden.png"}
      """.trimIndent(),
    )
    val alden1ChatDir = Files.createDirectories(stDir.resolve("chats/Alden1"))
    Files.writeString(
      alden1ChatDir.resolve("second.jsonl"),
      """
      {"user_name":"Rowan","character_name":"Alden"}
      {"name":"Alden","is_user":false,"is_system":false,"mes":"From Alden1.png"}
      """.trimIndent(),
    )

    SillyTavernHarness(directory.resolve("two-cards-db")).use { harness ->
      val outcome = harness.importer.import(
        source = BulkImportSource.SillyTavernDataFolder(DesktopPickedFolder(stDir)),
        alreadyInLibrary = AlreadyInLibraryQuestion {
          AlreadyInLibraryAnswer(AlreadyInLibraryChoice.Copy, forTheRestOfThePick = true)
        },
      )
      val report = assertIs<ImportOutcome.Completed<BulkImportReport>>(outcome).report
      val importedCharacters = report.imported.filter { it.kind == BulkItemKind.Character }
      assertEquals(2, importedCharacters.size)
      val aldenId = importedCharacters[0].id
      val alden1Id = importedCharacters[1].id

      val firstChatItem = report.imported.single { it.kind == BulkItemKind.Chat && it.name == "first" }
      val secondChatItem = report.imported.single { it.kind == BulkItemKind.Chat && it.name == "second" }
      val firstChat = assertNotNull(harness.chats.repository.chat(firstChatItem.id).first())
      val secondChat = assertNotNull(harness.chats.repository.chat(secondChatItem.id).first())
      assertEquals(listOf(aldenId), firstChat.characterIds)
      assertEquals(listOf(alden1Id), secondChat.characterIds)
    }
  }

  @Test
  fun folderWithRootSettingsJsonAndCardsWithoutCharactersDirUsesGenericPipeline() = runTest {
    val folder = Files.createDirectories(directory.resolve("root-settings-only"))
    val aldenCard = ImportSearchFixtures.sillyTavernDataDir.resolve("characters/Alden.png")
    val brynCard = ImportSearchFixtures.sillyTavernDataDir.resolve("characters/Bryn.png")
    Files.copy(aldenCard, folder.resolve("Alden.png"))
    Files.copy(brynCard, folder.resolve("Bryn.png"))
    Files.writeString(folder.resolve("settings.json"), "{}")

    SillyTavernHarness(directory.resolve("root-settings-db")).use { harness ->
      val outcome = harness.importer.import(
        source = BulkImportSource.Folder(DesktopPickedFolder(folder)),
        alreadyInLibrary = failIfAsked(),
      )
      val report = assertIs<ImportOutcome.Completed<BulkImportReport>>(outcome).report
      assertEquals(2, report.importedCount(BulkItemKind.Character))
    }
  }

  @Test
  fun unusedFilesInSillyTavernFolderAreListedAsSkippedRatherThanDropped() = runTest {
    val stDir = Files.createDirectories(directory.resolve("st-with-unused"))
    val charsDir = Files.createDirectories(stDir.resolve("characters"))
    Files.copy(
      ImportSearchFixtures.sillyTavernDataDir.resolve("characters/Alden.png"),
      charsDir.resolve("Alden.png"),
    )
    Files.writeString(stDir.resolve("settings.json"), "{}")
    Files.writeString(stDir.resolve("stray-note.txt"), "not imported")

    SillyTavernHarness(directory.resolve("st-unused-db")).use { harness ->
      val outcome = harness.importer.import(
        source = BulkImportSource.SillyTavernDataFolder(DesktopPickedFolder(stDir)),
        alreadyInLibrary = failIfAsked(),
      )
      val report = assertIs<ImportOutcome.Completed<BulkImportReport>>(outcome).report
      assertEquals(1, report.importedCount(BulkItemKind.Character))
      assertTrue(
        report.skipped.any { it.name == "stray-note.txt" && it.reason == BulkSkipReason.UnsupportedKind },
        "Expected stray-note.txt to be listed in skipped, got ${report.skipped}",
      )
    }
  }

  @Test
  fun autoDetectedSillyTavernFolderReportsSillyTavernSourceKindInTaskState() = runTest {
    SillyTavernHarness(directory.resolve("auto-kind")).use { harness ->
      val job = assertNotNull(
        harness.bulkImports.start(
          BulkImportSource.Folder(DesktopPickedFolder(ImportSearchFixtures.sillyTavernDataDir)),
        ),
      )
      job.join()
      val finished = assertIs<ImportTaskState.Finished<BulkSourceKind, BulkImportReport, BulkImportProblem>>(
        harness.bulkImports.state.value,
      )
      assertEquals(BulkSourceKind.SillyTavernDataFolder, finished.meta)
    }
  }

  @Test
  fun otherSillyTavernDirectoriesAreListedAsSkippedKinds() = runTest {
    val stDir = Files.createDirectories(directory.resolve("st-other-dirs"))
    Files.copy(
      ImportSearchFixtures.sillyTavernDataDir.resolve("characters/Alden.png"),
      Files.createDirectories(stDir.resolve("characters")).resolve("Alden.png"),
    )
    Files.writeString(stDir.resolve("settings.json"), "{}")
    Files.writeString(
      Files.createDirectories(stDir.resolve("TextGen Settings")).resolve("sample.json"),
      "{}",
    )
    Files.writeString(
      Files.createDirectories(stDir.resolve("QuickReplies")).resolve("qr.json"),
      "{}",
    )

    SillyTavernHarness(directory.resolve("st-other-dirs-db")).use { harness ->
      val outcome = harness.importer.import(
        source = BulkImportSource.SillyTavernDataFolder(DesktopPickedFolder(stDir)),
        alreadyInLibrary = failIfAsked(),
      )
      val report = assertIs<ImportOutcome.Completed<BulkImportReport>>(outcome).report
      assertTrue(
        report.skipped.any {
          it.kind == BulkItemKind.Other && it.name == "TextGen Settings/sample.json"
        },
      )
      assertTrue(
        report.skipped.any {
          it.kind == BulkItemKind.Other && it.name == "QuickReplies/qr.json"
        },
      )
    }
  }

  @Test
  fun descendsIntoSingleUserFolderUnderDataRootAndRejectsMultipleUserFolders() = runTest {
    val dataRoot = Files.createDirectories(directory.resolve("st-data-root"))
    val defaultUser = Files.createDirectories(dataRoot.resolve("default-user"))
    Files.copy(
      ImportSearchFixtures.sillyTavernDataDir.resolve("characters/Alden.png"),
      Files.createDirectories(defaultUser.resolve("characters")).resolve("Alden.png"),
    )
    Files.writeString(defaultUser.resolve("settings.json"), "{}")

    SillyTavernHarness(directory.resolve("st-data-root-db")).use { harness ->
      val outcome = harness.importer.import(
        source = BulkImportSource.SillyTavernDataFolder(DesktopPickedFolder(dataRoot)),
        alreadyInLibrary = failIfAsked(),
      )
      val report = assertIs<ImportOutcome.Completed<BulkImportReport>>(outcome).report
      assertEquals(1, report.importedCount(BulkItemKind.Character))
    }

    val multiRoot = Files.createDirectories(directory.resolve("st-multi-user"))
    for (user in listOf("alice", "bob")) {
      val userDir = Files.createDirectories(multiRoot.resolve(user))
      Files.copy(
        ImportSearchFixtures.sillyTavernDataDir.resolve("characters/Alden.png"),
        Files.createDirectories(userDir.resolve("characters")).resolve("Alden.png"),
      )
      Files.writeString(userDir.resolve("settings.json"), "{}")
    }
    SillyTavernHarness(directory.resolve("st-multi-user-db")).use { harness ->
      val rejected = harness.importer.import(
        source = BulkImportSource.SillyTavernDataFolder(DesktopPickedFolder(multiRoot)),
        alreadyInLibrary = failIfAsked(),
      )
      assertEquals(ImportOutcome.Failed(BulkImportProblem.NotASillyTavernDataFolder), rejected)
    }
  }

  @Test
  fun dropsUnknownLorebookFilterTagIdsAndMarksEmptiedIncludeFilter() = runTest {
    val stDir = Files.createDirectories(directory.resolve("st-unknown-tag"))
    Files.copy(
      ImportSearchFixtures.sillyTavernDataDir.resolve("characters/Alden.png"),
      Files.createDirectories(stDir.resolve("characters")).resolve("Alden.png"),
    )
    Files.writeString(
      stDir.resolve("settings.json"),
      """{"tags":[{"id":"known-1","name":"Harbor"}]}""",
    )
    Files.writeString(
      Files.createDirectories(stDir.resolve("worlds")).resolve("FilterWorld.json"),
      """
      {
        "entries": {
          "0": {
            "uid": 0,
            "key": ["beacon"],
            "comment": "Unknown only include",
            "content": "Never fires",
            "characterFilter": { "isExclude": false, "names": [], "tags": ["missing-id"] }
          },
          "1": {
            "uid": 1,
            "key": ["harbor"],
            "comment": "Mixed known and unknown",
            "content": "Matches Harbor only",
            "characterFilter": { "isExclude": false, "names": [], "tags": ["known-1", "missing-id"] }
          }
        }
      }
      """.trimIndent(),
    )

    SillyTavernHarness(directory.resolve("st-unknown-tag-db")).use { harness ->
      val outcome = harness.importer.import(
        source = BulkImportSource.SillyTavernDataFolder(DesktopPickedFolder(stDir)),
        alreadyInLibrary = failIfAsked(),
      )
      val report = assertIs<ImportOutcome.Completed<BulkImportReport>>(outcome).report
      val lorebookId = report.imported.single { it.kind == BulkItemKind.Lorebook }.id
      val lorebook = assertNotNull(harness.lorebooks.repository.lorebook(lorebookId).first())
      val byComment = lorebook.entries.associateBy { it.fields.comment }

      val unknownOnly = byComment.getValue("Unknown only include").fields.characterFilter
      assertTrue(unknownOnly.tags.isEmpty())
      assertTrue(unknownOnly.emptied)
      assertFalse(unknownOnly.admits(ChatCast.of(emptySet(), listOf("missing-id", "Harbor"))))

      val mixed = byComment.getValue("Mixed known and unknown").fields.characterFilter
      assertEquals(listOf("Harbor"), mixed.tags)
      assertFalse(mixed.emptied)
    }
  }

  private fun readFixtureManifest(): JsonObject =
    Json.parseToJsonElement(
      Files.readString(ImportSearchFixtures.sillyTavernDataDir.resolve("manifest.json")),
    ).jsonObject

  private fun JsonObject.intOf(key: String): Int = getValue(key).jsonPrimitive.int

  private fun BulkImportReport.importedCount(kind: BulkItemKind): Int = imported.count { it.kind == kind }

  private fun BulkImportReport.skippedCount(kind: BulkItemKind, reason: BulkSkipReason): Int =
    skipped.count { it.kind == kind && it.reason == reason }

  private fun failIfAsked(): AlreadyInLibraryQuestion = AlreadyInLibraryQuestion {
    error("Unexpected AlreadyInLibrary question: ${it.fileName}")
  }

  private suspend fun captureExport(block: suspend (ExportDestination) -> Unit): ByteArray {
    val output = ByteArrayOutputStream()
    val destination = object : ExportDestination {
      override fun write(content: (ByteSink) -> Unit): ExportWrite {
        content(ByteSink { bytes, offset, length -> output.write(bytes, offset, length) })
        return ExportWrite.Written
      }
    }
    block(destination)
    return output.toByteArray()
  }

  private fun assertNoMarkerOnDisk(root: Path, marker: String) {
    val utf8 = marker.toByteArray(StandardCharsets.UTF_8)
    val utf16Le = marker.toByteArray(StandardCharsets.UTF_16LE)
    val utf16Be = marker.toByteArray(StandardCharsets.UTF_16BE)
    val files = Files.walk(root).use { stream ->
      stream.filter(Files::isRegularFile).collect(Collectors.toList())
    }
    for (file in files) {
      val bytes = Files.readAllBytes(file)
      assertFalse(bytes.containsSubarray(utf8), "Marker $marker found (UTF-8) in $file")
      assertFalse(bytes.containsSubarray(utf16Le), "Marker $marker found (UTF-16LE) in $file")
      assertFalse(bytes.containsSubarray(utf16Be), "Marker $marker found (UTF-16BE) in $file")
    }
  }

  private fun ByteArray.containsSubarray(needle: ByteArray): Boolean =
    needle.isNotEmpty() && needle.size <= size && (0..(size - needle.size)).any { start ->
      needle.indices.all { offset -> this[start + offset] == needle[offset] }
    }
}

private class SillyTavernHarness(directory: Path) : AutoCloseable {
  val chats = ChatLibrary(directory)
  val lorebooks = LorebookLibrary(chats)
  private val appScope = ApplicationScope(Dispatchers.Default) {}
  private val problemLog = ProblemLog { message, cause -> chats.characters.problems += message to cause }
  private val updatedAt = UpdatedAtClock(chats.clock)
  private val tombstones = Tombstones(chats.database, updatedAt)
  private val tagLinks = chats.database.tagLinkStore(updatedAt)
  private val linkSaves = LorebookLinkSaves(chats.database.attachmentRows(updatedAt))
  private val cardReader = JvmCardReader(chats.characters.assets, problemLog)
  private val presetReader = PresetJsonReader(UuidV7IdFactory)

  private val characterLookup = chats.database.characterLookup(updatedAt)

  val lorebookExport = LorebookExport(chats.database.lorebookDao(), characterLookup)

  val tags = TagRepository(
    dao = chats.database.tagDao(),
    writes = chats.characters.tagWrites,
  )

  private val personaImport = PersonaImport(
    dao = chats.database.personaDao(),
    writes = PersonaWrites(
      database = chats.database,
      dao = chats.database.personaDao(),
      ids = UuidV7IdFactory,
      clock = updatedAt,
      tombstones = tombstones,
      faults = chats.faults,
      lorebooks = chats.database.lorebookLinkRemoval(updatedAt),
      tags = tagLinks,
    ),
    lorebookLinks = linkSaves,
    ids = UuidV7IdFactory,
    avatars = AvatarPicker(JvmAvatarFiles(chats.characters.assets), chats.characters.lock),
  )

  private val chatImport = ChatImport(
    dao = chats.database.chatDao(),
    writes = ChatWrites(
      database = chats.database,
      dao = chats.database.chatDao(),
      variables = chats.database.variableRowWrites(updatedAt),
      ids = UuidV7IdFactory,
      clock = updatedAt,
      faults = chats.faults,
    ),
    lorebookLinks = linkSaves,
    regexSetLinks = RegexSetLinkSaves(chats.database.regexSetDao(), updatedAt),
  )

  private val sillyTavernImporter = SillyTavernDirectoryImporter(
    SillyTavernStores(
      cardReader = cardReader,
      characters = chats.characters.repository,
      characterLookup = characterLookup,
      personas = personaImport,
      lorebooks = lorebooks.repository,
      presets = chats.presets.repository,
      presetImport = chats.presets.import,
      presetReader = presetReader,
      regexSets = chats.characters.regexSets,
      chatDefaults = chats.repository::newChatDefaults,
      chatImport = chatImport,
      ids = UuidV7IdFactory,
    ),
  )

  val importer = BulkImporter(
    zipOpener = JvmBulkZipOpener(),
    classifier = BulkFileClassifier(
      cardReader = cardReader,
      regexZipReader = JvmRegexZipReader(),
      presetReader = presetReader,
      ids = UuidV7IdFactory,
    ),
    stores = BulkWriterStores(
      database = chats.database,
      characters = chats.characters.repository,
      lorebooks = lorebooks.repository,
      presets = chats.presets.repository,
      presetImport = chats.presets.import,
      regexSets = chats.characters.regexSets,
      ids = UuidV7IdFactory,
      faults = chats.faults,
    ),
    sillyTavernImporter = sillyTavernImporter,
    assetLock = chats.characters.lock,
  )

  val bulkImports = BulkImports(
    importer = importer,
    runner = TaskRunner(appScope, ControllableKeepAlive()),
    log = problemLog,
  )

  override fun close() {
    appScope.cancel()
    chats.close()
  }
}
