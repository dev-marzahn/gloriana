package dev.marzahn.gloriana.ui.chats

import androidx.lifecycle.SavedStateHandle
import com.sun.net.httpserver.HttpServer
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.ChatWritePoint
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.generation.LiveReply
import dev.marzahn.gloriana.logic.generation.ReplyWriter
import dev.marzahn.gloriana.logic.presets.PresetRepository
import dev.marzahn.gloriana.logic.presets.StoredPreset
import dev.marzahn.gloriana.logic.summary.SummaryFailure
import dev.marzahn.gloriana.logic.summary.SummaryScheduler
import dev.marzahn.gloriana.logic.summary.SummarySettings
import dev.marzahn.gloriana.logic.summary.SummarySettingsStore
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.koin.core.parameter.parametersOf
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val WAIT_MILLIS = 15_000L

@OptIn(ExperimentalCoroutinesApi::class)
class ChatSummaryAndForkViewModelTest {
  @BeforeTest
  fun setMainDispatcher() = Dispatchers.setMain(UnconfinedTestDispatcher())

  @AfterTest
  fun resetMainDispatcher() = Dispatchers.resetMain()

  private fun createViewModel(library: LiveLibrary): ChatViewModel =
    library.koin.get<ChatViewModel> { parametersOf(SavedStateHandle()) }

  private suspend fun ChatViewModel.awaitUi(predicate: (ChatUi) -> Boolean): ChatUi =
    withTimeout(WAIT_MILLIS) { ui.first(predicate) }

  private fun startStubModelServer(status: AtomicInteger = AtomicInteger(200)): HttpServer {
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext("/v1/chat/completions") { exchange ->
      val body = exchange.requestBody.readBytes().decodeToString()
      val code = status.get()
      val response = if (code != 200) {
        """{"error":{"message":"stub failure"}}"""
      } else if ("\"stream\":true" in body) {
        "data: {\"choices\":[{\"delta\":{\"content\":\"Hello back.\"},\"finish_reason\":\"stop\"}]}\n\ndata: [DONE]\n\n"
      } else {
        """{"choices":[{"message":{"role":"assistant","content":"A brief summary."},"finish_reason":"stop"}]}"""
      }
      val bytes = response.encodeToByteArray()
      val contentType = if (code == 200 && "\"stream\":true" in body) "text/event-stream" else "application/json"
      exchange.responseHeaders.add("Content-Type", contentType)
      exchange.sendResponseHeaders(code, bytes.size.toLong())
      exchange.responseBody.use { it.write(bytes) }
    }
    server.start()
    return server
  }

  @Test
  fun forkCreatesNewChatEmitsItsIdAndShowsSnackbar() = LiveLibrary.use { library ->
    runBlocking {
      val id = library.startedChat()
      val chats = library.koin.get<ChatRepository>()
      val messages = library.koin.get<AppMessages>()
      val greeting = chats.messages(id).first().first()
      val vm = createViewModel(library)
      val collector = launch(Dispatchers.Main) { vm.ui.collect {} }
      vm.show(id)
      vm.awaitUi { it.state.page != null }

      val forkedDeferred = async { withTimeout(WAIT_MILLIS) { vm.forked.first() } }
      val snackDeferred = async { withTimeout(WAIT_MILLIS) { messages.messages.first() } }
      vm.on(MessageIntent.Fork(greeting.id))

      val forkedId = forkedDeferred.await()
      val snack = snackDeferred.await()
      assertNotEquals(id, forkedId)
      assertEquals("Ada (fork)", chats.chat(forkedId).first()?.title)
      assertEquals("Forked. Ada is as you left it.", snack.text)

      collector.cancel()
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun forkStorageFullShowsNoteAndRetrySucceedsOnceCleared() = LiveLibrary.use { library ->
    runBlocking {
      val id = library.startedChat()
      val chats = library.koin.get<ChatRepository>()
      val greeting = chats.messages(id).first().first()
      val vm = createViewModel(library)
      val collector = launch(Dispatchers.Main) { vm.ui.collect {} }
      vm.show(id)
      vm.awaitUi { it.state.page != null }

      library.storageFullAt = ChatWritePoint.ForkMessagesWritten
      vm.on(MessageIntent.Fork(greeting.id))
      val failed = vm.awaitUi { it.note is ChatNote.NotDone }
      val note = assertIs<ChatNote.NotDone>(failed.note)
      assertEquals(MessageWrite.Fork(greeting.id), note.write)
      assertTrue(note.storageFull)

      library.storageFullAt = null
      val forkedDeferred = async { withTimeout(WAIT_MILLIS) { vm.forked.first() } }
      vm.on(MessageIntent.RetryWrite)
      assertNotEquals(id, forkedDeferred.await())

      collector.cancel()
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun dividerCountdownAndWarningsUpdateEndToEndAsSnippetsFailAndSucceed() = LiveLibrary.use { library ->
    val status = AtomicInteger(500)
    val server = startStubModelServer(status)
    try {
      runBlocking {
        val baseUrl = "http://127.0.0.1:${server.address.port}/v1"
        library.created("Stub", baseUrl = baseUrl)
        val settings = library.koin.get<SummarySettingsStore>()
        settings.save(SummarySettings(verbatimMessages = 2, snippetMessages = 1))
        val id = library.startedChat()
        val replies = library.koin.get<ReplyWriter>()
        val vm = createViewModel(library)
        val collector = launch(Dispatchers.Main) { vm.ui.collect {} }
        vm.show(id)

        val initial = vm.awaitUi { it.state.page?.summary?.countdown == SummaryCountdownState.Counting(2, null) }
        assertEquals(false, initial.state.page?.summary?.hasDivider)

        status.set(200)
        replies.send(id, "First user message")
        withTimeout(WAIT_MILLIS) { replies.replies.first { it[id] !is LiveReply.Writing } }

        val afterSnippet = vm.awaitUi { it.state.page?.summary?.snippetCount == 1 }
        val summary = checkNotNull(afterSnippet.state.page?.summary)
        assertTrue(summary.hasDivider)
        assertNotNull(summary.lastCoveredPosition)

        status.set(500)
        replies.send(id, "Trigger failing snippet")
        withTimeout(WAIT_MILLIS) { replies.replies.first { it[id] !is LiveReply.Writing } }
        val failedUi = vm.awaitUi {
          val summaryNow = it.state.page?.summary
          summaryNow?.shownFailure != null && !summaryNow.writing
        }
        assertIs<SummaryFailure.Host>(failedUi.state.page?.summary?.shownFailure?.failure)

        vm.on(ChatIntent.DismissSummaryFailure)
        val dismissedUi = vm.awaitUi { it.state.page?.summary?.shownFailure == null }
        assertEquals(SummaryCountdownState.Overdue, dismissedUi.state.page?.summary?.countdown)

        status.set(200)
        vm.on(ChatIntent.TrySummaryNow)
        val recovered = vm.awaitUi { it.state.page?.summary?.snippetCount == 2 }
        assertNull(recovered.state.page?.summary?.shownFailure)

        collector.cancel()
        coroutineContext.cancelChildren()
      }
    } finally {
      server.stop(0)
    }
  }

  @Test
  fun presetLeftOutWarningHidesUntilPresetIsSaved() = LiveLibrary.use { library ->
    val server = startStubModelServer()
    try {
      runBlocking {
        library.created("Stub", baseUrl = "http://127.0.0.1:${server.address.port}/v1")
        val settings = library.koin.get<SummarySettingsStore>()
        settings.save(SummarySettings(verbatimMessages = 2, snippetMessages = 1))
        val id = library.startedChat()
        val chats = library.koin.get<ChatRepository>()
        val presets = library.koin.get<PresetRepository>()
        val replies = library.koin.get<ReplyWriter>()
        val vm = createViewModel(library)
        val collector = launch(Dispatchers.Main) { vm.ui.collect {} }
        vm.show(id)

        replies.send(id, "First message")
        withTimeout(WAIT_MILLIS) { replies.replies.first { it[id] !is LiveReply.Writing } }
        vm.awaitUi { it.state.page?.summary?.snippetCount == 1 }

        replies.send(id, "Second message")
        withTimeout(WAIT_MILLIS) { replies.replies.first { it[id] !is LiveReply.Writing } }
        val warned = vm.awaitUi { it.state.page?.summary?.presetLeftOut != null }
        assertNotNull(warned.state.page?.summary?.presetLeftOut)

        vm.on(ChatIntent.DismissPresetSummaryWarning)
        vm.awaitUi { it.state.page?.summary?.presetLeftOut == null }

        val chat = checkNotNull(chats.chat(id).first())
        val storedPreset = assertIs<StoredPreset.Readable>(presets.preset(chat.presetId).first())
        presets.save(storedPreset.preset.copy(name = "Edited Preset"))
        val returned = vm.awaitUi { it.state.page?.summary?.presetLeftOut?.presetName == "Edited Preset" }
        assertEquals("Edited Preset", returned.state.page?.summary?.presetLeftOut?.presetName)

        collector.cancel()
        coroutineContext.cancelChildren()
      }
    } finally {
      server.stop(0)
    }
  }

  @Test
  fun windowOverTokenLimitWithFewerThanBPlusTwoMessagesIsNotDue() = LiveLibrary.use { library ->
    val server = startStubModelServer()
    try {
      runBlocking {
        library.created("Stub", baseUrl = "http://127.0.0.1:${server.address.port}/v1")
        val settings = library.koin.get<SummarySettingsStore>()
        settings.save(SummarySettings(verbatimMessages = 30, snippetMessages = 3, verbatimTokens = 500))
        val id = library.startedChat()
        val replies = library.koin.get<ReplyWriter>()
        val longText = "word ".repeat(600)
        replies.send(id, longText)
        withTimeout(WAIT_MILLIS) { replies.replies.first { it[id] !is LiveReply.Writing } }

        val vm = createViewModel(library)
        val collector = launch(Dispatchers.Main) { vm.ui.collect {} }
        vm.show(id)
        val shown = vm.awaitUi { it.state.page?.messages?.size == 3 }
        val countdown = checkNotNull(shown.state.page?.summary?.countdown)
        assertIs<SummaryCountdownState.Counting>(countdown)

        collector.cancel()
        coroutineContext.cancelChildren()
      }
    } finally {
      server.stop(0)
    }
  }

  @Test
  fun dismissedFailureReappearsWhenSameFailureOccursWhileNoCollectorRuns() = LiveLibrary.use { library ->
    val status = AtomicInteger(500)
    val server = startStubModelServer(status)
    try {
      runBlocking {
        val connection = library.created("Stub", baseUrl = "http://127.0.0.1:${server.address.port}/v1")
        val settings = library.koin.get<SummarySettingsStore>()
        val id = library.startedChat()
        val replies = library.koin.get<ReplyWriter>()
        val scheduler = library.koin.get<SummaryScheduler>()
        status.set(200)
        replies.send(id, "First")
        withTimeout(WAIT_MILLIS) { replies.replies.first { it[id] !is LiveReply.Writing } }

        library.koin.get<ConnectionRepository>().delete(connection.id)
        settings.save(SummarySettings(verbatimMessages = 2, snippetMessages = 1))
        scheduler.onMessageSaved(id)
        withTimeout(WAIT_MILLIS) { scheduler.observeFailure(id).first { it == SummaryFailure.NoConnection } }

        val pages = library.koin.get<ChatPageSource>()
        val dismissals = library.koin.get<SummaryWarningDismissals>()
        val firstShown = withTimeout(WAIT_MILLIS) {
          pages.of(id).first { it.page?.summary?.shownFailure?.failure == SummaryFailure.NoConnection }
        }
        val firstOccurrence = checkNotNull(firstShown.page?.summary?.shownFailure)
        assertEquals(SummaryFailure.NoConnection, firstOccurrence.failure)

        dismissals.dismissFailure(id, firstOccurrence.id)
        val hidden = withTimeout(WAIT_MILLIS) {
          pages.of(id).first { it.page?.summary?.shownFailure == null }
        }
        assertNull(hidden.page?.summary?.shownFailure)

        scheduler.onMessageSaved(id)
        withTimeout(WAIT_MILLIS) {
          scheduler.observeFailureOccurrence(id).first { it != null && it.id != firstOccurrence.id }
        }

        val reopened = withTimeout(WAIT_MILLIS) {
          pages.of(id).first { it.page != null }
        }
        assertEquals(SummaryFailure.NoConnection, reopened.page?.summary?.shownFailure?.failure)
        coroutineContext.cancelChildren()
      }
    } finally {
      server.stop(0)
    }
  }
}
