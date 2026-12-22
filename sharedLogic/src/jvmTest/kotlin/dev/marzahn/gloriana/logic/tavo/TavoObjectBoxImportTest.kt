package dev.marzahn.gloriana.logic.tavo

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.assets.AvatarPick
import dev.marzahn.gloriana.logic.assets.CacheDirectory
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryChoice
import dev.marzahn.gloriana.logic.characters.CardFixtures
import dev.marzahn.gloriana.logic.characters.CharacterLibrary
import dev.marzahn.gloriana.logic.characters.DesktopPickedFile
import dev.marzahn.gloriana.logic.characters.ImportHold
import dev.marzahn.gloriana.logic.characters.StoredCharacter
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.files.CorpusFile
import dev.marzahn.gloriana.logic.importing.ImportOutcome
import dev.marzahn.gloriana.logic.lorebook.AttachTarget
import dev.marzahn.gloriana.logic.lorebook.DepthRole
import dev.marzahn.gloriana.logic.lorebook.EntryPosition
import dev.marzahn.gloriana.logic.lorebook.KeyLogic
import dev.marzahn.gloriana.logic.personas.PersonaFields
import dev.marzahn.gloriana.logic.presets.EntryPlacement
import dev.marzahn.gloriana.logic.presets.EntryRole
import dev.marzahn.gloriana.logic.presets.PresetEntry
import dev.marzahn.gloriana.logic.presets.StoredPreset
import dev.marzahn.gloriana.logic.presets.WrapperPrompt
import dev.marzahn.gloriana.logic.testing.RecordedFallbacks
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.listDirectoryEntries
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class TavoObjectBoxImportTest {
  @TempDir
  lateinit var directory: Path

  private lateinit var harness: TavoTestHarness

  @BeforeEach
  fun open() {
    harness = TavoTestHarness(directory)
  }

  @AfterEach
  fun close() = harness.close()

  @Test
  fun roundTripsSyntheticObjectBoxFixtureWithConversationsMessagesAndCharacters() = runTest {
    val longOverflowText = "Long message body ".repeat(400)
    val dbBytes = buildRoundTripDb(longOverflowText)
    val tbk = writeBackup(
      "roundtrip.tbk",
      CardFixtures.zip(
        "backup_info.txt" to backupInfo(),
        "objectbox/data.mdb" to dbBytes,
        "CharacterCards/aria.png" to cardPngWithEmbeddedLorebook("Aria", "Stale PNG desc", "Author"),
        "CharacterCards/imported/u1/bram.png" to CardFixtures.png(CardFixtures.image(red = 60, green = 90, blue = 120)),
      ),
    )

    val outcome = harness.importer().import(tbk, { error("unexpected duplicate") })
    val report = assertIs<ImportOutcome.Completed<TavoBackupImportReport>>(outcome).report
    assertEquals(emptyList(), report.failed)
    assertEquals(emptyList(), report.skipped)
    assertEquals(3, report.imported.count { it.kind == TavoItemKind.Character })
    assertEquals(1, report.imported.count { it.kind == TavoItemKind.Chat })

    val ariaId = assertRoundTripCharacters()
    assertRoundTripChat(ariaId, longOverflowText)
    assertNoExtractLeftovers()
  }

  @Test
  fun supportsSixteenKiBPageSize() = runTest {
    val dbBytes = SyntheticObjectBoxBuilder(pageSize = 16384).apply {
      addPersona(TavoPersonaRow(1L, "Traveler", "A wanderer", avatar = ""))
    }.build()
    val tbk = writeBackup(
      "page16k.tbk",
      CardFixtures.zip("backup_info.txt" to backupInfo(), "objectbox/data.mdb" to dbBytes),
    )

    val outcome = harness.importer().import(tbk, { error("unexpected duplicate") })
    val report = assertIs<ImportOutcome.Completed<TavoBackupImportReport>>(outcome).report
    assertEquals(listOf("Traveler"), report.imported.map { it.name })
  }

  @Test
  fun importsPersonaAvatarFromArchiveAndKeepsPersonaWhenAvatarMissingOrUndecodable() = runTest {
    val wrenPng = CardFixtures.png(CardFixtures.image(red = 45, green = 110, blue = 180))
    val dbBytes = SyntheticObjectBoxBuilder().apply {
      addPersona(TavoPersonaRow(1L, "Wren", "With picture", avatar = "charaCard/imported/u2/wren.png"))
      addPersona(TavoPersonaRow(2L, "Bram", "Missing file", avatar = "charaCard/missing.png"))
      addPersona(TavoPersonaRow(3L, "Cora", "Not an image", avatar = "charaCard/bad.png"))
      addPersona(TavoPersonaRow(4L, "Dax", "Truncated png", avatar = "charaCard/truncated.png"))
    }.build()
    val tbk = writeBackup(
      "persona-avatars.tbk",
      CardFixtures.zip(
        "backup_info.txt" to backupInfo(),
        "objectbox/data.mdb" to dbBytes,
        "CharacterCards/imported/u2/wren.png" to wrenPng,
        "CharacterCards/bad.png" to "not an image".encodeToByteArray(),
        "CharacterCards/truncated.png" to wrenPng.copyOf(20),
      ),
    )

    val outcome = harness.importer().import(tbk, { error("unexpected duplicate") })
    val report = assertIs<ImportOutcome.Completed<TavoBackupImportReport>>(outcome).report
    assertEquals(emptyList(), report.failed)
    assertEquals(setOf("Wren", "Bram", "Cora", "Dax"), report.imported.map { it.name }.toSet())

    val personasByName = harness.chats.personas.repository.personas().first().associateBy { it.fields.name }
    val expectedHash = CardFixtures.sha256(wrenPng)
    assertEquals(expectedHash, personasByName.getValue("Wren").fields.avatar)
    assertTrue(expectedHash.hex in harness.chats.characters.storedFiles())
    assertNull(personasByName.getValue("Bram").fields.avatar)
    assertNull(personasByName.getValue("Cora").fields.avatar)
    assertNull(personasByName.getValue("Dax").fields.avatar)
  }

  @Test
  fun reimportingGivesAvatarToPersonaWithoutOneAndLeavesOneWithAvatarAlone() = runTest {
    val existingPng = CardFixtures.png(CardFixtures.image(red = 10, green = 20, blue = 30))
    val existingAvatar = assertIs<AvatarPick.Picked>(
      harness.chats.personas.repository.pickAvatar(CorpusFile("existing.png", existingPng)),
    ).avatar
    val noPic = harness.chats.personas.created(
      PersonaFields(
        name = "NoPic",
        description = "Joined earlier",
        personaLabel = "Keep my label",
        personaNote = "Keep my note",
      ),
    )
    val hasPic = harness.chats.personas.created(
      PersonaFields(name = "HasPic", description = "Already pictured", avatar = existingAvatar),
    )

    val importedNoPicPng = CardFixtures.png(CardFixtures.image(red = 90, green = 150, blue = 210))
    val importedHasPicPng = CardFixtures.png(CardFixtures.image(red = 200, green = 50, blue = 50))
    val dbBytes = SyntheticObjectBoxBuilder().apply {
      addPersona(TavoPersonaRow(1L, "NoPic", "Joined earlier", avatar = "charaCard/nopic.png"))
      addPersona(TavoPersonaRow(2L, "HasPic", "Already pictured", avatar = "charaCard/haspic.png"))
    }.build()
    val tbk = writeBackup(
      "persona-reimport.tbk",
      CardFixtures.zip(
        "backup_info.txt" to backupInfo(),
        "objectbox/data.mdb" to dbBytes,
        "CharacterCards/nopic.png" to importedNoPicPng,
        "CharacterCards/haspic.png" to importedHasPicPng,
      ),
    )

    val first = assertIs<ImportOutcome.Completed<TavoBackupImportReport>>(
      harness.importer().import(tbk, { error("unexpected duplicate") }),
    ).report
    assertEquals(emptyList(), first.failed)
    assertEquals(
      listOf(TavoImportedItem("NoPic", TavoItemKind.Persona, noPic.id, TavoImportedDetail.Updated)),
      first.imported,
    )
    assertEquals(
      listOf(TavoSkippedItem("HasPic", TavoItemKind.Persona, TavoSkipReason.AlreadyInLibrary)),
      first.skipped,
    )

    val updatedNoPic = harness.chats.personas.stored(noPic.id)
    assertEquals(CardFixtures.sha256(importedNoPicPng), updatedNoPic.fields.avatar)
    assertEquals("Keep my label", updatedNoPic.fields.personaLabel)
    assertEquals("Keep my note", updatedNoPic.fields.personaNote)
    assertEquals(existingAvatar, harness.chats.personas.stored(hasPic.id).fields.avatar)

    val second = assertIs<ImportOutcome.Completed<TavoBackupImportReport>>(
      harness.importer().import(tbk, { error("unexpected duplicate") }),
    ).report
    assertEquals(emptyList(), second.failed)
    assertEquals(emptyList(), second.imported)
    assertEquals(setOf("NoPic", "HasPic"), second.skipped.map { it.name }.toSet())
  }

  @Test
  fun importsPersonasLorebooksWithAttachmentsPresetsAndSkipsRegexAndKeysWithoutOverwritingDefaults() = runTest {
    val defaultsBefore = harness.chats.repository.newChatDefaults()
    val defaultPersonaBefore = assertNotNull(defaultsBefore.personaId)
    val defaultPresetBefore = assertNotNull(defaultsBefore.presetId)

    val tbk = writeBackup(
      "full.tbk",
      CardFixtures.zip("backup_info.txt" to backupInfo(), "objectbox/data.mdb" to buildFullKindsDb()),
    )

    val outcome = harness.importer().import(tbk, { error("unexpected duplicate") })
    val report = assertIs<ImportOutcome.Completed<TavoBackupImportReport>>(outcome).report
    assertEquals(emptyList(), report.failed)

    val defaultsAfter = harness.chats.repository.newChatDefaults()
    assertEquals(defaultPersonaBefore, defaultsAfter.personaId)
    assertEquals(defaultPresetBefore, defaultsAfter.presetId)

    assertFullKindsStored(report)
    assertReimportSkipsDuplicates(tbk)
  }

  @Test
  fun unknownEnumValueFailsThatItemAloneAndContinuesImport() = runTest {
    val badLb = """[{"name":"E","secondaryKeywordStrategy":"futureMode"}]"""
    val badPreset = """[{"identifier":"x","injectionPosition":"floating"}]"""
    val dbBytes = SyntheticObjectBoxBuilder().apply {
      addLorebook(TavoLorebookRow(1L, "BadBook", badLb))
      addLorebook(TavoLorebookRow(2L, "GoodBook", """[{"name":"E","keywords":["hi"]}]"""))
      addPreset(TavoPresetRow(3L, "BadPreset", "{}", badPreset))
      addPreset(TavoPresetRow(4L, "GoodPreset", "{}", """[{"identifier":"x","role":"user"}]"""))
      addConversation(
        TavoConversationRow(5L, "Orphan Chat", 0L, 0L, characterIds = listOf(999L), emptyList(), emptyList()),
      )
    }.build()
    val tbk = writeBackup(
      "unknown-enum.tbk",
      CardFixtures.zip("backup_info.txt" to backupInfo(), "objectbox/data.mdb" to dbBytes),
    )

    val outcome = harness.importer().import(tbk, { error("unexpected duplicate") })
    val report = assertIs<ImportOutcome.Completed<TavoBackupImportReport>>(outcome).report
    assertEquals(setOf("GoodBook", "GoodPreset"), report.imported.map { it.name }.toSet())
    assertEquals(
      listOf(
        TavoFailedItem(
          "BadBook",
          TavoItemKind.Lorebook,
          TavoItemFailure.UnknownEnumValue("secondaryKeywordStrategy", "futureMode"),
        ),
        TavoFailedItem(
          "BadPreset",
          TavoItemKind.Preset,
          TavoItemFailure.UnknownEnumValue("injectionPosition", "floating"),
        ),
        TavoFailedItem("Orphan Chat", TavoItemKind.Chat, TavoItemFailure.MissingCharacter(null)),
      ),
      report.failed,
    )
  }

  @Test
  fun killedMidImportLeavesEarlierItemsIntactAndStartupSweepDeletesStaleExtract() = runTest {
    val secondReached = CompletableDeferred<Unit>()
    val holdDir = Files.createTempDirectory(directory, "kill-mid")
    CharacterLibrary(
      holdDir,
      hold = ImportHold { name ->
        if (name == "Beta") {
          secondReached.complete(Unit)
          CompletableDeferred<Unit>().await()
        }
      },
    ).use { holdChars ->
      val dbBytes = SyntheticObjectBoxBuilder().apply {
        addCharacter(characterRow(1L, "Alpha"))
        addCharacter(characterRow(2L, "Beta"))
      }.build()
      val tbk = writeBackup(
        "mid-kill.tbk",
        CardFixtures.zip("backup_info.txt" to backupInfo(), "objectbox/data.mdb" to dbBytes),
      )
      val job = async(Dispatchers.Default) {
        harness.importer(characters = holdChars.repository).import(tbk, { error("unexpected duplicate") })
      }
      withContext(Dispatchers.Default) { secondReached.await() }
      job.cancelAndJoin()
      assertEquals(listOf("Alpha"), holdChars.list().map { it.name })
    }

    Files.createDirectories(harness.extracts.directory)
    val stale = Files.createTempFile(harness.extracts.directory, "data-stale", ".mdb")
    assertTrue(Files.exists(stale))

    val scope = ApplicationScope(Dispatchers.Unconfined) { throw AssertionError(it) }
    TavoExtractsSweptAtStart(harness.extracts, scope)
    assertFalse(Files.exists(stale))
  }

  @Test
  fun unsupportedPageSizeOrLowStorageOrCorruptDbFailsBackupAndStoresNothing() = runTest {
    val badPageSize2048 = SyntheticObjectBoxBuilder(pageSize = 2048).apply {
      addPersona(TavoPersonaRow(1L, "ShouldNotImport", "desc", avatar = ""))
    }.build()
    val tbk2048 = writeBackup(
      "bad-2048.tbk",
      CardFixtures.zip("backup_info.txt" to backupInfo(), "objectbox/data.mdb" to badPageSize2048),
    )
    assertEquals(
      ImportOutcome.Failed(TavoBackupProblem.UnsupportedPageSize(2048)),
      harness.importer().import(tbk2048, { error("unexpected duplicate") }),
    )

    val badPageSize12288 = SyntheticObjectBoxBuilder(pageSize = 12288).build()
    val tbk12288 = writeBackup(
      "bad-12288.tbk",
      CardFixtures.zip("backup_info.txt" to backupInfo(), "objectbox/data.mdb" to badPageSize12288),
    )
    assertEquals(
      ImportOutcome.Failed(TavoBackupProblem.UnsupportedPageSize(12288)),
      harness.importer().import(tbk12288, { error("unexpected duplicate") }),
    )

    val validDb = SyntheticObjectBoxBuilder().apply {
      addPersona(TavoPersonaRow(1L, "ShouldNotImport", "desc", avatar = ""))
    }.build()
    val validTbk = writeBackup(
      "low-space.tbk",
      CardFixtures.zip("backup_info.txt" to backupInfo(), "objectbox/data.mdb" to validDb),
    )
    val lowSpaceOpener = JvmTavoDatabaseOpener(harness.extracts) { UsableSpace.Known(1024L) }
    val lowSpaceOutcome = harness.importer(dbOpener = lowSpaceOpener).import(
      validTbk,
      { error("unexpected duplicate") },
    )
    val notEnough = assertIs<TavoBackupProblem.NotEnoughStorage>(
      assertIs<ImportOutcome.Failed<TavoBackupImportReport, TavoBackupProblem>>(lowSpaceOutcome).problem,
    )
    assertTrue(notEnough.neededBytes > validDb.size)

    val corruptTbk = writeBackup(
      "corrupt.tbk",
      CardFixtures.zip("backup_info.txt" to backupInfo(), "objectbox/data.mdb" to ByteArray(8192)),
    )
    RecordedFallbacks().use { fallbacks ->
      assertEquals(
        ImportOutcome.Failed(TavoBackupProblem.Damaged),
        harness.importer().import(corruptTbk, { error("unexpected duplicate") }),
      )
      assertEquals(emptyList(), fallbacks.entries)
    }

    assertEquals(emptyList(), harness.chats.characters.list())
    assertEquals(emptyList(), harness.chats.repository.chats().first())
    assertTrue(harness.chats.personas.repository.personas().first().none { it.fields.name == "ShouldNotImport" })
    assertNoExtractLeftovers()
  }

  @Test
  fun throwingFreeSpaceReaderDoesNotReportNotEnoughStorage() = runTest {
    assertUnknownSpaceStillImports("AriaPersona", "space-check-throws.tbk") {
      throw SecurityException("getFileStore")
    }
  }

  @Test
  fun zeroFreeSpaceReadingReportsNotEnoughStorage() = runTest {
    val db = SyntheticObjectBoxBuilder().apply {
      addPersona(TavoPersonaRow(1L, "ZeroSpacePersona", "desc", avatar = ""))
    }.build()
    val tbk = writeBackup(
      "space-check-zero.tbk",
      CardFixtures.zip("backup_info.txt" to backupInfo(), "objectbox/data.mdb" to db),
    )
    val opener = JvmTavoDatabaseOpener(harness.extracts, usableSpaceFrom { 0L })
    val outcome = harness.importer(dbOpener = opener).import(
      tbk,
      { error("unexpected duplicate") },
    )
    val notEnough = assertIs<TavoBackupProblem.NotEnoughStorage>(
      assertIs<ImportOutcome.Failed<TavoBackupImportReport, TavoBackupProblem>>(outcome).problem,
    )
    assertTrue(notEnough.neededBytes > db.size)
    assertTrue(harness.chats.personas.repository.personas().first().none { it.fields.name == "ZeroSpacePersona" })
    assertNoExtractLeftovers()
  }

  @Test
  fun negativeFreeSpaceReadingDoesNotReportNotEnoughStorage() = runTest {
    assertUnknownSpaceStillImports("NegativeSpacePersona", "space-check-negative.tbk") { -1L }
  }

  @Test
  fun usableSpaceFromMapsNonNegativeToKnownAndNegativeOrThrowToUnknown() {
    assertEquals(UsableSpace.Known(4096L), usableSpaceFrom { 4096L }())
    assertEquals(UsableSpace.Known(0L), usableSpaceFrom { 0L }())
    RecordedFallbacks().use { fallbacks ->
      assertEquals(UsableSpace.Unknown, usableSpaceFrom { -1L }())
      assertEquals(emptyList(), fallbacks.entries)

      assertEquals(UsableSpace.Unknown, usableSpaceFrom { throw SecurityException("getFileStore") }())
      assertContains(fallbacks.entries.single(), "java.lang.SecurityException")
    }
  }

  @Test
  fun uncreatableExtractDirectoryFailsAsDamaged() = runTest {
    val db = SyntheticObjectBoxBuilder().apply {
      addPersona(TavoPersonaRow(1L, "BlockedDirPersona", "desc", avatar = ""))
    }.build()
    val tbk = writeBackup(
      "blocked-dir.tbk",
      CardFixtures.zip("backup_info.txt" to backupInfo(), "objectbox/data.mdb" to db),
    )
    val blockingFile = Files.writeString(directory.resolve("blocked-cache"), "not a directory")
    val blockedExtracts = TavoExtractStore(CacheDirectory { blockingFile })
    val blockedOpener = JvmTavoDatabaseOpener(blockedExtracts)
    RecordedFallbacks().use { fallbacks ->
      val outcome = harness.importer(dbOpener = blockedOpener).import(
        tbk,
        { error("unexpected duplicate") },
      )
      assertEquals(ImportOutcome.Failed(TavoBackupProblem.Damaged), outcome)
      assertContains(fallbacks.entries.single(), "java.nio.file.FileSystemException")
    }
  }

  private suspend fun assertUnknownSpaceStillImports(
    personaName: String,
    backupName: String,
    readBytes: () -> Long,
  ) {
    val db = SyntheticObjectBoxBuilder().apply {
      addPersona(TavoPersonaRow(1L, personaName, "desc", avatar = ""))
    }.build()
    val tbk = writeBackup(
      backupName,
      CardFixtures.zip("backup_info.txt" to backupInfo(), "objectbox/data.mdb" to db),
    )
    val opener = JvmTavoDatabaseOpener(harness.extracts, usableSpaceFrom(readBytes))
    val outcome = harness.importer(dbOpener = opener).import(
      tbk,
      { error("unexpected duplicate") },
    )
    val report = assertIs<ImportOutcome.Completed<TavoBackupImportReport>>(outcome).report
    assertEquals(1, report.imported.size)
    assertEquals(personaName, report.imported.single().name)
    assertTrue(harness.chats.personas.repository.personas().first().any { it.fields.name == personaName })
    assertNoExtractLeftovers()
  }

  private suspend fun assertRoundTripCharacters(): Uuid {
    val ariaSummary = harness.chats.characters.list().first { it.name == "Aria" }
    val aria = assertIs<StoredCharacter.Readable>(
      harness.chats.characters.repository.storedCharacter(ariaSummary.id).first(),
    ).character
    assertEquals("Edited in Tavo", aria.fields.description)
    assertNotNull(aria.avatar)
    assertTrue(harness.lorebooks.repository.attachedTo(AttachTarget.Character(aria.id)).first().isNotEmpty())

    val bramSummary = harness.chats.characters.list().first { it.name == "Bram" }
    val bram = assertIs<StoredCharacter.Readable>(
      harness.chats.characters.repository.storedCharacter(bramSummary.id).first(),
    ).character
    assertNotNull(bram.avatar)
    return aria.id
  }

  private suspend fun assertRoundTripChat(ariaId: Uuid, longOverflowText: String) {
    val importedChats = harness.chats.repository.chats().first()
    assertEquals(1, importedChats.size)
    val chat = assertNotNull(harness.chats.repository.chat(importedChats.first().id).first())
    assertEquals("Aria Story", chat.title)
    assertEquals(listOf(ariaId), chat.characterIds)
    assertEquals(null, chat.connectionId)

    val messages = harness.chats.repository.messages(chat.id).first()
    assertEquals(3, messages.size)
    assertEquals(MessageRole.Character, messages[0].role)
    assertEquals(ariaId, messages[0].speakingCharacterId)
    assertEquals("Hello!", messages[0].shown.text)
    assertFalse(messages[0].hidden)

    assertEquals(MessageRole.User, messages[1].role)
    assertEquals(null, messages[1].speakingCharacterId)
    assertEquals("Hi Aria", messages[1].shown.text)
    assertTrue(messages[1].hidden)

    assertEquals(MessageRole.Character, messages[2].role)
    assertEquals(2, messages[2].swipeCount)
    assertEquals(1, messages[2].shown.index)
    assertEquals(longOverflowText, messages[2].shown.text)
    assertEquals("thought", messages[2].shown.reasoning)
  }

  private suspend fun assertFullKindsStored(report: TavoBackupImportReport) {
    val personaId = report.imported.first { it.kind == TavoItemKind.Persona }.id
    val persona = assertNotNull(harness.chats.personas.repository.persona(personaId).first())
    assertEquals("Hero", persona.fields.name)
    assertEquals("Brave soul", persona.fields.description)

    val lorebookId = report.imported.first { it.kind == TavoItemKind.Lorebook }.id
    assertMappedLorebook(lorebookId)

    val presetId = report.imported.first { it.kind == TavoItemKind.Preset }.id
    assertMappedPreset(presetId)

    val charId = report.imported.first { it.kind == TavoItemKind.Character }.id
    val regexIds = report.imported.filter { it.kind == TavoItemKind.RegexSet }.map { it.id }
    assertEquals(2, regexIds.size)
    assertEquals(listOf("Strip tags", "Format quotes"), harness.chats.characters.regexSets.all().map { it.name })
    val chatId = report.imported.first { it.kind == TavoItemKind.Chat }.id
    val chat = assertNotNull(harness.chats.repository.chat(chatId).first())
    assertEquals(personaId, chat.personaId)
    assertEquals(presetId, chat.presetId)
    val chatLore = harness.lorebooks.repository.attachedTo(AttachTarget.Chat(chatId)).first().map { it.id }
    val charLore = harness.lorebooks.repository.attachedTo(AttachTarget.Character(charId)).first().map { it.id }
    assertEquals(listOf(lorebookId), chatLore)
    assertEquals(listOf(lorebookId), charLore)
    assertEquals(regexIds, harness.chats.characters.regexSets.forChat(chatId).map { it.id })

    assertEquals(
      listOf(
        TavoSkippedItem("", TavoItemKind.ApiKey, TavoSkipReason.ApiKeysNotImported, count = 1),
      ),
      report.skipped,
    )
  }

  private suspend fun assertMappedLorebook(lorebookId: Uuid) {
    val lorebook = assertNotNull(harness.lorebooks.repository.lorebook(lorebookId).first())
    assertFalse(lorebook.global)
    val entry = lorebook.entries.single().fields
    assertEquals("Kingdom", entry.comment)
    assertEquals("Ancient realm", entry.content)
    assertEquals(listOf("/crown/i", "/king\\/queen/i"), entry.keys)
    assertEquals(listOf("/throne/i"), entry.secondaryKeys)
    assertTrue(entry.selective)
    assertEquals(KeyLogic.AndAll, entry.keyLogic)
    assertFalse(entry.constant)
    assertEquals(EntryPosition.AtDepth, entry.position)
    assertEquals(DepthRole.Assistant, entry.role)
    assertEquals(2, entry.depth)
    assertEquals(3, entry.sticky)
    assertEquals(2, entry.cooldown)
    assertEquals(1, entry.delay)
    assertEquals("royalty", entry.group)
    assertTrue(entry.groupOverride)
    assertEquals(50, entry.groupWeight)
  }

  private suspend fun assertMappedPreset(presetId: Uuid) {
    val preset = assertIs<StoredPreset.Readable>(harness.chats.presets.repository.preset(presetId).first()).preset
    assertEquals("Story Preset", preset.name)
    assertEquals("[Begin]", preset.content.wrappers[WrapperPrompt.NewChat])
    assertEquals("[Keep going]", preset.content.wrappers[WrapperPrompt.ContinueNudge])
    assertEquals("LORE:{0}", preset.content.wrappers[WrapperPrompt.WorldInfoFormat])
    assertEquals("USER:{{persona}}", preset.content.wrappers[WrapperPrompt.PersonaDescription])
    assertEquals("SCENE:{{scenario}}", preset.content.wrappers[WrapperPrompt.ScenarioFormat])
    val pEntries = preset.content.rows.filterIsInstance<PresetEntry>()
    assertEquals(3, pEntries.size)
    assertEquals(EntryRole.System, pEntries[0].role)
    assertFalse(pEntries[0].filledByApp)
    assertTrue(pEntries[1].filledByApp)
    assertEquals(EntryRole.User, pEntries[2].role)
    assertFalse(pEntries[2].enabled)
    assertEquals(EntryPlacement.InChat(3), pEntries[2].placement)
  }

  private suspend fun assertReimportSkipsDuplicates(tbk: DesktopPickedFile) {
    val secondOutcome = harness.importer().import(
      tbk,
      { AlreadyInLibraryAnswer(AlreadyInLibraryChoice.Cancel, forTheRestOfThePick = true) },
    )
    val secondReport = assertIs<ImportOutcome.Completed<TavoBackupImportReport>>(secondOutcome).report
    assertEquals(emptyList(), secondReport.imported)
    assertEquals(emptyList(), secondReport.failed)
    val skippedKinds = secondReport.skipped.associate { it.kind to it.reason }
    assertEquals(TavoSkipReason.DuplicateLeftOut, skippedKinds[TavoItemKind.Character])
    assertEquals(TavoSkipReason.AlreadyInLibrary, skippedKinds[TavoItemKind.Persona])
    assertEquals(TavoSkipReason.AlreadyInLibrary, skippedKinds[TavoItemKind.Lorebook])
    assertEquals(TavoSkipReason.AlreadyInLibrary, skippedKinds[TavoItemKind.Preset])
    assertEquals(TavoSkipReason.AlreadyInLibrary, skippedKinds[TavoItemKind.RegexSet])
    assertEquals(TavoSkipReason.AlreadyInLibrary, skippedKinds[TavoItemKind.Chat])
  }

  private fun assertNoExtractLeftovers() {
    val leftovers = if (Files.isDirectory(harness.extracts.directory)) {
      harness.extracts.directory.listDirectoryEntries()
    } else {
      emptyList()
    }
    assertEquals(emptyList(), leftovers)
  }

  private fun writeBackup(name: String, bytes: ByteArray): DesktopPickedFile {
    val file = directory.resolve(name)
    Files.write(file, bytes)
    return DesktopPickedFile(file)
  }
}

private fun buildRoundTripDb(longOverflowText: String): ByteArray =
  SyntheticObjectBoxBuilder(pageSize = 4096, meta0TxnId = 5L, meta1TxnId = 9L).apply {
    addCharacter(characterRow(1L, "Aria", "Edited in Tavo", "charaCard/aria.png", "Author"))
    addCharacter(characterRow(2L, "Bram", "Plain PNG avatar", "charaCard/imported/u1/bram.png"))
    addCharacter(characterRow(3L, "Cora", "No avatar", ""))
    addCharacter(characterRow(4L, "DeletedChar"), recycledAt = 12345L)
    addConversation(TavoConversationRow(10L, "Aria Story", 0L, 0L, listOf(1L), emptyList(), emptyList()))
    addConversation(
      TavoConversationRow(11L, "Recycled Chat", 0L, 0L, listOf(1L), emptyList(), emptyList()),
      recycledAt = 999L,
    )
    addMessage(TavoMessageRow(103L, 10L, 1L, longOverflowText, "thought", hidden = false))
    addMessage(TavoMessageRow(101L, 10L, 1L, "Hello!", "", hidden = false))
    addMessage(TavoMessageRow(102L, 10L, 0L, "Hi Aria", "", hidden = true))
    addMessage(TavoMessageRow(201L, 11L, 1L, "Recycled msg", "", hidden = false))
    addMessageVariant(TavoMessageVariantRow(501L, 10L, 103L, 0L, false, "First draft", "r0"))
    addMessageVariant(TavoMessageVariantRow(502L, 10L, 103L, 1L, true, longOverflowText, "thought"))
  }.build()

private val FULL_LOREBOOK_ENTRIES = """
  [
    {
      "name": "Kingdom",
      "content": "Ancient realm",
      "enabled": true,
      "keywords": ["crown", "king/queen"],
      "secondaryKeywords": ["throne"],
      "secondaryKeywordStrategy": "andAll",
      "strategy": "keyword",
      "injectionPosition": "atDepth",
      "injectionRole": "assistant",
      "injectionDepth": 2,
      "caseSensitive": false,
      "matchWholeWord": true,
      "useRegex": true,
      "scanDepth": 5,
      "probability": 80,
      "sticky": 3,
      "cooldown": 2,
      "delay": 1,
      "excludeRecursion": true,
      "preventRecursion": true,
      "delayUntilRecursion": 2,
      "groupName": "royalty",
      "groupOverride": true,
      "groupWeight": 50,
      "useGroupScoring": true
    }
  ]
""".trimIndent()

private val FULL_BASIC_PROMPTS = """
  {
    "chatStart": "[Begin]",
    "continueNudge": "[Keep going]",
    "lorebook": "LORE:{0}",
    "persona": "USER:{{persona}}",
    "scenario": "SCENE:{{scenario}}"
  }
""".trimIndent()

private val FULL_PRESET_ENTRIES = """
  [
    {
      "identifier": "main",
      "name": "Main",
      "content": "You are a storyteller.",
      "enabled": true,
      "role": "system",
      "type": "builtin",
      "injectionPosition": "relative"
    },
    {
      "identifier": "chatHistory",
      "name": "Chat History",
      "content": "",
      "active": true,
      "role": "system",
      "type": "marker",
      "injectionPosition": "relative"
    },
    {
      "identifier": "nudge",
      "name": "Nudge",
      "content": "Stay in character.",
      "enabled": false,
      "role": "user",
      "type": "custom",
      "injectionPosition": "absolute",
      "injectionDepth": 3
    }
  ]
""".trimIndent()

private val FULL_REGEX_ENTRIES = """
  [
    {
      "identifier": "strip-1",
      "name": "Strip thinking",
      "enabled": true,
      "findRegex": "/<think>.*?<\\/think>/gs",
      "replaceString": "",
      "placements": ["char", "reasoning"],
      "timing": "display",
      "substitution": "none",
      "minDepth": 0,
      "maxDepth": 10,
      "trimStrings": ["<think>"]
    }
  ]
""".trimIndent()

private fun buildFullKindsDb(): ByteArray = SyntheticObjectBoxBuilder().apply {
  addCharacter(characterRow(1L, "Aria", extensionsJson = """{"world":"Realm Book"}"""))
  addPersona(TavoPersonaRow(10L, "Hero", "Brave soul", avatar = ""), active = true)
  addLorebook(TavoLorebookRow(20L, "Realm Book", FULL_LOREBOOK_ENTRIES))
  addPreset(TavoPresetRow(30L, "Story Preset", FULL_BASIC_PROMPTS, FULL_PRESET_ENTRIES), active = true)
  addRegex(40L, "Strip tags", FULL_REGEX_ENTRIES, recycledAt = 0L)
  addRegex(41L, "Format quotes", "[]", recycledAt = 0L)
  addRegex(42L, "Deleted regex", recycledAt = 123L)
  addRegexConversationRef(70L, conversationId = 60L, regexIds = listOf(40L, 41L, 42L))
  addEndpoint(50L, "OpenAI", recycledAt = 0L)
  addConversation(TavoConversationRow(60L, "Quest", 10L, 30L, listOf(1L), listOf(20L), emptyList()))
  addMessage(TavoMessageRow(601L, 60L, 1L, "Welcome!", "", hidden = false))
}.build()

private fun characterRow(
  id: Long,
  name: String,
  description: String = "",
  avatar: String = "",
  creator: String = "",
  extensionsJson: String = "",
) = TavoCharacterRow(
  id = id,
  name = name,
  personality = "",
  scenario = "",
  firstMessage = "",
  exampleMessages = "",
  avatar = avatar,
  description = description,
  creatorNotes = "",
  systemPrompt = "",
  postHistoryInstructions = "",
  alternateGreetings = emptyList(),
  tags = emptyList(),
  creator = creator,
  characterVersion = "",
  extensionsJson = extensionsJson,
  nickname = "",
  source = emptyList(),
  groupOnlyGreetings = emptyList(),
  creationDate = null,
  modificationDate = null,
  creatorNotesMultilingualJson = "",
)

private fun backupInfo(): ByteArray = """
  app_version: 1.15.0
  database_format: 2
  minimum_restore_version: 1.15.0
""".trimIndent().encodeToByteArray()

private fun cardPngWithEmbeddedLorebook(name: String, description: String, creator: String): ByteArray {
  val json = buildJsonObject {
    put("spec", "chara_card_v3")
    put("spec_version", "3.0")
    putJsonObject("data") {
      put("name", name)
      put("description", description)
      put("creator", creator)
      putJsonObject("character_book") {
        put("name", "$name Book")
        putJsonArray("entries") {
          add(
            buildJsonObject {
              put("comment", "Origin")
              put("content", "Born in the valley.")
              putJsonArray("keys") { add(JsonPrimitive("valley")) }
            },
          )
        }
      }
    }
  }
  return CardFixtures.png(CardFixtures.image(red = 120, green = 80, blue = 40), "ccv3" to CardFixtures.base64(json))
}
