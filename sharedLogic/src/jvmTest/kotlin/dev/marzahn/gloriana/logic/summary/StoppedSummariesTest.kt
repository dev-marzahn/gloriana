package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.chat.ChatSettingChange
import dev.marzahn.gloriana.logic.connection.ConnectionPick
import dev.marzahn.gloriana.logic.connection.GlobalSamplersSave
import dev.marzahn.gloriana.logic.connection.Samplers
import dev.marzahn.gloriana.logic.connection.api.ModelApi
import dev.marzahn.gloriana.logic.connection.asDraft
import dev.marzahn.gloriana.logic.generation.ReplyFailure
import dev.marzahn.gloriana.logic.generation.ReplyHarness
import dev.marzahn.gloriana.logic.tokens.CountKind
import dev.marzahn.gloriana.logic.tokens.TokenCount
import dev.marzahn.gloriana.logic.tokens.TokenCounter
import dev.marzahn.gloriana.logic.tokens.TokenFactor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

private const val CUT_OFF = "length"
private const val WORKING = "normal"
private val SMALL_WINDOW = SummarySettings(verbatimMessages = 2, snippetMessages = 1)

class StoppedSummariesTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun aSummaryCutOffAtItsTokenLimitStopsTheChatAlsoAfterARestart() = runBlocking {
    val chat = StoppableChat(directory).use { host ->
      host.stoppedChat().also {
        repeat(2) { _ -> host.saveMessage(it.id) }

        assertEquals(1, host.requests)
        host.assertStopped(it.id)
      }
    }

    StoppableChat(directory).use { restarted ->
      restarted.assertStopped(chat.id)

      restarted.saveMessage(chat.id)

      assertEquals(0, restarted.requests)
      restarted.assertStopped(chat.id)

      restarted.tryNow(chat.id)

      assertEquals(1, restarted.requests)
    }
  }

  @Test
  fun aCutOffMergeIntoTheNextLayerStopsTheChat() = runBlocking {
    StoppableChat(directory).use { host ->
      val chat = host.chat(WORKING)
      repeat(4) { host.saveMessage(chat.id) }
      val written = host.harness.snippets.summary(chat.id)
      assertEquals(setOf(0), written.map { it.layer }.toSet())
      val before = host.requests

      host.harness.summarySettings.save(
        SMALL_WINDOW.copy(
          layerSize = 2,
          promoted = 2,
          summaryConnection = ConnectionPick.Chosen(host.harness.connected(CUT_OFF)),
        ),
      )
      host.askForSummary(chat.id)
      assertEquals(before + 1, host.requests)
      host.assertStopped(chat.id)

      host.saveMessage(chat.id)

      assertEquals(before + 1, host.requests)
      assertEquals(written, host.harness.snippets.summary(chat.id))
    }
  }

  @Test
  fun aMessageSavedWhileTheCutOffRequestRunsSendsAnotherOnlyAfterAChange() = runBlocking {
    StoppableChat(directory).use { host ->
      val chat = host.chat(CUT_OFF)
      host.saveMessage(chat.id)
      val prompts = listOf("Unchanged" to 1, "Changed" to 2)

      prompts.forEach { (prompt, sent) ->
        host.harness.summarySettings.save(SMALL_WINDOW.copy(summaryPrompt = "Unchanged"))
        val before = host.requests
        host.harness.gate.close()
        host.harness.insertMessage(chat.id, host.nextPosition(chat.id), "First")
        host.harness.summaryScheduler.tryNow(chat.id)
        withTimeout(15.seconds) { host.requestStarted.first { it > before } }

        host.harness.summarySettings.save(SMALL_WINDOW.copy(summaryPrompt = prompt))
        host.harness.insertMessage(chat.id, host.nextPosition(chat.id), "Second")
        host.harness.summaryScheduler.onMessageSaved(chat.id)
        host.harness.gate.open()
        host.awaitIdle(chat.id)

        assertEquals(before + sent, host.requests, prompt)
        host.assertStopped(chat.id)
      }
    }
  }

  @Test
  fun aMessageWhoseCheckOutlastsTheCutOffRequestSendsNoOther() = runBlocking {
    val tokens = HoldingItsFirstCount()
    StoppableChat(directory, tokens).use { host ->
      val chat = host.chat(CUT_OFF)
      host.harness.summarySettings.save(SMALL_WINDOW.copy(verbatimMessages = 9, verbatimTokens = 500))
      repeat(2) { host.harness.insertMessage(chat.id, host.nextPosition(chat.id), "Another line") }
      val slowCheck = launch { host.harness.summaryScheduler.onMessageSaved(chat.id) }
      withTimeout(15.seconds) { tokens.started.await() }

      host.askForSummary(chat.id)
      host.assertStopped(chat.id)
      tokens.mayFinish.complete(Unit)
      slowCheck.join()
      host.awaitIdle(chat.id)

      assertEquals(1, host.requests)
    }
  }

  @Test
  fun aChangedSettingSendsNothingUntilTheNextSavedMessage() = runBlocking {
    StoppableChat(directory).use { host ->
      val harness = host.harness
      val chat = host.stoppedChat()
      val connections = harness.library.connections
      val connection = connections.stored(assertNotNull(chat.connectionId))
      val changes = mapOf<String, suspend () -> Unit>(
        "summary prompt" to { harness.summarySettings.save(SMALL_WINDOW.copy(summaryPrompt = "Shorter")) },
        "layer size" to { harness.summarySettings.save(SMALL_WINDOW.copy(layerSize = 9)) },
        "a field of the Connection" to {
          connections.repository.update(connection.id, connection.asDraft().let {
            it.copy(fields = it.fields.copy(timeoutSeconds = 17))
          })
        },
        "global samplers" to {
          assertEquals(GlobalSamplersSave.Saved, harness.globalModel.setSamplers(Samplers(temperature = 0.5)))
        },
        "the chat's Connection" to {
          harness.library.repository.change(chat.id, ChatSettingChange.Connection(harness.connected(CUT_OFF)))
        },
        "summarisation's Connection" to {
          harness.summarySettings.save(
            SMALL_WINDOW.copy(summaryConnection = ConnectionPick.Chosen(harness.connected(CUT_OFF))),
          )
        },
      )

      changes.forEach { (named, change) ->
        val before = host.requests
        change()
        host.awaitIdle(chat.id)
        assertEquals(before, host.requests, named)

        host.saveMessage(chat.id)
        assertEquals(before + 1, host.requests, named)

        host.saveMessage(chat.id)
        assertEquals(before + 1, host.requests, named)
        host.assertStopped(chat.id)
      }
    }
  }

  @Test
  fun tryNowOnAConnectionThatWorksStartsTheChatAgain() = runBlocking {
    StoppableChat(directory).use { host ->
      val chat = host.stoppedChat()
      host.harness.summarySettings.save(
        SMALL_WINDOW.copy(summaryConnection = ConnectionPick.Chosen(host.harness.connected(WORKING))),
      )

      host.tryNow(chat.id)

      assertNull(host.failure(chat.id))
      val written = host.harness.snippets.summary(chat.id).size
      host.saveMessage(chat.id)
      assertEquals(written + 1, host.harness.snippets.summary(chat.id).size)
    }
  }

  @Test
  fun aRequestThatFailsAnotherWayAfterAStopIsTriedAgainAtTheNextSavedMessage() = runBlocking {
    StoppableChat(directory).use { host ->
      val chat = host.stoppedChat()
      host.harness.summarySettings.save(
        SMALL_WINDOW.copy(summaryConnection = ConnectionPick.Chosen(host.harness.connected("http-500"))),
      )
      host.tryNow(chat.id)
      assertIs<SummaryFailure.RequestFailed>(host.failure(chat.id))
      val before = host.requests

      host.saveMessage(chat.id)

      assertEquals(before + 1, host.requests)
    }
  }

  @Test
  fun regeneratingNeitherStopsAChatNorStartsAStoppedOne() = runBlocking {
    StoppableChat(directory).use { host ->
      val scheduler = host.harness.summaryScheduler
      val chat = host.chat(WORKING)
      host.saveMessage(chat.id)
      val snippet = host.harness.snippets.summary(chat.id).single()
      val cutOff = ConnectionPick.Chosen(host.harness.connected(CUT_OFF))
      val working = ConnectionPick.Chosen(host.harness.connected(WORKING))

      suspend fun regenerateOn(connection: ConnectionPick) {
        host.harness.summarySettings.save(SMALL_WINDOW.copy(summaryConnection = connection))
        scheduler.regenerate(snippet.id)
        host.awaitIdle(chat.id)
      }

      regenerateOn(cutOff)
      val failed = host.harness.summaryProgress.observeRegenerationFailures(chat.id).first()[snippet.id]
      assertEquals(ReplyFailure.SummaryTooLong, assertIs<SummaryFailure.RequestFailed>(failed).why)
      assertNull(host.failure(chat.id))

      host.saveMessage(chat.id)
      host.assertStopped(chat.id)

      listOf(cutOff, working).forEach { connection ->
        val before = host.requests
        regenerateOn(connection)
        assertEquals(before + 1, host.requests)
        host.assertStopped(chat.id)
      }
    }
  }
}

private class HoldingItsFirstCount : TokenCounter {
  val started = CompletableDeferred<Unit>()
  val mayFinish = CompletableDeferred<Unit>()

  override suspend fun count(text: String, model: String, factor: TokenFactor): TokenCount {
    if (started.complete(Unit)) mayFinish.await()
    return TokenCount(600, CountKind.Exact)
  }
}

private class StoppableChat(directory: Path, tokens: TokenCounter? = null) : AutoCloseable {
  val requestStarted = MutableStateFlow(0)
  val harness = ReplyHarness(directory, summaryTokens = tokens, modelApi = ::counted)
  val requests: Int get() = requestStarted.value

  private fun counted(api: ModelApi) = ModelApi { sections, connection ->
    api.reply(sections, connection).onStart { requestStarted.update { it + 1 } }
  }

  suspend fun chat(mode: String): Chat {
    harness.summarySettings.save(SMALL_WINDOW)
    return harness.chat(mode).also { harness.insertMessage(it.id, nextPosition(it.id), "Opening") }
  }

  suspend fun stoppedChat(): Chat = chat(CUT_OFF).also {
    saveMessage(it.id)
    assertStopped(it.id)
  }

  suspend fun nextPosition(chatId: Uuid): Long = harness.library.repository.messages(chatId).first().last().position + 1

  suspend fun saveMessage(chatId: Uuid) {
    harness.insertMessage(chatId, nextPosition(chatId), "Another line")
    askForSummary(chatId)
  }

  suspend fun askForSummary(chatId: Uuid) {
    harness.summaryScheduler.onMessageSaved(chatId)
    awaitIdle(chatId)
  }

  suspend fun tryNow(chatId: Uuid) {
    harness.summaryScheduler.tryNow(chatId)
    awaitIdle(chatId)
  }

  suspend fun awaitIdle(chatId: Uuid) = withTimeout(15.seconds) {
    harness.summaryProgress.observeRunning(chatId).first { !it }
  }

  suspend fun failure(chatId: Uuid): SummaryFailure? = harness.summaryProgress.observeFailure(chatId).first()

  suspend fun assertStopped(chatId: Uuid) {
    assertIs<SummaryFailure.CutOff>(failure(chatId))
  }

  override fun close() = harness.close()
}
