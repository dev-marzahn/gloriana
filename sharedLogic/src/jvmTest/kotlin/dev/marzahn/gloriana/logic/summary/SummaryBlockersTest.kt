package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.connection.ConnectionPick
import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.chat.ChatLibrary
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.SwipeState
import dev.marzahn.gloriana.logic.chat.storage.ChatSummaryMessages
import dev.marzahn.gloriana.logic.chat.storage.MessageEntity
import dev.marzahn.gloriana.logic.chat.storage.SwipeEntity
import dev.marzahn.gloriana.logic.connection.api.ModelApi
import dev.marzahn.gloriana.logic.generation.LiveReply
import dev.marzahn.gloriana.logic.generation.ReplyHarness
import dev.marzahn.gloriana.logic.generation.ReplyStartResult
import dev.marzahn.gloriana.logic.settings.LibrarySettings
import dev.marzahn.gloriana.logic.storage.CoveredMessageSnapshot
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.summary.storage.SnippetWrites
import dev.marzahn.gloriana.logic.tokens.TokenCount
import dev.marzahn.gloriana.logic.tokens.TokenCounter
import dev.marzahn.gloriana.logic.tokens.TokenFactor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

private val BLOCKER_TIMEOUT = 15.seconds

private val QA_SETTINGS = SummarySettings(
  verbatimMessages = 6,
  snippetMessages = 2,
  layerSize = 3,
  promoted = 2,
  layers = 3,
  summaryConnection = ConnectionPick.CurrentChat,
)

class SummaryBlockersTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun subsequentRegenerationRunsExclusivelyWithoutOverlap() = runBlocking {
    val regenEntered = CompletableDeferred<Unit>()
    val releaseRegen = CompletableDeferred<Unit>()
    val apiCalls = AtomicInteger(0)
    val concurrentCalls = AtomicInteger(0)
    val maxConcurrent = AtomicInteger(0)

    ReplyHarness(directory) { realApi ->
      ModelApi { sections, connection ->
        flow {
          val callNumber = apiCalls.incrementAndGet()
          val active = concurrentCalls.incrementAndGet()
          maxConcurrent.accumulateAndGet(active, ::maxOf)
          try {
            if (callNumber == 2) {
              regenEntered.complete(Unit)
              releaseRegen.await()
            }
            realApi.reply(sections, connection).collect { emit(it) }
          } finally {
            concurrentCalls.decrementAndGet()
          }
        }
      }
    }.use { harness ->
      val chat = harness.chat(mode = "normal")
      assertEquals(SummarySettingsSave.Saved, harness.summarySettings.save(QA_SETTINGS))
      for (pos in 1L..7L) {
        harness.insertMessage(chat.id, pos, "Turn $pos")
      }

      harness.summaryScheduler.onMessageSaved(chat.id)
      withTimeout(BLOCKER_TIMEOUT) { harness.summaryScheduler.observeRunning(chat.id).first { !it } }

      val snippet = harness.snippets.summary(chat.id).single()
      assertEquals(SnippetWriteResult.Saved, harness.snippets.updateText(snippet.id, "Manual edit"))
      assertEquals(SnippetWriteResult.Saved, harness.snippets.markStale(snippet.id))

      harness.summaryScheduler.regenerate(snippet.id)
      withTimeout(BLOCKER_TIMEOUT) { regenEntered.await() }
      assertTrue(harness.summaryScheduler.observeRunning(chat.id).first())

      harness.insertMessage(chat.id, 8L, "Turn 8")
      harness.insertMessage(chat.id, 9L, "Turn 9")
      harness.summaryScheduler.onMessageSaved(chat.id)
      assertTrue(harness.summaryScheduler.observeRunning(chat.id).first())
      assertEquals(1, maxConcurrent.get())

      releaseRegen.complete(Unit)
      withTimeout(BLOCKER_TIMEOUT) { harness.summaryScheduler.observeRunning(chat.id).first { !it } }

      val refreshed = harness.snippets.find(snippet.id)
      assertNotNull(refreshed)
      assertFalse(refreshed.stale)
      assertNotEquals("Manual edit", refreshed.text)
      assertEquals(2, harness.snippets.summary(chat.id).size)
      assertEquals(1, maxConcurrent.get())
    }
  }

  @Test
  fun checkedWritesMarkStaleOnChangedSourcesAndRejectPartlyRecalledRange() = runBlocking {
    ChatLibrary(directory).use { library ->
      val clock = UpdatedAtClock()
      val dao = library.database.snippetDao()
      val chatMessages = ChatSummaryMessages(library.database.chatDao())
      val libSettings = LibrarySettings(library.database, clock)
      val settings = SummarySettingsStore(library.database, libSettings, library.connections.lookup)
      val writes = SnippetWrites(library.database, dao, UuidV7IdFactory, clock, chatMessages)
      val snippets = SnippetRepository(
        library.database,
        dao,
        writes,
        library.repository,
        settings,
        library.windowTokenCounter(),
      )
      val chat = library.started(library.newChat(library.character()))
      for (pos in 1L..5L) library.insertMessage(chat.id, pos, "Msg $pos", clock)

      val staleExpected = listOf(CoveredMessageSnapshot(Uuid.random(), 0, hidden = false, swipeIndex = 0, text = "Old"))
      val l0a = assertIs<SnippetSaveResult.Saved>(
        writes.saveLayer0Checked(chat.id, "L0 A", MessageRange(0, 1), staleExpected),
      ).snippet
      assertTrue(l0a.stale)

      val dup = writes.saveLayer0Checked(chat.id, "Dup", MessageRange(0, 1), chatMessages.inRange(chat.id, 0, 1))
      val gone = writes.saveLayer0Checked(chat.id, "Gone", MessageRange(99, 100), emptyList())
      val part = writes.saveLayer0Checked(chat.id, "Part", MessageRange(2, 6), emptyList())
      assertEquals(listOf(dup, gone, part), List(3) { SnippetSaveResult.InvalidSources })

      val l0b = assertIs<SnippetSaveResult.Saved>(
        writes.saveLayer0Checked(chat.id, "L0 B", MessageRange(2, 3), chatMessages.inRange(chat.id, 2, 3)),
      ).snippet
      val outdatedPromo = listOf(
        SnippetSnapshot(l0a.id, "Old L0 A", stale = false, edited = false),
        SnippetSnapshot(l0b.id, l0b.text, stale = false, edited = false),
      )
      val l1 = assertIs<SnippetSaveResult.Saved>(
        writes.savePromotionChecked(chat.id, layer = 1, listOf(l0a.id, l0b.id), "L1", outdatedPromo),
      ).snippet
      assertTrue(l1.stale)

      assertEquals(
        SnippetWriteResult.Saved,
        writes.saveRegenerated(l0a.id, "Regen L0 A", RegenerationSources.Messages(MessageRange(0, 1), staleExpected)),
      )
      assertTrue(snippets.find(l0a.id)!!.stale)
      assertEquals(
        SnippetWriteResult.Saved,
        writes.saveRegenerated(l1.id, "Regen L1", RegenerationSources.Snippets(outdatedPromo)),
      )
      assertTrue(snippets.find(l1.id)!!.stale)
    }
  }

  @Test
  fun sendStillStartsReplyAndRecordsProblemWhenSummaryCheckThrows() = runBlocking {
    val throwingTokens = object : TokenCounter {
      override suspend fun count(text: String, model: String, factor: TokenFactor): TokenCount =
        error("boom in summary token count")
    }
    ReplyHarness(directory, summaryTokens = throwingTokens).use { harness ->
      val chat = harness.chat(mode = "normal")
      assertEquals(SummarySettingsSave.Saved, harness.summarySettings.save(QA_SETTINGS.copy(verbatimTokens = 500)))
      for (pos in 1L..3L) {
        harness.insertMessage(chat.id, pos, "Turn $pos")
      }

      val result = harness.writer.send(chat.id, "Hello")
      assertIs<ReplyStartResult.Started>(result)
      harness.settled(chat.id)

      val messages = harness.library.repository.messages(chat.id).first()
      val savedReply = messages.firstOrNull { it.id == result.messageId }
      assertNotNull(savedReply)
      assertTrue(savedReply.shown.text.isNotBlank())
      assertTrue("Summary check after saved message failed" in harness.problems)
      assertEquals(SummaryFailure.Failed, harness.summaryScheduler.observeFailure(chat.id).first())
      val persisted = SummaryWarnings(
        LibrarySettings(harness.library.database, UpdatedAtClock()),
        ProblemLog { _, _ -> },
      ).observe().first()[chat.id]
      assertEquals(SummaryFailure.Restored, persisted)
    }
  }

  @Test
  fun stoppedUnfinishedReplyTriggersSummaryCheck() = runBlocking {
    ReplyHarness(directory).use { harness ->
      val chat = harness.chat(mode = "normal")
      assertEquals(SummarySettingsSave.Saved, harness.summarySettings.save(QA_SETTINGS))
      for (pos in 1L..5L) {
        harness.insertMessage(chat.id, pos, "Turn $pos")
      }

      harness.gate.close(1)
      val started = harness.writer.send(chat.id, "Message 6")
      assertIs<ReplyStartResult.Started>(started)
      harness.arrivedSome(chat.id)
      harness.writer.stop(chat.id)
      assertIs<LiveReply.Unfinished>(harness.settled(chat.id))
      harness.gate.open()

      withTimeout(BLOCKER_TIMEOUT) {
        harness.snippets.observeVerbatimWindow(chat.id).first { it.hasCoveredMessages }
      }
      assertEquals(1, harness.snippets.summary(chat.id).size)
    }
  }
}

private suspend fun ChatLibrary.insertMessage(chatId: Uuid, position: Long, text: String, clock: UpdatedAtClock) {
  val id = UuidV7IdFactory.newId()
  val now = clock.now()
  database.chatDao().insert(
    MessageEntity(id, chatId, position, MessageRole.User, null, shownSwipe = 0, hidden = false, updatedAt = now),
  )
  database.chatDao().insert(
    SwipeEntity(UuidV7IdFactory.newId(), id, 0, text, "", SwipeState.Complete, now, failedLogId = null),
  )
}

private suspend fun ReplyHarness.insertMessage(chatId: Uuid, position: Long, text: String) {
  library.insertMessage(chatId, position, text, UpdatedAtClock())
}
