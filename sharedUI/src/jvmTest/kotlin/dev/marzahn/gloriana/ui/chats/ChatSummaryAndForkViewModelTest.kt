package dev.marzahn.gloriana.ui.chats

import androidx.lifecycle.SavedStateHandle
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.ChatWritePoint
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.generation.LiveReply
import dev.marzahn.gloriana.logic.generation.ReplyFailure
import dev.marzahn.gloriana.logic.generation.ReplyWriter
import dev.marzahn.gloriana.logic.presets.PresetEntry
import dev.marzahn.gloriana.logic.presets.PresetRepository
import dev.marzahn.gloriana.logic.presets.PresetSaveResult
import dev.marzahn.gloriana.logic.presets.StoredPreset
import dev.marzahn.gloriana.logic.summary.SummaryFailure
import dev.marzahn.gloriana.logic.summary.SummaryRunProgress
import dev.marzahn.gloriana.logic.summary.SummaryScheduler
import dev.marzahn.gloriana.logic.summary.SummarySettings
import dev.marzahn.gloriana.logic.summary.SummarySettingsStore
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.summary.SummaryIntent
import dev.marzahn.gloriana.ui.summary.SummaryUiState
import dev.marzahn.gloriana.ui.summary.SummaryViewModel
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.StubModelServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.koin.core.parameter.parametersOf
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 15_000L

@OptIn(ExperimentalCoroutinesApi::class)
class ChatSummaryAndForkViewModelTest {
  @BeforeTest
  fun setMainDispatcher() = Dispatchers.setMain(UnconfinedTestDispatcher())

  @AfterTest
  fun resetMainDispatcher() = Dispatchers.resetMain()

  private fun createViewModel(library: LiveLibrary): ChatViewModel =
    library.viewModel<ChatViewModel> { parametersOf(SavedStateHandle()) }

  private suspend fun ChatViewModel.awaitUi(predicate: (ChatUi) -> Boolean): ChatUi =
    withTimeout(WAIT_MILLIS) { ui.first(predicate) }

  private suspend fun ChatViewModel.awaitSummary(predicate: (ChatSummaryUi) -> Boolean): ChatSummaryUi =
    withTimeout(WAIT_MILLIS) { ui.mapNotNull { it.state.page?.summary }.first(predicate) }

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
    StubModelServer.start(status).use { server ->
      runBlocking {
        library.created("Stub", baseUrl = server.baseUrl)
        val settings = library.koin.get<SummarySettingsStore>()
        settings.save(SummarySettings(verbatimMessages = 2, snippetMessages = 1))
        val id = library.startedChat()
        val replies = library.koin.get<ReplyWriter>()
        val vm = createViewModel(library)
        val collector = launch(Dispatchers.Main) { vm.ui.collect {} }
        vm.show(id)

        vm.awaitSummary { it.countdown == SummaryCountdownState.Counting(2, null) && !it.hasDivider }

        status.set(200)
        replies.send(id, "First user message")
        withTimeout(WAIT_MILLIS) { replies.replies.first { it[id] !is LiveReply.Writing } }

        vm.awaitSummary { it.snippetCount == 1 && it.hasDivider }

        status.set(500)
        replies.send(id, "Trigger failing snippet")
        withTimeout(WAIT_MILLIS) { replies.replies.first { it[id] !is LiveReply.Writing } }
        vm.awaitSummary {
          val failure = it.shownFailure?.failure as? SummaryFailure.RequestFailed
          failure?.why is ReplyFailure.Host && it.countdown == SummaryCountdownState.Overdue
        }

        vm.on(ChatIntent.DismissSummaryFailure)
        vm.awaitSummary { it.shownFailure == null && it.countdown == SummaryCountdownState.Overdue }

        settings.save(SummarySettings(verbatimMessages = 2, snippetMessages = 10))
        vm.awaitSummary { it.countdown is SummaryCountdownState.Counting }
        settings.save(SummarySettings(verbatimMessages = 2, snippetMessages = 1))
        vm.awaitSummary { it.countdown == SummaryCountdownState.Overdue }

        status.set(200)
        vm.on(ChatIntent.TrySummaryNow)
        vm.awaitSummary {
          it.snippetCount > 1 && it.shownFailure == null && it.countdown is SummaryCountdownState.Counting
        }

        collector.cancel()
        coroutineContext.cancelChildren()
      }
    }
  }

  @Test
  fun aStoppedChatIsTriedAgainFromItsWarningAndFromTheSummaryPage() = LiveLibrary.use { library ->
    val finish = AtomicReference("length")
    StubModelServer.start(summaryFinish = finish).use { server ->
      runBlocking {
        library.created("Stub", baseUrl = server.baseUrl)
        library.koin.get<SummarySettingsStore>().save(SummarySettings(verbatimMessages = 2, snippetMessages = 1))
        val id = library.startedChat()
        val vm = createViewModel(library)
        val collector = launch(Dispatchers.Main) { vm.ui.collect {} }
        vm.show(id)
        sendAndSettle(library.koin.get<ReplyWriter>(), id, "First user message")
        val stopped = vm.awaitSummary { it.countdown == SummaryCountdownState.Stopped }

        vm.on(ChatIntent.TrySummaryNow)
        vm.awaitSummary {
          it.countdown == SummaryCountdownState.Stopped && it.shownFailure?.id != stopped.shownFailure?.id
        }

        finish.set("stop")
        val summaryPage = library.viewModel<SummaryViewModel>()
        summaryPage.show(id)
        withTimeout(WAIT_MILLIS) { summaryPage.state.first { it is SummaryUiState.Shown } }
        summaryPage.on(SummaryIntent.TryNow)
        vm.awaitSummary { it.snippetCount == 1 && it.shownFailure == null }

        collector.cancel()
        coroutineContext.cancelChildren()
      }
    }
  }

  private suspend fun savePresetWithSummary(library: LiveLibrary, presets: PresetRepository, name: String) =
    assertIs<StoredPreset.Readable>(presets.preset(library.createdPreset(name).id).first()).preset.let { created ->
      val updated = created.copy(
        content = created.content.copy(
          rows = created.content.rows.map { row ->
            if (row is PresetEntry && !row.filledByApp) {
              row.copy(text = "${row.text}\n{{summary}}", enabled = true)
            } else {
              row
            }
          },
        ),
      )
      assertIs<PresetSaveResult.Saved>(presets.save(updated))
      updated
    }

  private suspend fun sendAndSettle(replies: ReplyWriter, id: Uuid, text: String) {
    replies.send(id, text)
    withTimeout(WAIT_MILLIS) { replies.replies.first { it[id] !is LiveReply.Writing } }
  }

  @Test
  fun presetLeftOutWarningHidesOnSwitchOrSaveAndShowsOnlyForSentPreset() = LiveLibrary.use { library ->
    StubModelServer.start().use { server ->
      runBlocking {
        library.created("Stub", baseUrl = server.baseUrl)
        library.koin.get<SummarySettingsStore>().save(SummarySettings(verbatimMessages = 2, snippetMessages = 1))
        val id = library.startedChat()
        val chats = library.koin.get<ChatRepository>()
        val presets = library.koin.get<PresetRepository>()
        val replies = library.koin.get<ReplyWriter>()
        val vm = createViewModel(library)
        val summaryVm = library.viewModel<SummaryViewModel>()
        val collector = launch(Dispatchers.Main) { vm.ui.collect {} }
        vm.show(id)
        summaryVm.show(id)

        sendAndSettle(replies, id, "First message")
        vm.awaitUi { it.state.page?.summary?.snippetCount == 1 }
        sendAndSettle(replies, id, "Second message")
        val warned = vm.awaitUi { it.state.page?.summary?.presetLeftOut != null }
        val firstWarning = assertNotNull(warned.state.page?.summary?.presetLeftOut)
        val summaryWarned = withTimeout(WAIT_MILLIS) {
          summaryVm.state.first { (it as? SummaryUiState.Shown)?.page?.presetLeftOut != null }
        }
        assertEquals(firstWarning.presetName, (summaryWarned as SummaryUiState.Shown).page.presetLeftOut?.presetName)

        val chatPresetId = checkNotNull(chats.chat(id).first()).presetId
        val storedPreset = assertIs<StoredPreset.Readable>(presets.preset(chatPresetId).first())
        val sumPreset = savePresetWithSummary(library, presets, "SumPreset")

        vm.on(ChatIntent.Change(PickerKind.Preset, sumPreset.id))
        vm.awaitUi { it.state.page?.chat?.presetId == sumPreset.id && it.state.page?.summary?.presetLeftOut == null }
        val summaryAfterSwitch = withTimeout(WAIT_MILLIS) {
          summaryVm.state.first { (it as? SummaryUiState.Shown)?.page?.presetLeftOut == null }
        }
        assertNull((summaryAfterSwitch as SummaryUiState.Shown).page.presetLeftOut)

        vm.on(ChatIntent.Change(PickerKind.Preset, storedPreset.preset.id))
        vm.awaitUi {
          it.state.page?.chat?.presetId == storedPreset.preset.id && it.state.page?.summary?.presetLeftOut == null
        }

        sendAndSettle(replies, id, "Third message")
        val rewarned = vm.awaitUi { it.state.page?.summary?.presetLeftOut?.presetId == storedPreset.preset.id }
        assertEquals(storedPreset.preset.name, rewarned.state.page?.summary?.presetLeftOut?.presetName)

        presets.save(storedPreset.preset.copy(name = "Edited Preset"))
        vm.awaitUi { it.state.page?.summary?.presetLeftOut == null }
        presets.save(storedPreset.preset)
        assertNull(vm.awaitUi { it.state.page?.summary?.presetLeftOut == null }.state.page?.summary?.presetLeftOut)

        collector.cancel()
        coroutineContext.cancelChildren()
      }
    }
  }

  @Test
  fun dismissedPresetWarningStaysHiddenUntilPresetIsSavedAndSentAgain() = LiveLibrary.use { library ->
    StubModelServer.start().use { server ->
      runBlocking {
        library.created("Stub", baseUrl = server.baseUrl)
        library.koin.get<SummarySettingsStore>().save(SummarySettings(verbatimMessages = 2, snippetMessages = 1))
        val id = library.startedChat()
        val chats = library.koin.get<ChatRepository>()
        val presets = library.koin.get<PresetRepository>()
        val replies = library.koin.get<ReplyWriter>()
        val vm = createViewModel(library)
        val collector = launch(Dispatchers.Main) { vm.ui.collect {} }
        vm.show(id)

        sendAndSettle(replies, id, "First message")
        vm.awaitUi { it.state.page?.summary?.snippetCount == 1 }
        sendAndSettle(replies, id, "Second message")
        vm.awaitUi { it.state.page?.summary?.presetLeftOut != null }

        vm.on(ChatIntent.DismissPresetSummaryWarning)
        vm.awaitUi { it.state.page?.summary?.presetLeftOut == null }

        sendAndSettle(replies, id, "Still dismissed on same Preset")
        assertNull(vm.awaitUi { it.state.page?.messages?.size == 7 }.state.page?.summary?.presetLeftOut)

        val chatPresetId = checkNotNull(chats.chat(id).first()).presetId
        val storedPreset = assertIs<StoredPreset.Readable>(presets.preset(chatPresetId).first())
        presets.save(storedPreset.preset.copy(name = "Edited Preset"))
        assertNull(vm.awaitUi { it.state.page?.summary?.presetLeftOut == null }.state.page?.summary?.presetLeftOut)

        sendAndSettle(replies, id, "After save")
        val returned = vm.awaitUi { it.state.page?.summary?.presetLeftOut?.presetName == "Edited Preset" }
        assertEquals("Edited Preset", returned.state.page?.summary?.presetLeftOut?.presetName)

        collector.cancel()
        coroutineContext.cancelChildren()
      }
    }
  }

  @Test
  fun windowOverTokenLimitWithFewerThanBPlusTwoMessagesIsNotDue() = LiveLibrary.use { library ->
    StubModelServer.start().use { server ->
      runBlocking {
        library.created("Stub", baseUrl = server.baseUrl)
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
    }
  }

  @Test
  fun dismissedFailureReappearsWhenSameFailureOccursWhileNoCollectorRuns() = LiveLibrary.use { library ->
    val status = AtomicInteger(500)
    StubModelServer.start(status).use { server ->
      runBlocking {
        val connection = library.created("Stub", baseUrl = server.baseUrl)
        val settings = library.koin.get<SummarySettingsStore>()
        val id = library.startedChat()
        val replies = library.koin.get<ReplyWriter>()
        val scheduler = library.koin.get<SummaryScheduler>()
        val runs = library.koin.get<SummaryRunProgress>()
        status.set(200)
        replies.send(id, "First")
        withTimeout(WAIT_MILLIS) { replies.replies.first { it[id] !is LiveReply.Writing } }

        library.koin.get<ConnectionRepository>().delete(connection.id)
        settings.save(SummarySettings(verbatimMessages = 2, snippetMessages = 1))
        scheduler.onMessageSaved(id)
        withTimeout(WAIT_MILLIS) { runs.observeFailure(id).first { it == SummaryFailure.NoConnection } }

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
          runs.observeFailureOccurrence(id).first { it != null && it.id != firstOccurrence.id }
        }

        val reopened = withTimeout(WAIT_MILLIS) {
          pages.of(id).first { it.page != null }
        }
        assertEquals(SummaryFailure.NoConnection, reopened.page?.summary?.shownFailure?.failure)
        coroutineContext.cancelChildren()
      }
    }
  }
}
