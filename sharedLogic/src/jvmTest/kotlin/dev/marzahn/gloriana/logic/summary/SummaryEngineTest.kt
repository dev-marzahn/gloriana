package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.characters.CharacterLookup
import dev.marzahn.gloriana.logic.chat.ChatLibrary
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
import dev.marzahn.gloriana.logic.connection.api.ModelApi
import dev.marzahn.gloriana.logic.connection.api.StubHostReplies
import dev.marzahn.gloriana.logic.connection.api.VaultModelApi
import dev.marzahn.gloriana.logic.contextlog.LogOrigin
import dev.marzahn.gloriana.logic.contextlog.RequestFailure
import dev.marzahn.gloriana.logic.contextlog.RequestKind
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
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
import kotlin.time.Duration.Companion.milliseconds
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
        harness.settings.save(CUJ9_QA_SETTINGS.copy(summaryConnection = SummaryConnection.Chosen(summaryConn))),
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
        harness.settings.save(CUJ9_QA_SETTINGS.copy(summaryConnection = SummaryConnection.Chosen(failingConn))),
      )
      val chat = harness.library.started(
        harness.library.newChat(harness.library.character()).copy(connectionId = workingConn),
      )
      for (pos in 1L..7L) {
        harness.addMessage(chat.id, position = pos, role = MessageRole.User, text = "Line $pos")
      }

      harness.scheduler.onMessageSaved(chat.id)
      harness.awaitIdle(chat.id)

      val failure = harness.scheduler.observeFailure(chat.id).first()
      assertIs<SummaryFailure.Host>(failure)
      assertTrue(harness.snippets.layers(chat.id).isEmpty())
      assertEquals(8, harness.snippets.observeVerbatimWindow(chat.id).first().countedSize)

      val failedLog = harness.library.contextLogs.logs(chat.id).first().first()
      assertEquals(RequestKind.Summarisation, failedLog.kind)
      assertEquals(RequestFailure.HostError, failedLog.failure)

      harness.addMessage(chat.id, position = 8L, role = MessageRole.Character, text = "Line 8")
      assertEquals(9, harness.snippets.observeVerbatimWindow(chat.id).first().countedSize)

      assertEquals(
        SummarySettingsSave.Saved,
        harness.settings.save(CUJ9_QA_SETTINGS.copy(summaryConnection = SummaryConnection.Chosen(workingConn))),
      )
      harness.scheduler.onMessageSaved(chat.id)
      harness.awaitIdle(chat.id)

      assertNull(harness.scheduler.observeFailure(chat.id).first())
      assertEquals(1, harness.snippets.summary(chat.id).size)
      assertEquals(7, harness.snippets.observeVerbatimWindow(chat.id).first().countedSize)
    }
  }

  @Test
  fun killMidJobAgainstStubHostLeavesNoPartialSnippetAndPersistsWarning() = runBlocking {
    val chatId: Uuid
    SummaryHarness(directory).use { harness ->
      val conn = harness.saveConnection("Delayed", "delay", timeoutSeconds = 10)
      assertEquals(
        SummarySettingsSave.Saved,
        harness.settings.save(CUJ9_QA_SETTINGS.copy(summaryConnection = SummaryConnection.Chosen(conn))),
      )
      val chat = harness.library.started(
        harness.library.newChat(harness.library.character()).copy(connectionId = conn),
      )
      chatId = chat.id
      for (pos in 1L..7L) {
        harness.addMessage(chat.id, position = pos, role = MessageRole.User, text = "Line $pos")
      }

      harness.scheduler.onMessageSaved(chat.id)
      withTimeout(TEST_TIMEOUT) {
        while ("/delay/v1/chat/completions" !in harness.stub.host.recorded()) {
          delay(20.milliseconds)
        }
      }
      harness.scope.stopBeforeItsDatabaseCloses()

      assertTrue(harness.snippets.layers(chat.id).isEmpty())
      assertEquals(8, harness.snippets.observeVerbatimWindow(chat.id).first().countedSize)
      assertEquals(SummaryFailure.Interrupted, harness.scheduler.observeFailure(chat.id).first())
    }

    SummaryHarness(directory).use { reopened ->
      assertTrue(reopened.snippets.layers(chatId).isEmpty())
      assertEquals(8, reopened.snippets.observeVerbatimWindow(chatId).first().countedSize)
      assertEquals(SummaryFailure.Interrupted, reopened.scheduler.observeFailure(chatId).first())
    }
  }

  @Test
  fun currentChatSendsThroughChatConnectionAndWarnsWhenChatHasNone() = runBlocking {
    SummaryHarness(directory).use { harness ->
      val chatConn = harness.saveConnection("ChatOwn", "normal")
      assertEquals(
        SummarySettingsSave.Saved,
        harness.settings.save(CUJ9_QA_SETTINGS.copy(summaryConnection = SummaryConnection.CurrentChat)),
      )

      val noConnChat = harness.library.started(
        harness.library.newChat(harness.library.character()).copy(connectionId = null),
      )
      for (pos in 1L..7L) {
        harness.addMessage(noConnChat.id, position = pos, role = MessageRole.User, text = "Line $pos")
      }
      harness.scheduler.onMessageSaved(noConnChat.id)
      harness.awaitIdle(noConnChat.id)
      assertEquals(SummaryFailure.NoConnection, harness.scheduler.observeFailure(noConnChat.id).first())
      assertTrue(harness.snippets.layers(noConnChat.id).isEmpty())

      val withConnChat = harness.library.started(
        harness.library.newChat(harness.library.character()).copy(connectionId = chatConn),
      )
      for (pos in 1L..7L) {
        harness.addMessage(withConnChat.id, position = pos, role = MessageRole.User, text = "Line $pos")
      }
      harness.scheduler.onMessageSaved(withConnChat.id)
      harness.awaitIdle(withConnChat.id)
      assertNull(harness.scheduler.observeFailure(withConnChat.id).first())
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
      transform = SummarySourceTransform { text, _ -> "[transformed]\n$text" },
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
    val notices = CopyOnWriteArrayList<BackgroundNotice?>()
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
      val collector = launch { harness.keepAlive.shown?.collect { notices += it } }
      withTimeout(TEST_TIMEOUT) {
        while (BackgroundNotice.OneSummary(chat.id) !in notices) {
          delay(10.milliseconds)
        }
      }
      proceed.complete(Unit)
      harness.awaitIdle(chat.id)
      collector.cancel()
      assertTrue(BackgroundNotice.OneSummary(chat.id) in notices)
    }
  }
}

private class RecordingKeepAlive : KeepAlive {
  @Volatile
  var shown: Flow<BackgroundNotice?>? = null

  override suspend fun start(shown: Flow<BackgroundNotice?>, losses: KeepAliveLosses) {
    this.shown = shown
  }

  override fun stop() = Unit

  override fun holdWhileRunning() = TaskHold {}
}

private class SummaryHarness(
  directory: Path,
  wrapApi: (ModelApi) -> ModelApi = { it },
  transform: SummarySourceTransform = SummarySourceTransform.Identity,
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
  private val tokens = LocalTokenCounter(JTokkitTokens(CountCache(capacity = 100)))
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
  val snippets = SnippetRepository(
    library.database,
    library.database.snippetDao(),
    snippetWrites,
    library.repository,
    settings,
  )
  val scheduler = SummaryScheduler(
    SummaryJobRunner(
      chats = library.repository,
      snippets = snippets,
      writes = snippetWrites,
      settings = settings,
      requester = SummaryRequester(
        characters = CharacterLookup(library.database.characterDao()),
        personas = library.personas.prompts,
        connections = connections.repository,
        tokenFactors = connections.tokenFactors,
        api = api,
        tokens = tokens,
        contextLogs = library.contextLogs,
        transform = transform,
        problems = log,
        clock = clock,
      ),
    ),
    snippets,
    SummaryWarnings(librarySettings, log),
    tasks,
    log,
  )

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
      scheduler.observeRunning(chatId).first { !it }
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
