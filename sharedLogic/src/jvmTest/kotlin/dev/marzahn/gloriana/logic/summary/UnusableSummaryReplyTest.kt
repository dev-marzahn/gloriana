package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.connection.ConnectionPick
import dev.marzahn.gloriana.logic.connection.HeldSecrets
import dev.marzahn.gloriana.logic.connection.api.ModelApi
import dev.marzahn.gloriana.logic.connection.api.ModelApiError
import dev.marzahn.gloriana.logic.connection.api.ModelEvent
import dev.marzahn.gloriana.logic.contextlog.RequestFailure
import dev.marzahn.gloriana.logic.generation.ReplyFailure
import dev.marzahn.gloriana.logic.generation.ReplyHarness
import dev.marzahn.gloriana.logic.keys.KeyFileResult
import kotlinx.coroutines.flow.filterNot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.time.Duration.Companion.seconds

private val ONE_CUT_DUE = SummarySettings(verbatimMessages = 6, snippetMessages = 2)
private const val MESSAGES_FOR_ONE_CUT = 7L

class UnusableSummaryReplyTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun aRefusalWithTextIsNotSaved() = assertNotSaved("refusal", ReplyFailure.Refused, RequestFailure.Refused)

  @Test
  fun aRefusalWithoutTextIsNotSaved() =
    assertNotSaved("refusal", ReplyFailure.Refused, RequestFailure.Refused, ModelApi::withoutText)

  @Test
  fun aFinishedSummaryWithoutTextIsNotSaved() =
    assertNotSaved("normal", ReplyFailure.GlorianaProblem, RequestFailure.GlorianaProblem, ModelApi::withoutText)

  @Test
  fun aSummaryStoppedAtTheTokenLimitIsNotSaved() = runBlocking {
    ReplyHarness(directory).use { harness ->
      val chat = harness.chat("length")
      harness.summarised(chat)

      assertEquals(emptyList(), harness.snippets.summary(chat.id))
      assertIs<SummaryFailure.CutOff>(harness.summaryScheduler.observeFailure(chat.id).first())
      val log = harness.library.contextLogs.logs(chat.id).first().single()
      assertEquals(RequestFailure.SummaryTooLong, log.failure)
    }
  }

  @Test
  fun aSummaryWhoseStreamEndsEarlyIsNotSaved() =
    assertNotSaved("cut-off", ReplyFailure.EndedEarly, RequestFailure.EndedEarly)

  private fun assertNotSaved(
    mode: String,
    why: ReplyFailure,
    logged: RequestFailure,
    modelApi: (ModelApi) -> ModelApi = { it },
  ) = runBlocking {
    ReplyHarness(directory, modelApi = modelApi).use { harness ->
      val chat = harness.chat(mode)
      harness.summarised(chat)

      harness.assertFailedAndLogged(chat, why, logged)
    }
  }

  @Test
  fun aSummaryWhoseKeyCannotBeOpenedFailsAndKeepsItsLog() = runBlocking {
    ReplyHarness(directory).use { harness ->
      val chat = harness.chat()
      val erased = harness.library.connections.vault.erase(assertNotNull(chat.connectionId))
      assertEquals(KeyFileResult.Done, erased)
      harness.summarised(chat)

      val keyMissing = ReplyFailure.Host(ModelApiError.KeysMissing(HeldSecrets.Key))
      harness.assertFailedAndLogged(chat, keyMissing, RequestFailure.KeysNotReady)
    }
  }

  private suspend fun ReplyHarness.assertFailedAndLogged(chat: Chat, why: ReplyFailure, logged: RequestFailure) {
    assertEquals(emptyList(), snippets.summary(chat.id))
    val failure = assertIs<SummaryFailure.RequestFailed>(summaryScheduler.observeFailure(chat.id).first())
    val log = library.contextLogs.logs(chat.id).first().single()
    assertEquals(why, failure.why)
    assertEquals(log.id, failure.logId)
    assertEquals(logged, log.failure)
  }

  @Test
  fun regeneratingKeepsTheSnippetWhenTheNewReplyIsUnusable() = runBlocking {
    ReplyHarness(directory).use { harness ->
      val chat = harness.chat("normal")
      harness.summarised(chat)
      val written = harness.snippets.summary(chat.id).single()

      val unusable = mapOf(
        "refusal" to ReplyFailure.Refused,
        "length" to ReplyFailure.SummaryTooLong,
        "cut-off" to ReplyFailure.EndedEarly,
      )
      unusable.forEach { (mode, why) ->
        harness.summarySettings.save(
          ONE_CUT_DUE.copy(summaryConnection = ConnectionPick.Chosen(harness.connected(mode))),
        )
        harness.summaryScheduler.regenerate(written.id)
        harness.idle(chat)

        assertEquals(written, harness.snippets.summary(chat.id).single(), mode)
        val failure = harness.summaryScheduler.observeRegenerationFailures(chat.id).first()[written.id]
        assertEquals(why, assertIs<SummaryFailure.RequestFailed>(failure, mode).why)
      }
    }
  }
}

private fun ModelApi.withoutText() = ModelApi { sections, connection ->
  reply(sections, connection).filterNot { it is ModelEvent.TextDelta }
}

private suspend fun ReplyHarness.summarised(chat: Chat) {
  summarySettings.save(ONE_CUT_DUE)
  for (position in 1L..MESSAGES_FOR_ONE_CUT) insertMessage(chat.id, position, "Turn $position")
  summaryScheduler.onMessageSaved(chat.id)
  idle(chat)
}

private suspend fun ReplyHarness.idle(chat: Chat) = withTimeout(15.seconds) {
  summaryScheduler.observeRunning(chat.id).first { !it }
}
