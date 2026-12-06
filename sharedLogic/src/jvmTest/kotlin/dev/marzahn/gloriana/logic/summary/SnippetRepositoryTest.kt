package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.chat.ChatDeleteResult
import dev.marzahn.gloriana.logic.chat.ChatLibrary
import dev.marzahn.gloriana.logic.chat.MessageActionResult
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.SwipeState
import dev.marzahn.gloriana.logic.chat.storage.ChatSummaryMessages
import dev.marzahn.gloriana.logic.chat.storage.MessageEntity
import dev.marzahn.gloriana.logic.chat.storage.SwipeEntity
import dev.marzahn.gloriana.logic.settings.LibrarySettings
import dev.marzahn.gloriana.logic.storage.RowKey
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.summary.storage.SNIPPETS_TABLE
import dev.marzahn.gloriana.logic.summary.storage.SnippetWrites
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class SnippetRepositoryTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun summaryReturnsUncoveredSnippetsDeepestLayerFirstThenOldestFirst() = runTest {
    ChatLibrary(directory).use { library ->
      val writes = library.snippetWrites()
      val snippets = library.snippets(writes = writes)
      val chat = library.started(library.newChat(library.character()))

      val l0a = library.savedLayer0(writes, chat.id, "L0 A", MessageRange(0, 1))
      val l0b = library.savedLayer0(writes, chat.id, "L0 B", MessageRange(2, 3))
      val l0c = library.savedLayer0(writes, chat.id, "L0 C", MessageRange(4, 5))
      val l0d = library.savedLayer0(writes, chat.id, "L0 D", MessageRange(6, 7))
      val l0e = library.savedLayer0(writes, chat.id, "L0 E", MessageRange(8, 9))

      val l1a = snippets.savedPromotion(writes, chat.id, layer = 1, sourceIds = listOf(l0a.id, l0b.id), text = "L1 A")
      val l1b = snippets.savedPromotion(writes, chat.id, layer = 1, sourceIds = listOf(l0c.id, l0d.id), text = "L1 B")
      val l2a = snippets.savedPromotion(writes, chat.id, layer = 2, sourceIds = listOf(l1a.id), text = "L2 A")

      assertEquals(listOf("L2 A", "L1 B", "L0 E"), snippets.summary(chat.id).map { it.text })
      val snapshot = snippets.summarySnapshot(chat.id)
      assertEquals(listOf("L2 A", "L1 B", "L0 E"), snapshot.snippets.map { it.text })
      assertEquals(9L, snapshot.lastCoveredPosition)
      val history = snippets.promptHistory(chat.id)
      val expectedMessages = library.messages(chat.id)
      assertEquals(snapshot, history.summary)
      assertEquals(
        expectedMessages.map { it.position to it.shown.text },
        history.messages.map { it.position to it.shown.text },
      )
      assertEquals(listOf(l0a.id, l0b.id), snippets.sourcesOf(l1a.id).map { it.id })
      assertNull(l1a.messageRange)
      assertEquals(MessageRange(8, 9), l0e.messageRange)

      val layers = snippets.layers(chat.id)
      assertEquals(listOf(0, 1, 2), layers.map { it.layer })
      assertEquals(listOf(l0a.id, l0b.id, l0c.id, l0d.id, l0e.id), layers[0].snippets.map { it.id })
      assertEquals(listOf(l1a.id, l1b.id), layers[1].snippets.map { it.id })
      assertEquals(listOf(l2a.id), layers[2].snippets.map { it.id })
    }
  }

  @Test
  fun verbatimWindowAndCountdownExcludeCoveredAndHiddenMessages() = runTest {
    ChatLibrary(directory).use { library ->
      val settings = library.summarySettings()
      val writes = library.snippetWrites()
      val snippets = library.snippets(settings, writes)
      val chat = library.started(library.newChat(library.character()))

      assertEquals(
        SummarySettingsSave.Saved,
        settings.save(SummarySettings(verbatimMessages = 3, snippetMessages = 2, verbatimTokens = 1_500)),
      )

      library.addMessage(chat.id, position = 1, role = MessageRole.User, text = "One")
      val m2 = library.addMessage(chat.id, position = 2, role = MessageRole.Character, text = "Two")
      val m3 = library.addMessage(chat.id, position = 3, role = MessageRole.User, text = "Three")
      val m4 = library.addMessage(chat.id, position = 4, role = MessageRole.Character, text = "Four")
      library.addMessage(chat.id, position = 5, role = MessageRole.User, text = "Five")

      assertEquals(MessageActionResult.Done, library.messageActions.setHidden(chat.id, setOf(m2, m4), hidden = true))

      val beforeSnippet = snippets.observeVerbatimWindow(chat.id).first()
      assertNull(beforeSnippet.lastCoveredPosition)
      assertFalse(beforeSnippet.hasCoveredMessages)
      assertEquals(6, beforeSnippet.messages.size)
      assertEquals(4, beforeSnippet.countedSize)

      val countdownBefore = snippets.observeCountdown(chat.id).first()
      assertEquals(4, countdownBefore.countedMessages)
      assertEquals(5, countdownBefore.threshold)
      assertEquals(1, countdownBefore.messagesUntilCut)
      assertEquals(1_500, countdownBefore.tokenLimit)
      assertEquals(0, countdownBefore.snippetCount)
      assertNull(countdownBefore.lastCoveredPosition)
      assertFalse(countdownBefore.cutDue)
      assertFalse(countdownBefore.cutDueByCount)

      assertEquals(MessageActionResult.Done, library.messageActions.setHidden(chat.id, setOf(m4), hidden = false))
      val countdownDue = snippets.observeCountdown(chat.id).first()
      assertEquals(5, countdownDue.countedMessages)
      assertEquals(5, countdownDue.threshold)
      assertEquals(0, countdownDue.messagesUntilCut)
      assertEquals(1_500, countdownDue.tokenLimit)
      assertTrue(countdownDue.cutDue)
      assertTrue(countdownDue.cutDueByCount)

      val l0 = library.savedLayer0(writes, chat.id, "Covered greeting through m2", MessageRange(0, 2))
      snippets.savedPromotion(writes, chat.id, layer = 1, sourceIds = listOf(l0.id), text = "Promoted")

      val afterSnippet = snippets.observeVerbatimWindow(chat.id).first()
      assertEquals(2L, afterSnippet.lastCoveredPosition)
      assertEquals(3L, afterSnippet.firstPosition)
      assertTrue(afterSnippet.hasCoveredMessages)
      assertEquals(listOf(3L, 4L, 5L), afterSnippet.messages.map { it.position })
      assertEquals(3, afterSnippet.countedSize)

      assertEquals(MessageActionResult.Done, library.messageActions.setHidden(chat.id, setOf(m3), hidden = true))
      val afterHideInWindow = snippets.observeCountdown(chat.id).first()
      assertEquals(2, afterHideInWindow.countedMessages)
      assertEquals(5, afterHideInWindow.threshold)
      assertEquals(3, afterHideInWindow.messagesUntilCut)
      assertEquals(1_500, afterHideInWindow.tokenLimit)
      assertEquals(1, afterHideInWindow.snippetCount)
      assertEquals(2L, afterHideInWindow.lastCoveredPosition)
      assertFalse(afterHideInWindow.cutDue)
    }
  }

  @Test
  fun editingAndMarkingStalePropagateUpThroughCoveredBy() = runTest {
    ChatLibrary(directory).use { library ->
      val writes = library.snippetWrites()
      val snippets = library.snippets(writes = writes)
      val chat = library.started(library.newChat(library.character()))

      val l0 = library.savedLayer0(writes, chat.id, "Original L0", MessageRange(0, 2))
      val l1 = snippets.savedPromotion(writes, chat.id, layer = 1, sourceIds = listOf(l0.id), text = "Original L1")
      val l2 = snippets.savedPromotion(writes, chat.id, layer = 2, sourceIds = listOf(l1.id), text = "Original L2")

      assertEquals(SnippetWriteResult.Saved, snippets.updateText(l0.id, "Edited L0"))

      val afterEdit = snippets.layers(chat.id).flatMap { it.snippets }.associateBy { it.id }
      assertEquals("Edited L0", afterEdit.getValue(l0.id).text)
      assertTrue(afterEdit.getValue(l0.id).edited)
      assertFalse(afterEdit.getValue(l0.id).stale)
      assertTrue(afterEdit.getValue(l1.id).stale)
      assertTrue(afterEdit.getValue(l2.id).stale)

      assertEquals(SnippetWriteResult.Saved, snippets.markStale(l0.id))
      val afterStale = snippets.layers(chat.id).flatMap { it.snippets }.associateBy { it.id }
      assertTrue(afterStale.getValue(l0.id).stale)
      assertTrue(afterStale.getValue(l1.id).stale)
      assertTrue(afterStale.getValue(l2.id).stale)

      assertEquals(SnippetWriteResult.Gone, snippets.updateText(Uuid.random(), "Missing"))
      assertEquals(SnippetWriteResult.Gone, snippets.markStale(Uuid.random()))
    }
  }

  @Test
  fun deletingAChatRemovesAndTombstonesOnlyItsSnippets() = runTest {
    ChatLibrary(directory).use { library ->
      val writes = library.snippetWrites()
      val snippets = library.snippets(writes = writes)
      val character = library.character()
      val deletedChat = library.started(library.newChat(character))
      val keptChat = library.started(library.newChat(character))

      val removedL0 = library.savedLayer0(writes, deletedChat.id, "Gone L0", MessageRange(0, 1))
      val removedL1 = snippets.savedPromotion(
        writes,
        deletedChat.id,
        layer = 1,
        sourceIds = listOf(removedL0.id),
        text = "Gone L1",
      )
      val keptL0 = library.savedLayer0(writes, keptChat.id, "Kept L0", MessageRange(0, 1))

      assertEquals(ChatDeleteResult.Deleted, library.repository.delete(deletedChat.id))

      assertEquals(emptyList(), snippets.layers(deletedChat.id))
      assertEquals(listOf(keptL0), snippets.summary(keptChat.id))

      val snippetTombstones = library.database.tombstoneDao().all()
        .filter { it.entityType == SNIPPETS_TABLE }
        .map { it.rowKey }
        .toSet()
      assertEquals(setOf(RowKey.Row(removedL0.id), RowKey.Row(removedL1.id)), snippetTombstones)
    }
  }

  @Test
  fun savePromotionRefusesInvalidSources() = runTest {
    ChatLibrary(directory).use { library ->
      val writes = library.snippetWrites()
      val snippets = library.snippets(writes = writes)
      val character = library.character()
      val chat = library.started(library.newChat(character))
      val otherChat = library.started(library.newChat(character))

      val l0 = library.savedLayer0(writes, chat.id, "L0", MessageRange(0, 1))
      val otherL0 = library.savedLayer0(writes, otherChat.id, "Other L0", MessageRange(0, 1))
      val l1 = snippets.savedPromotion(writes, chat.id, layer = 1, sourceIds = listOf(l0.id), text = "L1")
      val uncoveredL0 = library.savedLayer0(writes, chat.id, "L0 2", MessageRange(2, 3))

      val empty = emptyList<SnippetSnapshot>()
      assertEquals(
        SnippetSaveResult.InvalidSources,
        writes.savePromotionChecked(chat.id, 0, listOf(uncoveredL0.id), "Bad", empty),
      )
      assertEquals(SnippetSaveResult.InvalidSources, writes.savePromotionChecked(chat.id, 1, emptyList(), "Bad", empty))
      assertEquals(
        SnippetSaveResult.InvalidSources,
        writes.savePromotionChecked(chat.id, 1, listOf(Uuid.random()), "Bad", empty),
      )
      assertEquals(
        SnippetSaveResult.InvalidSources,
        writes.savePromotionChecked(chat.id, 1, listOf(otherL0.id), "Bad", empty),
      )
      assertEquals(
        SnippetSaveResult.InvalidSources,
        writes.savePromotionChecked(chat.id, 2, listOf(uncoveredL0.id), "Bad", empty),
      )
      assertEquals(
        SnippetSaveResult.InvalidSources,
        writes.savePromotionChecked(chat.id, 1, listOf(l0.id), "Bad", empty),
      )
      assertEquals(
        SnippetSaveResult.InvalidSources,
        writes.savePromotionChecked(chat.id, 1, listOf(uncoveredL0.id, uncoveredL0.id), "Bad", empty),
      )
      assertEquals(listOf(l1.id, uncoveredL0.id), snippets.summary(chat.id).map { it.id })
    }
  }

  private suspend fun ChatLibrary.savedLayer0(
    writes: SnippetWrites,
    chatId: Uuid,
    text: String,
    range: MessageRange,
  ): Snippet {
    val existing = database.chatDao().coveredMessagesInRange(chatId, range.firstPosition, range.lastPosition)
      .map { it.position }
      .toSet()
    for (pos in range.firstPosition..range.lastPosition) {
      if (pos !in existing) addMessage(chatId, pos, MessageRole.User, "Msg $pos")
    }
    val expected = database.chatDao().coveredMessagesInRange(chatId, range.firstPosition, range.lastPosition)
    return assertIs<SnippetSaveResult.Saved>(writes.saveLayer0Checked(chatId, text, range, expected)).snippet
  }

  private suspend fun SnippetRepository.savedPromotion(
    writes: SnippetWrites,
    chatId: Uuid,
    layer: Int,
    sourceIds: List<Uuid>,
    text: String,
  ): Snippet {
    val sources = sourceIds.mapNotNull { find(it) }
    val expected = snapshotSnippets(sources)
    return assertIs<SnippetSaveResult.Saved>(
      writes.savePromotionChecked(chatId, layer, sourceIds, text, expected),
    ).snippet
  }

  private fun ChatLibrary.summarySettings(): SummarySettingsStore =
    SummarySettingsStore(database, LibrarySettings(database, UpdatedAtClock(clock)), connections.lookup)

  private fun ChatLibrary.snippetWrites(): SnippetWrites = SnippetWrites(
    database,
    database.snippetDao(),
    UuidV7IdFactory,
    UpdatedAtClock(clock),
    ChatSummaryMessages(database.chatDao()),
  )

  private fun ChatLibrary.snippets(
    settings: SummarySettingsStore = summarySettings(),
    writes: SnippetWrites = snippetWrites(),
  ): SnippetRepository = SnippetRepository(
    database = database,
    dao = database.snippetDao(),
    writes = writes,
    chats = repository,
    settings = settings,
    windowTokens = windowTokenCounter(),
  )

  private suspend fun ChatLibrary.addMessage(chatId: Uuid, position: Long, role: MessageRole, text: String): Uuid {
    val messageId = UuidV7IdFactory.newId()
    val now = clock.now().toEpochMilliseconds()
    database.chatDao().insert(
      MessageEntity(
        id = messageId,
        chatId = chatId,
        position = position,
        role = role,
        speakingCharacterId = null,
        hidden = false,
        shownSwipe = 0,
        updatedAt = now,
      ),
    )
    database.chatDao().insert(
      SwipeEntity(
        id = UuidV7IdFactory.newId(),
        messageId = messageId,
        swipeIndex = 0,
        text = text,
        reasoning = "",
        state = SwipeState.Complete,
        updatedAt = now,
        failedLogId = null,
      ),
    )
    return messageId
  }
}
