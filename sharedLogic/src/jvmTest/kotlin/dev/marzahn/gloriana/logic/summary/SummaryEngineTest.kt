package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.connection.ConnectionPick
import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.chat.ChatChangeResult
import dev.marzahn.gloriana.logic.chat.ChatLibrary
import dev.marzahn.gloriana.logic.chat.ChatSettingChange
import dev.marzahn.gloriana.logic.chat.MessageActionResult
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.SwipeState
import dev.marzahn.gloriana.logic.chat.storage.ChatSummaryMessages
import dev.marzahn.gloriana.logic.chat.storage.MessageEntity
import dev.marzahn.gloriana.logic.chat.storage.SwipeEntity
import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.connection.ConnectionDraft
import dev.marzahn.gloriana.logic.connection.ConnectionFields
import dev.marzahn.gloriana.logic.connection.GlobalModelSettings
import dev.marzahn.gloriana.logic.connection.KeyInput
import dev.marzahn.gloriana.logic.connection.RequestConnections
import dev.marzahn.gloriana.logic.connection.api.ModelApi
import dev.marzahn.gloriana.logic.connection.api.ModelEvent
import dev.marzahn.gloriana.logic.connection.api.StubHostReplies
import dev.marzahn.gloriana.logic.connection.api.VaultModelApi
import dev.marzahn.gloriana.logic.contextlog.LogOrigin
import dev.marzahn.gloriana.logic.contextlog.RequestFailure
import dev.marzahn.gloriana.logic.contextlog.RequestKind
import dev.marzahn.gloriana.logic.generation.ReplyCollector
import dev.marzahn.gloriana.logic.generation.ReplyFailure
import dev.marzahn.gloriana.logic.generation.TextRequests
import dev.marzahn.gloriana.logic.personas.PersonaFields
import dev.marzahn.gloriana.logic.personas.PersonaSaveResult
import dev.marzahn.gloriana.logic.prompt.AssemblyWrites
import dev.marzahn.gloriana.logic.prompt.macros.ClockReading
import dev.marzahn.gloriana.logic.prompt.macros.MacroMoment
import dev.marzahn.gloriana.logic.prompt.macros.MacroMoments
import dev.marzahn.gloriana.logic.regexscripts.ChatMacroContexts
import dev.marzahn.gloriana.logic.settings.LibrarySettings
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.summary.storage.SnippetWrites
import dev.marzahn.gloriana.logic.tasks.BackgroundNotice
import dev.marzahn.gloriana.logic.tasks.KeepAlive
import dev.marzahn.gloriana.logic.tasks.KeepAliveLosses
import dev.marzahn.gloriana.logic.tasks.TaskHold
import dev.marzahn.gloriana.logic.tasks.TaskRunner
import dev.marzahn.gloriana.logic.testing.stopBeforeItsDatabaseCloses
import dev.marzahn.gloriana.logic.tokens.CountCache
import dev.marzahn.gloriana.logic.tokens.JTokkitTokens
import dev.marzahn.gloriana.logic.tokens.LocalTokenCounter
import dev.marzahn.gloriana.logic.tokens.TokenCount
import dev.marzahn.gloriana.logic.tokens.TokenCounter
import dev.marzahn.gloriana.logic.tokens.TokenFactor
import dev.marzahn.gloriana.logic.variables.VariableChange
import dev.marzahn.gloriana.logic.variables.VariableScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

private val TEST_TIMEOUT = 15.seconds
private const val HIDDEN_MARKER = "HIDDEN_MARKER_NEVER_SUMMARISED"
private const val TEST_KEY = "sk-summary-test-key"

private val CUJ9_QA_SETTINGS = SummarySettings(
  verbatimMessages = 6,
  snippetMessages = 2,
  layerSize = 3,
  promoted = 2,
  layers = 3,
)

class SummaryEngineTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun cuj9QaNumbersFormThreeLayersKeepCoverageDisjointAndExcludeHiddenText() = runBlocking {
    SummaryHarness(directory).use { harness ->
      val summaryConn = harness.saveConnection("Summariser", "normal")
      val chatConn = harness.saveConnection("Chat", "slow")
      assertEquals(
        SummarySettingsSave.Saved,
        harness.settings.save(CUJ9_QA_SETTINGS.copy(summaryConnection = ConnectionPick.Chosen(summaryConn))),
      )
      val chat = harness.library.started(
        harness.library.newChat(harness.library.character()).copy(connectionId = chatConn),
      )
      val hiddenId = harness.addMessage(chat.id, position = 1, role = MessageRole.User, text = HIDDEN_MARKER)
      val hidden = harness.library.messageActions.setHidden(chat.id, setOf(hiddenId), hidden = true)
      assertEquals(MessageActionResult.Done, hidden)

      for (pos in 2L..46L) {
        val role = if (pos % 2 == 0L) MessageRole.Character else MessageRole.User
        harness.addMessage(chat.id, position = pos, role = role, text = "Turn $pos")
        harness.scheduler.onMessageSaved(chat.id)
        harness.awaitIdle(chat.id)
        harness.assertNoOverlap(chat.id)
      }

      val layers = harness.snippets.layers(chat.id)
      assertEquals(listOf(0, 1, 2), layers.map { it.layer })
      val layer2 = layers.first { it.layer == 2 }.snippets
      assertTrue(layer2.size >= 4)
      assertTrue(layer2.all { it.coveredBy == null })

      val recorded = harness.stub.host.recorded()
      assertFalse(HIDDEN_MARKER in recorded)
      assertTrue("/normal/v1/chat/completions" in recorded)
      assertFalse("/slow/v1/chat/completions" in recorded)

      val logs = harness.library.contextLogs.logs(chat.id).first()
      assertTrue(logs.isNotEmpty())
      assertTrue(logs.all { it.kind == RequestKind.Summarisation && it.failure == null })
      val detail = harness.library.contextLogs.log(logs.first().id).first()
      assertNotNull(detail)
      assertNull(detail.used.preset)
      assertEquals(listOf(LogOrigin.SummaryPrompt, LogOrigin.SummarySources), detail.sections.map { it.origin })
    }
  }

  @Test
  fun host500KeepsMessagesVerbatimWarnsAndRetriesOnNextSavedMessage() = runBlocking {
    SummaryHarness(directory).use { harness ->
      val failingConn = harness.saveConnection("Failing", "http-500")
      val workingConn = harness.saveConnection("Working", "normal")
      assertEquals(
        SummarySettingsSave.Saved,
        harness.settings.save(CUJ9_QA_SETTINGS.copy(summaryConnection = ConnectionPick.Chosen(failingConn))),
      )
      val chat = harness.library.started(
        harness.library.newChat(harness.library.character()).copy(connectionId = workingConn),
      )
      for (pos in 1L..7L) {
        harness.addMessage(chat.id, position = pos, role = MessageRole.User, text = "Line $pos")
      }

      harness.scheduler.onMessageSaved(chat.id)
      harness.awaitIdle(chat.id)

      val failure = harness.progress.observeFailure(chat.id).first()
      assertIs<ReplyFailure.Host>(assertIs<SummaryFailure.RequestFailed>(failure).why)
      assertTrue(harness.snippets.layers(chat.id).isEmpty())
      assertEquals(8, harness.snippets.observeVerbatimWindow(chat.id).first().countedSize)

      val failedLog = harness.library.contextLogs.logs(chat.id).first().first()
      assertEquals(RequestKind.Summarisation, failedLog.kind)
      assertEquals(RequestFailure.HostError, failedLog.failure)

      harness.addMessage(chat.id, position = 8L, role = MessageRole.Character, text = "Line 8")
      assertEquals(9, harness.snippets.observeVerbatimWindow(chat.id).first().countedSize)

      assertEquals(
        SummarySettingsSave.Saved,
        harness.settings.save(CUJ9_QA_SETTINGS.copy(summaryConnection = ConnectionPick.Chosen(workingConn))),
      )
      harness.scheduler.onMessageSaved(chat.id)
      harness.awaitIdle(chat.id)

      assertNull(harness.progress.observeFailure(chat.id).first())
      assertEquals(1, harness.snippets.summary(chat.id).size)
      assertEquals(7, harness.snippets.observeVerbatimWindow(chat.id).first().countedSize)
    }
  }

  @Test
  fun killMidJobAgainstStubHostLeavesNoPartialSnippetAndPersistsWarning() = runBlocking {
    val chatId: Uuid
    val firstChunk = CompletableDeferred<Unit>()
    SummaryHarness(
      directory,
      wrapApi = { real ->
        ModelApi { sections, connection ->
          flow {
            real.reply(sections, connection).collect { event ->
              if (event is ModelEvent.TextDelta) firstChunk.complete(Unit)
              emit(event)
            }
          }
        }
      },
    ).use { harness ->
      val conn = harness.saveConnection("Stalled", "stall", timeoutSeconds = 10)
      assertEquals(
        SummarySettingsSave.Saved,
        harness.settings.save(CUJ9_QA_SETTINGS.copy(summaryConnection = ConnectionPick.Chosen(conn))),
      )
      val chat = harness.library.started(
        harness.library.newChat(harness.library.character()).copy(connectionId = conn),
      )
      chatId = chat.id
      for (pos in 1L..7L) {
        harness.addMessage(chat.id, position = pos, role = MessageRole.User, text = "Line $pos")
      }

      harness.scheduler.onMessageSaved(chat.id)
      withTimeout(TEST_TIMEOUT) { firstChunk.await() }
      assertTrue("/stall/v1/chat/completions" in harness.stub.host.recorded())
      harness.scope.stopBeforeItsDatabaseCloses()

      assertTrue(harness.snippets.layers(chat.id).isEmpty())
      assertEquals(8, harness.snippets.observeVerbatimWindow(chat.id).first().countedSize)
      assertEquals(SummaryFailure.Interrupted, harness.warnings.find(chat.id))
    }

    SummaryHarness(directory).use { reopened ->
      assertTrue(reopened.snippets.layers(chatId).isEmpty())
      assertEquals(8, reopened.snippets.observeVerbatimWindow(chatId).first().countedSize)
      assertEquals(SummaryFailure.Interrupted, reopened.progress.observeFailure(chatId).first())
    }
  }

  @Test
  fun currentChatSendsThroughChatConnectionAndWarnsWhenChatHasNone() = runBlocking {
    SummaryHarness(directory).use { harness ->
      val chatConn = harness.saveConnection("ChatOwn", "normal")
      assertEquals(
        SummarySettingsSave.Saved,
        harness.settings.save(CUJ9_QA_SETTINGS.copy(summaryConnection = ConnectionPick.CurrentChat)),
      )

      val noConnChat = harness.library.started(
        harness.library.newChat(harness.library.character()).copy(connectionId = null),
      )
      for (pos in 1L..7L) {
        harness.addMessage(noConnChat.id, position = pos, role = MessageRole.User, text = "Line $pos")
      }
      harness.scheduler.onMessageSaved(noConnChat.id)
      harness.awaitIdle(noConnChat.id)
      assertEquals(SummaryFailure.NoConnection, harness.progress.observeFailure(noConnChat.id).first())
      assertTrue(harness.snippets.layers(noConnChat.id).isEmpty())

      val withConnChat = harness.library.started(
        harness.library.newChat(harness.library.character()).copy(connectionId = chatConn),
      )
      for (pos in 1L..7L) {
        harness.addMessage(withConnChat.id, position = pos, role = MessageRole.User, text = "Line $pos")
      }
      harness.scheduler.onMessageSaved(withConnChat.id)
      harness.awaitIdle(withConnChat.id)
      assertNull(harness.progress.observeFailure(withConnChat.id).first())
      assertEquals(1, harness.snippets.summary(withConnChat.id).size)
      assertTrue("/normal/v1/chat/completions" in harness.stub.host.recorded())
    }
  }

  @Test
  fun sourceChangeMidJobSavesSnippetStaleAndRegenerateRewritesFromStoredSources() = runBlocking {
    val entered = CompletableDeferred<Unit>()
    val proceed = CompletableDeferred<Unit>()
    var gated = true
    SummaryHarness(
      directory,
      wrapApi = { real ->
        ModelApi { sections, connection ->
          flow {
            if (gated) {
              gated = false
              entered.complete(Unit)
              proceed.await()
            }
            real.reply(sections, connection).collect { emit(it) }
          }
        }
      },
      transform = SummarySourceTransform { text, _ -> SummarySourceResult("[transformed]\n$text") },
    ).use { harness ->
      val conn = harness.saveConnection("Chat", "normal")
      assertEquals(SummarySettingsSave.Saved, harness.settings.save(CUJ9_QA_SETTINGS))
      val chat = harness.library.started(
        harness.library.newChat(harness.library.character()).copy(connectionId = conn),
      )
      val m1 = harness.addMessage(chat.id, position = 1, role = MessageRole.User, text = "Original")
      for (pos in 2L..7L) {
        harness.addMessage(chat.id, position = pos, role = MessageRole.Character, text = "Reply $pos")
      }

      harness.scheduler.onMessageSaved(chat.id)
      withTimeout(TEST_TIMEOUT) { entered.await() }
      assertEquals(MessageActionResult.Done, harness.library.messageActions.editMessage(m1, "Edited mid-job"))
      proceed.complete(Unit)
      harness.awaitIdle(chat.id)

      val saved = harness.snippets.summary(chat.id).single()
      assertTrue(saved.stale)
      assertTrue("[transformed]" in harness.stub.host.recorded())

      assertEquals(SnippetWriteResult.Saved, harness.snippets.updateText(saved.id, "Manual edit"))
      val edited = harness.snippets.find(saved.id)
      assertNotNull(edited)
      assertTrue(edited.edited)

      harness.scheduler.regenerate(saved.id)
      harness.awaitIdle(chat.id)

      val regenerated = harness.snippets.find(saved.id)
      assertNotNull(regenerated)
      assertFalse(regenerated.stale)
      assertFalse(regenerated.edited)
      assertNotEquals("Manual edit", regenerated.text)
      assertTrue("Edited mid-job" in harness.stub.host.recorded())
    }
  }

  @Test
  fun summaryTaskPublishesSummaryBackgroundNotice() = runBlocking {
    val entered = CompletableDeferred<Unit>()
    val proceed = CompletableDeferred<Unit>()
    SummaryHarness(
      directory,
      wrapApi = { real ->
        ModelApi { sections, connection ->
          flow {
            entered.complete(Unit)
            proceed.await()
            real.reply(sections, connection).collect { emit(it) }
          }
        }
      },
    ).use { harness ->
      val conn = harness.saveConnection("Chat", "normal")
      assertEquals(SummarySettingsSave.Saved, harness.settings.save(CUJ9_QA_SETTINGS))
      val chat = harness.library.started(
        harness.library.newChat(harness.library.character()).copy(connectionId = conn),
      )
      for (pos in 1L..7L) {
        harness.addMessage(chat.id, position = pos, role = MessageRole.User, text = "Line $pos")
      }

      harness.scheduler.onMessageSaved(chat.id)
      withTimeout(TEST_TIMEOUT) { entered.await() }
      val notice = withTimeout(TEST_TIMEOUT) {
        requireNotNull(harness.keepAlive.shown).first { it == BackgroundNotice.OneSummary(chat.id) }
      }
      proceed.complete(Unit)
      harness.awaitIdle(chat.id)
      assertEquals(BackgroundNotice.OneSummary(chat.id), notice)
    }
  }

  @Test
  fun regenerationTracksActiveSnippetAndPerSnippetFailureWithoutClobberingChatFailure() = runBlocking {
    val entered = CompletableDeferred<Unit>()
    val proceed = CompletableDeferred<Unit>()
    var gateRegen = false
    SummaryHarness(
      directory,
      wrapApi = { real ->
        ModelApi { sections, connection ->
          flow {
            if (gateRegen) {
              gateRegen = false
              entered.complete(Unit)
              proceed.await()
            }
            real.reply(sections, connection).collect { emit(it) }
          }
        }
      },
    ).use { harness ->
      val workingConn = harness.saveConnection("Working", "normal")
      val failingConn = harness.saveConnection("Failing", "http-500")
      assertEquals(
        SummarySettingsSave.Saved,
        harness.settings.save(CUJ9_QA_SETTINGS.copy(summaryConnection = ConnectionPick.Chosen(workingConn))),
      )
      val chat = harness.library.started(
        harness.library.newChat(harness.library.character()).copy(connectionId = workingConn),
      )
      for (pos in 1L..7L) {
        harness.addMessage(chat.id, position = pos, role = MessageRole.User, text = "Line $pos")
      }
      harness.scheduler.onMessageSaved(chat.id)
      harness.awaitIdle(chat.id)

      val snippet = harness.snippets.observeSnippets(chat.id).first().single()

      assertEquals(
        SummarySettingsSave.Saved,
        harness.settings.save(CUJ9_QA_SETTINGS.copy(summaryConnection = ConnectionPick.Chosen(failingConn))),
      )
      gateRegen = true
      harness.scheduler.regenerate(snippet.id)
      withTimeout(TEST_TIMEOUT) { entered.await() }
      assertEquals(snippet.id, harness.progress.observeRegeneratingSnippet(chat.id).first())
      proceed.complete(Unit)
      harness.awaitIdle(chat.id)

      assertNull(harness.progress.observeRegeneratingSnippet(chat.id).first())
      assertNull(harness.progress.observeFailure(chat.id).first())
      val regenFailures = harness.progress.observeRegenerationFailures(chat.id).first()
      assertIs<ReplyFailure.Host>(assertIs<SummaryFailure.RequestFailed>(regenFailures[snippet.id]).why)

      assertEquals(
        SummarySettingsSave.Saved,
        harness.settings.save(CUJ9_QA_SETTINGS.copy(summaryConnection = ConnectionPick.Chosen(workingConn))),
      )
      harness.scheduler.regenerate(snippet.id)
      harness.awaitIdle(chat.id)

      assertTrue(harness.progress.observeRegenerationFailures(chat.id).first().isEmpty())
    }
  }

  @Test
  fun regenerationFailureClearsWhenSnippetIsRemovedByRecall() = runBlocking {
    SummaryHarness(directory).use { harness ->
      val workingConn = harness.saveConnection("Working", "normal")
      val failingConn = harness.saveConnection("Failing", "http-500")
      assertEquals(
        SummarySettingsSave.Saved,
        harness.settings.save(CUJ9_QA_SETTINGS.copy(summaryConnection = ConnectionPick.Chosen(workingConn))),
      )
      val chat = harness.library.started(
        harness.library.newChat(harness.library.character()).copy(connectionId = workingConn),
      )
      val firstMsgId = harness.library.repository.messages(chat.id).first().first().id
      for (pos in 1L..7L) {
        harness.addMessage(chat.id, position = pos, role = MessageRole.User, text = "Line $pos")
      }
      harness.scheduler.onMessageSaved(chat.id)
      harness.awaitIdle(chat.id)
      val snippet = harness.snippets.observeSnippets(chat.id).first().single()

      assertEquals(
        SummarySettingsSave.Saved,
        harness.settings.save(CUJ9_QA_SETTINGS.copy(summaryConnection = ConnectionPick.Chosen(failingConn))),
      )
      harness.scheduler.regenerate(snippet.id)
      harness.awaitIdle(chat.id)
      assertTrue(snippet.id in harness.progress.observeRegenerationFailures(chat.id).first())

      harness.library.messageActions.recall(chat.id, firstMsgId)
      assertTrue(harness.progress.observeRegenerationFailures(chat.id).first().isEmpty())
    }
  }

  @Test
  fun regenerationTimeoutRecordsBackgroundTimeRanOutOnSnippetNotChat() = runBlocking {
    val entered = CompletableDeferred<Unit>()
    val hold = CompletableDeferred<Unit>()
    var gateRegen = false
    SummaryHarness(
      directory,
      wrapApi = { real ->
        ModelApi { sections, connection ->
          flow {
            if (gateRegen) {
              gateRegen = false
              entered.complete(Unit)
              hold.await()
            }
            real.reply(sections, connection).collect { emit(it) }
          }
        }
      },
    ).use { harness ->
      val conn = harness.saveConnection("Working", "normal")
      assertEquals(
        SummarySettingsSave.Saved,
        harness.settings.save(CUJ9_QA_SETTINGS.copy(summaryConnection = ConnectionPick.Chosen(conn))),
      )
      val chat = harness.library.started(
        harness.library.newChat(harness.library.character()).copy(connectionId = conn),
      )
      for (pos in 1L..7L) {
        harness.addMessage(chat.id, position = pos, role = MessageRole.User, text = "Line $pos")
      }
      harness.scheduler.onMessageSaved(chat.id)
      harness.awaitIdle(chat.id)
      val snippet = harness.snippets.observeSnippets(chat.id).first().single()

      gateRegen = true
      harness.scheduler.regenerate(snippet.id)
      withTimeout(TEST_TIMEOUT) { entered.await() }
      harness.keepAlive.losses?.backgroundTimeRanOut()
      harness.awaitIdle(chat.id)

      assertNull(harness.progress.observeFailure(chat.id).first())
      assertEquals(
        SummaryFailure.BackgroundTimeRanOut,
        harness.progress.observeRegenerationFailures(chat.id).first()[snippet.id],
      )
    }
  }

  @Test
  fun timeoutBetweenStepsAfterSuccessfulRegenerationRecordsChatFailureNotSnippet() = runBlocking {
    val enteredNextDue = CompletableDeferred<Unit>()
    val holdNextDue = CompletableDeferred<Unit>()
    var armOnNextReply = false
    var gateNextDue = false
    val realTokens = LocalTokenCounter(JTokkitTokens(CountCache(capacity = 100)))
    val gatedTokens = object : TokenCounter {
      override suspend fun count(text: String, model: String, factor: TokenFactor): TokenCount {
        if (gateNextDue) {
          gateNextDue = false
          enteredNextDue.complete(Unit)
          holdNextDue.await()
        }
        return realTokens.count(text, model, factor)
      }
    }
    SummaryHarness(
      directory,
      wrapApi = { real ->
        ModelApi { sections, connection ->
          flow {
            real.reply(sections, connection).collect { emit(it) }
            if (armOnNextReply) {
              armOnNextReply = false
              gateNextDue = true
            }
          }
        }
      },
      tokenCounter = gatedTokens,
    ).use { harness ->
      val conn = harness.saveConnection("Working", "normal")
      assertEquals(
        SummarySettingsSave.Saved,
        harness.settings.save(
          CUJ9_QA_SETTINGS.copy(verbatimTokens = 500, summaryConnection = ConnectionPick.Chosen(conn)),
        ),
      )
      val chat = harness.library.started(
        harness.library.newChat(harness.library.character()).copy(connectionId = conn),
      )
      for (pos in 1L..7L) {
        harness.addMessage(chat.id, position = pos, role = MessageRole.User, text = "Line $pos")
      }
      harness.scheduler.onMessageSaved(chat.id)
      harness.awaitIdle(chat.id)
      val snippet = harness.snippets.observeSnippets(chat.id).first().single()

      armOnNextReply = true
      harness.scheduler.regenerate(snippet.id)
      withTimeout(TEST_TIMEOUT) { enteredNextDue.await() }
      harness.keepAlive.losses?.backgroundTimeRanOut()
      harness.awaitIdle(chat.id)

      assertTrue(harness.progress.observeRegenerationFailures(chat.id).first().isEmpty())
      assertEquals(SummaryFailure.BackgroundTimeRanOut, harness.progress.observeFailure(chat.id).first())
    }
  }

  @Test
  fun twoChatsSummariseConcurrentlyWithoutDataRace() = runBlocking {
    val enteredA = CompletableDeferred<Unit>()
    val enteredB = CompletableDeferred<Unit>()
    val releaseBoth = CompletableDeferred<Unit>()
    SummaryHarness(
      directory,
      wrapApi = { real ->
        ModelApi { sections, connection ->
          flow {
            val text = sections.joinToString("\n") { it.text }
            when {
              "Chat A line" in text -> enteredA.complete(Unit)
              "Chat B line" in text -> enteredB.complete(Unit)
            }
            releaseBoth.await()
            real.reply(sections, connection).collect { emit(it) }
          }
        }
      },
    ).use { harness ->
      val conn = harness.saveConnection("Working", "normal")
      assertEquals(
        SummarySettingsSave.Saved,
        harness.settings.save(CUJ9_QA_SETTINGS.copy(summaryConnection = ConnectionPick.Chosen(conn))),
      )
      val chatA = harness.library.started(
        harness.library.newChat(harness.library.character()).copy(connectionId = conn),
      )
      val chatB = harness.library.started(
        harness.library.newChat(harness.library.character()).copy(connectionId = conn),
      )
      for (pos in 1L..7L) {
        harness.addMessage(chatA.id, position = pos, role = MessageRole.User, text = "Chat A line $pos")
        harness.addMessage(chatB.id, position = pos, role = MessageRole.User, text = "Chat B line $pos")
      }

      harness.scheduler.onMessageSaved(chatA.id)
      harness.scheduler.onMessageSaved(chatB.id)
      withTimeout(TEST_TIMEOUT) {
        enteredA.await()
        enteredB.await()
      }
      releaseBoth.complete(Unit)
      harness.awaitIdle(chatA.id)
      harness.awaitIdle(chatB.id)

      assertEquals(1, harness.snippets.summary(chatA.id).size)
      assertEquals(1, harness.snippets.summary(chatB.id).size)
      assertNull(harness.progress.observeFailure(chatA.id).first())
      assertNull(harness.progress.observeFailure(chatB.id).first())
      assertTrue(harness.problems.isEmpty())
    }
  }

  @Test
  fun summarisationPromptExpandsMacrosForCutAndRegenerateAfterPersonaSwitch() = runBlocking {
    SummaryHarness(directory).use { harness ->
      val connId = harness.saveConnection("Summariser", "normal")
      val prompt = "SUMPROMPT-MARK Summarise {{char}} and {{user}}. Persona: {{persona}}"
      assertEquals(
        SummarySettingsSave.Saved,
        harness.settings.save(
          SummarySettings(
            verbatimMessages = 2,
            snippetMessages = 1,
            summaryPrompt = prompt,
            summaryConnection = ConnectionPick.Chosen(connId),
          ),
        ),
      )
      val firstPersonaId = assertIs<PersonaSaveResult.Saved>(
        harness.library.personas.repository.create(
          UuidV7IdFactory.newId(),
          PersonaFields(name = "Rowan", description = "A quiet cartographer."),
          folderId = null,
        ),
      ).id
      val secondPersonaId = assertIs<PersonaSaveResult.Saved>(
        harness.library.personas.repository.create(
          UuidV7IdFactory.newId(),
          PersonaFields(name = "Kestrel", description = "A lighthouse keeper."),
          folderId = null,
        ),
      ).id
      val character = harness.library.character(name = "Ada")
      val chat = harness.library.started(
        harness.library.newChat(character).copy(personaId = firstPersonaId, connectionId = connId),
      )
      for (pos in 1L..2L) {
        harness.addMessage(chat.id, pos, if (pos % 2 == 1L) MessageRole.User else MessageRole.Character, "Turn $pos")
      }
      harness.scheduler.onMessageSaved(chat.id)
      harness.awaitIdle(chat.id)

      val cutLogs = harness.library.contextLogs.logs(chat.id).first()
      val cutDetail = requireNotNull(harness.library.contextLogs.log(cutLogs.first().id).first())
      val cutPrompt = cutDetail.sections.first { it.origin == LogOrigin.SummaryPrompt }.text
      assertEquals("SUMPROMPT-MARK Summarise Ada and Rowan. Persona: A quiet cartographer.", cutPrompt)
      assertFalse("{{" in cutPrompt)

      val snippet = harness.snippets.summary(chat.id).single()
      assertEquals(
        ChatChangeResult.Changed,
        harness.library.repository.change(chat.id, ChatSettingChange.Persona(secondPersonaId)),
      )
      harness.scheduler.regenerate(snippet.id)
      harness.awaitIdle(chat.id)

      val regenLogs = harness.library.contextLogs.logs(chat.id).first()
      val regenDetail = requireNotNull(harness.library.contextLogs.log(regenLogs.first().id).first())
      val regenPrompt = regenDetail.sections.first { it.origin == LogOrigin.SummaryPrompt }.text
      assertEquals("SUMPROMPT-MARK Summarise Ada and Kestrel. Persona: A lighthouse keeper.", regenPrompt)
      assertFalse("{{" in regenPrompt)
    }
  }

  @Test
  fun summarisationPromptReadsChatVariablesWithoutPersistingWrites() = runBlocking {
    SummaryHarness(directory).use { harness ->
      val connId = harness.saveConnection("Summariser", "normal")
      assertEquals(
        SummarySettingsSave.Saved,
        harness.settings.save(
          SummarySettings(
            verbatimMessages = 2,
            snippetMessages = 1,
            summaryPrompt = "Mood: {{getvar::mood}}{{setvar::mood::stormy}}",
            summaryConnection = ConnectionPick.Chosen(connId),
          ),
        ),
      )
      val chat = harness.library.started(
        harness.library.newChat(harness.library.character()).copy(connectionId = connId),
      )
      harness.library.assemblyWrites.commit(
        chat.id,
        AssemblyWrites(listOf(VariableChange.Set(VariableScope.Chat, "mood", "calm"))),
      )
      assertEquals("calm", harness.library.variables.inChat(chat.id).chat["mood"])
      for (pos in 1L..2L) {
        harness.addMessage(chat.id, pos, MessageRole.User, "Turn $pos")
      }
      harness.scheduler.onMessageSaved(chat.id)
      harness.awaitIdle(chat.id)

      val log = harness.library.contextLogs.logs(chat.id).first().first()
      val detail = requireNotNull(harness.library.contextLogs.log(log.id).first())
      assertEquals("Mood: calm", detail.sections.first { it.origin == LogOrigin.SummaryPrompt }.text)
      assertEquals("calm", harness.library.variables.inChat(chat.id).chat["mood"])
    }
  }

  @Test
  fun snippetPromotedFromStaleSourcesIsSavedStale() = runBlocking {
    SummaryHarness(directory).use { harness ->
      val connId = harness.saveConnection("Summariser", "normal")
      assertEquals(
        SummarySettingsSave.Saved,
        harness.settings.save(
          SummarySettings(
            verbatimMessages = 2,
            snippetMessages = 1,
            layerSize = 2,
            promoted = 2,
            layers = 2,
            summaryConnection = ConnectionPick.Chosen(connId),
          ),
        ),
      )
      val chat = harness.library.started(
        harness.library.newChat(harness.library.character()).copy(connectionId = connId),
      )
      for (pos in 1L..3L) {
        harness.addMessage(chat.id, pos, MessageRole.User, "Turn $pos")
      }
      harness.scheduler.onMessageSaved(chat.id)
      harness.awaitIdle(chat.id)
      val firstSnippet = harness.snippets.summary(chat.id).single()
      assertEquals(SnippetWriteResult.Saved, harness.snippets.markStale(firstSnippet.id))

      harness.addMessage(chat.id, position = 4L, MessageRole.Character, "Turn 4")
      harness.scheduler.onMessageSaved(chat.id)
      harness.awaitIdle(chat.id)

      val layer1 = harness.snippets.layers(chat.id).first { it.layer == 1 }.snippets.single()
      assertTrue(layer1.stale)
    }
  }
}

private class RecordingKeepAlive : KeepAlive {
  @Volatile
  var shown: Flow<BackgroundNotice?>? = null

  @Volatile
  var losses: KeepAliveLosses? = null

  override suspend fun start(shown: Flow<BackgroundNotice?>, losses: KeepAliveLosses) {
    this.shown = shown
    this.losses = losses
  }

  override fun stop() = Unit

  override fun holdWhileRunning() = TaskHold {}
}

private class SummaryHarness(
  directory: Path,
  wrapApi: (ModelApi) -> ModelApi = { it },
  transform: SummarySourceTransform = SummarySourceTransform.Identity,
  tokenCounter: TokenCounter = LocalTokenCounter(JTokkitTokens(CountCache(capacity = 100))),
) : AutoCloseable {
  val stub = StubHostReplies(directory, delay = 2.seconds)
  val library = ChatLibrary(directory.resolve("library"))
  val problems: MutableList<String> = CopyOnWriteArrayList()
  val keepAlive = RecordingKeepAlive()
  private val log = ProblemLog { message, _ -> problems += message }
  val scope = ApplicationScope { problems += "Escaped: $it" }
  private val tasks = TaskRunner(scope, keepAlive)
  private val connections = library.connections
  private val api = wrapApi(VaultModelApi(connections.vault, GlobalModelSettings(connections.settings), stub.replies))
  private val tokens = tokenCounter
  private val clock = UpdatedAtClock()
  private val librarySettings = LibrarySettings(library.database, clock)
  val settings = SummarySettingsStore(library.database, librarySettings, connections.lookup)
  private val snippetWrites = SnippetWrites(
    library.database,
    library.database.snippetDao(),
    UuidV7IdFactory,
    clock,
    ChatSummaryMessages(library.database.chatDao()),
  )
  private val requestConnections =
    RequestConnections(connections.repository, connections.tokenFactors, connections.vault)
  val windowTokens = WindowTokenCounter(requestConnections, tokens)
  val snippets = SnippetRepository(
    library.database,
    library.database.snippetDao(),
    snippetWrites,
    library.repository,
    settings,
    windowTokens,
  )
  val warnings = SummaryWarnings(library.database, librarySettings, log)
  private val setups =
    SummarySetups(library.repository, settings, requestConnections, GlobalModelSettings(connections.settings))
  private val state = SummaryRunState(warnings)
  val progress = SummaryRunProgress(state, snippets)
  private val runs = ChatSummaryRuns(
    DueSummaries(library.repository, snippets, settings, windowTokens),
    SummaryJobRunner(
      chats = library.repository,
      snippets = snippets,
      writes = snippetWrites,
      setups = setups,
      transcripts = SummaryTranscripts(library.characters.lookup, library.personas.prompts),
      requester = SummaryRequester(
        requests = TextRequests(ReplyCollector(api, connections.tokenFactors, log), tokens, clock),
        contextLogs = library.contextLogs,
        transform = transform,
        macroContexts = ChatMacroContexts(
          library.repository,
          library.characters.lookup,
          library.personas.prompts,
          MacroMoments { MacroMoment(ClockReading(clock.now(), 0), 0L) },
          library.variables,
        ),
        problems = log,
      ),
    ),
    state,
    ChatStepQueue(state),
    tasks,
    log,
  )
  val scheduler = SummaryScheduler(runs, setups, snippets, log)

  suspend fun saveConnection(name: String, mode: String, timeoutSeconds: Int = 5): Uuid {
    val draft = ConnectionDraft(
      fields = ConnectionFields(
        name = name,
        format = ApiFormat.OpenAiChatCompletions,
        baseUrl = stub.host.baseUrl(mode),
        model = "gpt-4o",
        timeoutSeconds = timeoutSeconds,
      ),
      key = KeyInput.Entered(TEST_KEY),
    )
    return connections.created(draft).id
  }

  suspend fun addMessage(chatId: Uuid, position: Long, role: MessageRole, text: String): Uuid {
    val id = UuidV7IdFactory.newId()
    val now = clock.now()
    val dao = library.database.chatDao()
    dao.insert(MessageEntity(id, chatId, position, role, null, shownSwipe = 0, hidden = false, updatedAt = now))
    dao.insert(SwipeEntity(UuidV7IdFactory.newId(), id, 0, text, "", SwipeState.Complete, now, failedLogId = null))
    return id
  }

  suspend fun awaitIdle(chatId: Uuid) {
    withTimeout(TEST_TIMEOUT) {
      progress.observeRunning(chatId).first { !it }
    }
  }

  suspend fun assertNoOverlap(chatId: Uuid) {
    val window = snippets.observeVerbatimWindow(chatId).first()
    val layer0 = snippets.layers(chatId).firstOrNull { it.layer == 0 }?.snippets.orEmpty()
    val coveredPositions = layer0.flatMap { snippet ->
      val range = requireNotNull(snippet.messageRange)
      range.firstPosition..range.lastPosition
    }.toSet()
    val windowPositions = window.messages.map { it.position }.toSet()
    assertTrue((coveredPositions intersect windowPositions).isEmpty())
  }

  override fun close() {
    scope.stopBeforeItsDatabaseCloses()
    library.close()
    stub.close()
  }
}
