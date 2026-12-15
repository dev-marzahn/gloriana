package dev.marzahn.gloriana.logic.tavo

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryChoice
import dev.marzahn.gloriana.logic.characters.CardFixtures
import dev.marzahn.gloriana.logic.characters.DesktopPickedFile
import dev.marzahn.gloriana.logic.characters.StoredCharacter
import dev.marzahn.gloriana.logic.chat.ChatWritePoint
import dev.marzahn.gloriana.logic.importing.ImportOutcome
import dev.marzahn.gloriana.logic.lorebook.AttachTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.io.TempDir
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.listDirectoryEntries
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TavoReviewBlockersTest {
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
  fun r1B1AndS11ChatDedupDoesNotRetainMessageTextAndDistinguishesTitles() = runTest {
    val sentinel = "UNIQUE_SENTINEL_CHAT_BODY_987654"
    val dbBytes = SyntheticObjectBoxBuilder().apply {
      addCharacter(testCharacterRow(1L, "Aria"))
      addConversation(TavoConversationRow(10L, "First Story", 0L, 0L, listOf(1L), emptyList(), emptyList()))
      addConversation(TavoConversationRow(11L, "Second Story", 0L, 0L, listOf(1L), emptyList(), emptyList()))
      addMessage(TavoMessageRow(101L, 10L, 1L, sentinel, "", hidden = false))
      addMessage(TavoMessageRow(102L, 11L, 1L, sentinel, "", hidden = false))
    }.build()
    val tbk = writeBackup(
      "dedup.tbk",
      CardFixtures.zip("backup_info.txt" to testBackupInfo(), "objectbox/data.mdb" to dbBytes),
    )

    val outcome = harness.importer().import(tbk, { error("unexpected duplicate") })
    val report = assertIs<ImportOutcome.Completed<TavoBackupImportReport>>(outcome).report
    assertEquals(2, report.imported.count { it.kind == TavoItemKind.Chat })

    val fingerprints = harness.existingChatFingerprints()
    assertEquals(2, fingerprints.size)
    assertTrue(fingerprints.none { it.sha256.contains(sentinel) })
    assertTrue(fingerprints.all { it.sha256.length == 64 })
  }

  @Test
  fun r1B2CorruptMessageIndexFailsBeforeAnyWriteAndStoresNothing() = runTest {
    val dbBytes = SyntheticObjectBoxBuilder().apply {
      addCharacter(testCharacterRow(1L, "Aria"))
      addConversation(TavoConversationRow(10L, "Story", 0L, 0L, listOf(1L), emptyList(), emptyList()))
      addRawEntity(entityId = 14, objectId = 101L, rawValue = byteArrayOf(1, 2, 3))
    }.build()
    val tbk = writeBackup(
      "corrupt-msg-index.tbk",
      CardFixtures.zip("backup_info.txt" to testBackupInfo(), "objectbox/data.mdb" to dbBytes),
    )

    val outcome = harness.importer().import(tbk, { error("unexpected duplicate") })
    assertEquals(ImportOutcome.Failed(TavoBackupProblem.Damaged), outcome)
    assertEquals(emptyList(), harness.chats.characters.list())
  }

  @Test
  fun r1B2CorruptMessageContentFailsOnlyThatChatAndPreservesEarlierItems() = runTest {
    val corruptContentMessage = buildMessageWithCorruptContentOffset(id = 201L, conversationId = 11L)
    val dbBytes = SyntheticObjectBoxBuilder().apply {
      addCharacter(testCharacterRow(1L, "Aria"))
      addConversation(TavoConversationRow(10L, "Good Story", 0L, 0L, listOf(1L), emptyList(), emptyList()))
      addConversation(TavoConversationRow(11L, "Broken Story", 0L, 0L, listOf(1L), emptyList(), emptyList()))
      addMessage(TavoMessageRow(101L, 10L, 1L, "Valid message", "", hidden = false))
      addRawEntity(entityId = 14, objectId = 201L, rawValue = corruptContentMessage)
    }.build()
    val tbk = writeBackup(
      "corrupt-single-chat.tbk",
      CardFixtures.zip("backup_info.txt" to testBackupInfo(), "objectbox/data.mdb" to dbBytes),
    )

    val outcome = harness.importer().import(tbk, { error("unexpected duplicate") })
    val report = assertIs<ImportOutcome.Completed<TavoBackupImportReport>>(outcome).report
    assertEquals(1, report.imported.count { it.kind == TavoItemKind.Character })
    assertEquals(1, report.imported.count { it.kind == TavoItemKind.Chat })
    assertEquals(1, report.failed.count { it.kind == TavoItemKind.Chat && it.reason == TavoItemFailure.Damaged })
  }

  @Test
  fun r1B3ChatAndLorebookAttachmentsRollBackAtomicallyAndReimportRestoresBoth() = runTest {
    val dbBytes = SyntheticObjectBoxBuilder().apply {
      addCharacter(testCharacterRow(1L, "Aria"))
      addLorebook(TavoLorebookRow(20L, "Quest Lore", """[{"name":"E","keywords":["k"]}]"""))
      addConversation(TavoConversationRow(10L, "Quest", 0L, 0L, listOf(1L), listOf(20L), emptyList()))
      addMessage(TavoMessageRow(101L, 10L, 1L, "Hello", "", hidden = false))
    }.build()
    val tbk = writeBackup(
      "atomic-chat.tbk",
      CardFixtures.zip("backup_info.txt" to testBackupInfo(), "objectbox/data.mdb" to dbBytes),
    )

    harness.chats.faults.failing = ChatWritePoint.ImportChatWritten
    val failedOutcome = harness.importer().import(tbk, { error("unexpected duplicate") })
    val failedReport = assertIs<ImportOutcome.Completed<TavoBackupImportReport>>(failedOutcome).report
    assertEquals(1, failedReport.failed.count { it.kind == TavoItemKind.Chat })
    assertEquals(emptyList(), harness.chats.repository.chats().first())

    harness.chats.faults.failing = null
    val retryOutcome = harness.importer().import(
      tbk,
      { AlreadyInLibraryAnswer(AlreadyInLibraryChoice.Cancel, forTheRestOfThePick = true) },
    )
    val retryReport = assertIs<ImportOutcome.Completed<TavoBackupImportReport>>(retryOutcome).report
    val chatId = retryReport.imported.single { it.kind == TavoItemKind.Chat }.id
    val attached = harness.lorebooks.repository.attachedTo(AttachTarget.Chat(chatId)).first()
    assertEquals(listOf("Quest Lore"), attached.map { it.name })
  }

  @Test
  fun r1B4AndS12DamagedAvatarPngFallsBackToObjectBoxFieldsWithNoAvatar() = runTest {
    val dbBytes = SyntheticObjectBoxBuilder().apply {
      addCharacter(testCharacterRow(1L, "Aria", description = "ObjectBox desc", avatar = "charaCard/broken.png"))
    }.build()
    val tbk = writeBackup(
      "damaged-avatar.tbk",
      CardFixtures.zip(
        "backup_info.txt" to testBackupInfo(),
        "objectbox/data.mdb" to dbBytes,
        "CharacterCards/broken.png" to byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10, 0, 0),
      ),
    )

    val outcome = harness.importer().import(tbk, { error("unexpected duplicate") })
    val report = assertIs<ImportOutcome.Completed<TavoBackupImportReport>>(outcome).report
    assertEquals(emptyList(), report.failed)
    val charId = report.imported.single().id
    val stored = assertIs<StoredCharacter.Readable>(
      harness.chats.characters.repository.storedCharacter(charId).first(),
    ).character
    assertEquals("ObjectBox desc", stored.fields.description)
    assertNull(stored.avatar)
  }

  @Test
  fun r1S7LeftOutCharacterDoesNotReceiveWorldLorebookAndR1S8ForeignSpeakerIsCleared() = runTest {
    val initial = SyntheticObjectBoxBuilder().apply {
      addCharacter(testCharacterRow(1L, "Aria"))
    }.build()
    val initialTbk = writeBackup(
      "seed.tbk",
      CardFixtures.zip("backup_info.txt" to testBackupInfo(), "objectbox/data.mdb" to initial),
    )
    val seedReport = assertIs<ImportOutcome.Completed<TavoBackupImportReport>>(
      harness.importer().import(initialTbk, { error("unexpected duplicate") }),
    ).report
    val existingAriaId = seedReport.imported.single().id

    val second = SyntheticObjectBoxBuilder().apply {
      addCharacter(testCharacterRow(1L, "Aria", extensionsJson = """{"world":"Realm"}"""))
      addCharacter(testCharacterRow(2L, "Bram"))
      addLorebook(TavoLorebookRow(20L, "Realm", """[{"name":"E","keywords":["k"]}]"""))
      addConversation(TavoConversationRow(10L, "Solo Aria", 0L, 0L, listOf(1L), emptyList(), emptyList()))
      addMessage(TavoMessageRow(101L, 10L, 2L, "Foreign speaker line", "", hidden = false))
    }.build()
    val secondTbk = writeBackup(
      "second.tbk",
      CardFixtures.zip("backup_info.txt" to testBackupInfo(), "objectbox/data.mdb" to second),
    )
    val report = assertIs<ImportOutcome.Completed<TavoBackupImportReport>>(
      harness.importer().import(
        secondTbk,
        { AlreadyInLibraryAnswer(AlreadyInLibraryChoice.Cancel, forTheRestOfThePick = false) },
      ),
    ).report
    assertEquals(emptyList(), harness.lorebooks.repository.attachedTo(AttachTarget.Character(existingAriaId)).first())
    val chatId = report.imported.single { it.kind == TavoItemKind.Chat }.id
    val messages = harness.chats.repository.messages(chatId).first()
    assertNull(messages.single().speakingCharacterId)
  }

  @Test
  fun r1S10RealExtractLeftByInterruptedRunIsSweptAtNextStart() = runTest {
    val dbBytes = SyntheticObjectBoxBuilder().apply {
      addPersona(TavoPersonaRow(1L, "Traveler", "desc", avatar = ""))
    }.build()
    val tbk = writeBackup(
      "extract-sweep.tbk",
      CardFixtures.zip("backup_info.txt" to testBackupInfo(), "objectbox/data.mdb" to dbBytes),
    )
    val openedArchive = assertIs<TavoBackupOpenResult.Opened>(harness.opener.open(tbk)).archive
    openedArchive.use { archive ->
      val openedDb = assertIs<TavoDatabaseOpenResult.Opened>(harness.databaseOpener.open(archive))
      assertEquals(1, harness.extracts.directory.listDirectoryEntries().size)
      assertFalse(openedDb.database.personas().isEmpty())
    }
    assertEquals(1, harness.extracts.directory.listDirectoryEntries().size)

    val scope = ApplicationScope(Dispatchers.Unconfined) { throw AssertionError(it) }
    TavoExtractsSweptAtStart(harness.extracts, scope)
    assertEquals(emptyList(), harness.extracts.directory.listDirectoryEntries())
  }

  @Test
  fun r1S10CancelDuringChatPhaseLeavesEarlierChatAndAttachmentsIntactAndDropsInFlightChat() = runTest {
    val dbBytes = SyntheticObjectBoxBuilder().apply {
      addCharacter(testCharacterRow(1L, "Aria"))
      addLorebook(TavoLorebookRow(20L, "Book", """[{"name":"E","keywords":["k"]}]"""))
      addConversation(TavoConversationRow(10L, "Chat One", 0L, 0L, listOf(1L), listOf(20L), emptyList()))
      addConversation(TavoConversationRow(11L, "Chat Two", 0L, 0L, listOf(1L), listOf(20L), emptyList()))
      addMessage(TavoMessageRow(101L, 10L, 1L, "First", "", hidden = false))
      addMessage(TavoMessageRow(102L, 11L, 1L, "Second", "", hidden = false))
    }.build()
    val tbk = writeBackup(
      "cancel-chat.tbk",
      CardFixtures.zip("backup_info.txt" to testBackupInfo(), "objectbox/data.mdb" to dbBytes),
    )
    var chatWrites = 0
    harness.chats.faults.onReaching[ChatWritePoint.ImportChatWritten] = {
      if (++chatWrites == 2) throw kotlinx.coroutines.CancellationException("killed mid-chat")
    }
    var cancelled = false
    try {
      harness.importer().import(tbk, { error("unexpected duplicate") })
    } catch (_: kotlinx.coroutines.CancellationException) {
      cancelled = true
    } finally {
      harness.chats.faults.onReaching.clear()
    }
    assertTrue(cancelled)
    val keptChats = harness.chats.repository.chats().first()
    assertEquals(listOf("Chat One"), keptChats.map { it.title })
    val attached = harness.lorebooks.repository.attachedTo(AttachTarget.Chat(keptChats.single().id)).first()
    assertEquals(listOf("Book"), attached.map { it.name })
  }

  private fun writeBackup(name: String, bytes: ByteArray): DesktopPickedFile {
    val file = directory.resolve(name)
    Files.write(file, bytes)
    return DesktopPickedFile(file)
  }
}

private fun buildMessageWithCorruptContentOffset(id: Long, conversationId: Long): ByteArray {
  val buf = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN)
  buf.putInt(0, 32)
  buf.putShort(4, 22)
  buf.putShort(6, 28)
  buf.putShort(8, 4)
  buf.putShort(10, 0)
  buf.putShort(12, 12)
  buf.putShort(14, 16)
  buf.putInt(32, 32 - 4)
  buf.putLong(36, id)
  buf.putInt(44, 0x00FF0000)
  buf.putLong(48, conversationId)
  return buf.array()
}

private fun testCharacterRow(
  id: Long,
  name: String,
  description: String = "",
  avatar: String = "",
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
  creator = "",
  characterVersion = "",
  extensionsJson = extensionsJson,
  nickname = "",
  source = emptyList(),
  groupOnlyGreetings = emptyList(),
  creationDate = null,
  modificationDate = null,
  creatorNotesMultilingualJson = "",
)

private fun testBackupInfo(): ByteArray = """
  app_version: 1.15.0
  database_format: 2
  minimum_restore_version: 1.15.0
""".trimIndent().encodeToByteArray()
