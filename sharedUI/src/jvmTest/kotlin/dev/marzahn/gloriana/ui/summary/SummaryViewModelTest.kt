package dev.marzahn.gloriana.ui.summary

import com.sun.net.httpserver.HttpServer
import dev.marzahn.gloriana.logic.characters.CharacterDeletes
import dev.marzahn.gloriana.logic.characters.ChatsOfDeletedCharacter
import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.MessageActions
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.NewChat
import dev.marzahn.gloriana.logic.chat.StartChatResult
import dev.marzahn.gloriana.logic.chat.Swipe
import dev.marzahn.gloriana.logic.chat.SwipeEnd
import dev.marzahn.gloriana.logic.connection.KeyInput
import dev.marzahn.gloriana.logic.generation.ReplyFailure
import dev.marzahn.gloriana.logic.generation.ReplyWriter
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.summary.MessageRange
import dev.marzahn.gloriana.logic.summary.Snippet
import dev.marzahn.gloriana.logic.summary.SnippetRepository
import dev.marzahn.gloriana.logic.summary.StaleCause
import dev.marzahn.gloriana.logic.connection.ConnectionPick
import dev.marzahn.gloriana.logic.summary.SummaryFailure
import dev.marzahn.gloriana.logic.summary.SummaryScheduler
import dev.marzahn.gloriana.logic.summary.SummarySettings
import dev.marzahn.gloriana.logic.summary.SummarySettingsSave
import dev.marzahn.gloriana.logic.summary.SummarySettingsStore
import dev.marzahn.gloriana.logic.testing.HANG_LIMIT
import dev.marzahn.gloriana.ui.chats.UNREACHABLE
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.asksToLeaveRightAfter
import dev.marzahn.gloriana.ui.testing.beforeTheNextState
import dev.marzahn.gloriana.ui.testing.importedCharacter
import dev.marzahn.gloriana.ui.testing.inLibraryWithMainOnItsOwnThread
import dev.marzahn.gloriana.ui.testing.keepShowing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private const val HTTP_OK = 200

@OptIn(ExperimentalCoroutinesApi::class)
class SummaryViewModelTest {
  @BeforeTest
  fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

  @AfterTest
  fun reset() = Dispatchers.resetMain()

  private suspend fun SummaryViewModel.onBeforeTheNextState(vararg intents: SummaryIntent) =
    beforeTheNextState { intents.forEach(::on) }

  private suspend fun SummaryViewModel.shownWhen(holds: (SummaryPage) -> Boolean): SummaryPage =
    withTimeout(HANG_LIMIT) { state.first { it is SummaryUiState.Shown && holds(it.page) } }
      .let { assertIs<SummaryUiState.Shown>(it).page }

  @Test
  fun buildSummaryLayersOrdersDeepestFirstComputesOneBasedRangesAndHiddenCounts() {
    val chatId = UuidV7IdFactory.newId()
    val l0a = UuidV7IdFactory.newId()
    val l0b = UuidV7IdFactory.newId()
    val l0c = UuidV7IdFactory.newId()
    val l1 = UuidV7IdFactory.newId()
    val snippets = listOf(
      Snippet(l0a, chatId, 0, 0, "First", staleCause = null, edited = false, MessageRange(0, 2), l1),
      Snippet(l0b, chatId, 0, 1, "Second", staleCause = null, edited = false, MessageRange(3, 5), l1),
      Snippet(l0c, chatId, 0, 2, "Third", staleCause = StaleCause.Changed, edited = false, MessageRange(6, 7), null),
      Snippet(l1, chatId, 1, 0, "Merged", staleCause = null, edited = true, null, null),
    )
    val messages = (0L..7L).map { pos -> sampleMessage(pos, hidden = pos == 1L || pos == 4L) }

    val layers = buildSummaryLayers(snippets, messages)
    assertEquals(listOf(1, 0), layers.map { it.layer })
    val top1 = layers[0].snippets.single()
    assertEquals(DisplayRange(1, 6), top1.range)
    assertEquals(2, top1.hiddenCount)
    assertEquals(listOf(l0a, l0b), top1.sources.map { it.id })
    assertEquals(DisplayRange(1, 3), top1.sources[0].range)
    assertEquals(1, top1.sources[0].hiddenCount)
    assertEquals(DisplayRange(4, 6), top1.sources[1].range)
    assertEquals(1, top1.sources[1].hiddenCount)

    val top0 = layers[1].snippets.single()
    assertEquals(l0c, top0.id)
    assertEquals(DisplayRange(7, 8), top0.range)
    assertEquals(0, top0.hiddenCount)
  }

  @Test
  fun buildSummaryLayersNumbersRangesByChatOrderAcrossDeletedMessageGaps() {
    val chatId = UuidV7IdFactory.newId()
    val keptId = UuidV7IdFactory.newId()
    val emptiedId = UuidV7IdFactory.newId()
    val snippets = listOf(
      Snippet(keptId, chatId, 0, 0, "Later batch", staleCause = null, edited = false, MessageRange(6, 8), null),
      Snippet(
        emptiedId, chatId, 0, 1, "All deleted",
        staleCause = StaleCause.Changed, edited = false, MessageRange(2, 2), null,
      ),
    )
    val messages = (0L..9L).filter { it != 2L }.map { pos -> sampleMessage(pos) }

    val layer0 = buildSummaryLayers(snippets, messages).single().snippets
    assertEquals(DisplayRange(6, 8), layer0.single { it.id == keptId }.range)
    assertNull(layer0.single { it.id == emptiedId }.range)
  }

  @Test
  fun emptyChatShowsCountdownAndNoSnippets() = LiveLibrary.use { library ->
    runBlocking {
      val (_, chatId) = seedChat(library)
      val vm = library.viewModel<SummaryViewModel>()
      vm.show(chatId)
      val page = vm.shownWhen { true }

      assertFalse(page.hasSnippets)
      assertFalse(page.readOnly)
      assertEquals(1, page.countdown.countedMessages)
      assertEquals(3, page.snippetMessages)
    }
  }

  @Test
  fun savingOrCancellingRightAfterTypingActsOnTheTextAsLastTyped() = inLibraryWithMainOnItsOwnThread { library ->
    LocalSummaryHost().use { host ->
      val (_, chatId) = seedSingleSnippetChat(library, host)
      val vm = library.viewModel<SummaryViewModel>()
      vm.show(chatId)
      val snippet = vm.shownWhen { it.hasSnippets }.layers.single().snippets.single()

      vm.onBeforeTheNextState(SummaryIntent.StartEdit(snippet.id))
      assertEquals(snippet.text, vm.shownWhen { it.edit?.snippetId == snippet.id }.edit?.typed)

      vm.onBeforeTheNextState(SummaryIntent.TypeEdit("   "), SummaryIntent.SaveEdit)
      assertEquals("   ", vm.shownWhen { it.edit?.emptyError == true }.edit?.typed)

      vm.onBeforeTheNextState(SummaryIntent.TypeEdit(snippet.text))
      vm.shownWhen { it.edit?.changed == false }
      vm.onBeforeTheNextState(SummaryIntent.TypeEdit("Unsaved draft"), SummaryIntent.CancelEdit)
      val asked = vm.shownWhen { it.confirm is SummaryConfirm.DiscardEdit }
      assertEquals("Unsaved draft", asked.edit?.typed)
    }
  }

  @Test
  fun leavingRightAfterTheFirstKeystrokeOfASnippetEditAsks() = inLibraryWithMainOnItsOwnThread { library ->
    LocalSummaryHost().use { host ->
      val (_, chatId) = seedSingleSnippetChat(library, host)
      val vm = library.viewModel<SummaryViewModel>()
      keepShowing(vm.state)
      vm.show(chatId)
      val snippet = vm.shownWhen { it.hasSnippets }.layers.single().snippets.single()
      vm.onBeforeTheNextState(SummaryIntent.StartEdit(snippet.id))
      vm.shownWhen { it.edit?.snippetId == snippet.id }

      asksToLeaveRightAfter(vm::losesEditsOnLeave) { vm.on(SummaryIntent.TypeEdit(snippet.text + "s")) }
    }
  }

  @Test
  fun savingASnippetEditMarksItsParentStale() = inLibraryWithMainOnItsOwnThread { library ->
    LocalSummaryHost().use { host ->
      val (_, chatId) = seedTwoLayerChat(library, host)
      val vm = library.viewModel<SummaryViewModel>()
      vm.show(chatId)
      val initial = vm.shownWhen { it.layers.any { layer -> layer.layer == 1 } }
      val parent = initial.layers.first { it.layer == 1 }.snippets.first()
      val l0 = parent.sources.first()
      assertNull(parent.staleCause)

      vm.onBeforeTheNextState(SummaryIntent.StartEdit(l0.id))
      vm.shownWhen { it.edit?.snippetId == l0.id }
      vm.onBeforeTheNextState(SummaryIntent.TypeEdit("Edited source text"), SummaryIntent.SaveEdit)
      val afterSave = vm.shownWhen {
        it.edit == null && it.layers.first { l -> l.layer == 1 }.snippets.first().staleCause != null
      }

      val updatedParent = afterSave.layers.first { it.layer == 1 }.snippets.first()
      assertEquals(parent.id, updatedParent.id)
      assertEquals(StaleCause.Changed, updatedParent.staleCause)
      val source = updatedParent.sources.single { it.id == l0.id }
      assertEquals("Edited source text", source.text)
      assertTrue(source.edited)
    }
  }

  @Test
  fun openEditSurvivesABackgroundCutLanding() = LiveLibrary.use { library ->
    LocalSummaryHost().use { host ->
      runBlocking {
        val (_, chatId) = seedSingleSnippetChat(library, host)
        val vm = library.viewModel<SummaryViewModel>()
        vm.show(chatId)
        val initial = vm.shownWhen { it.hasSnippets }
        val snippetId = initial.layers.single().snippets.single().id

        vm.on(SummaryIntent.StartEdit(snippetId))
        vm.on(SummaryIntent.TypeEdit("Work in progress edit"))
        vm.shownWhen { it.edit?.typed == "Work in progress edit" }

        sendTurns(library, chatId, count = 2)
        val scheduler = library.koin.get<SummaryScheduler>()
        withTimeout(HANG_LIMIT) { scheduler.observeRunning(chatId).first { !it } }
        val afterCut = vm.shownWhen { it.layers.sumOf { l -> l.snippets.size } >= 2 }

        assertEquals(snippetId, afterCut.edit?.snippetId)
        assertEquals("Work in progress edit", afterCut.edit?.typed)
        assertFalse(afterCut.edit?.gone ?: true)
      }
    }
  }

  @Test
  fun openEditKeepsTypedTextWithGoneNoteWhenSnippetIsRecalled() = LiveLibrary.use { library ->
    LocalSummaryHost().use { host ->
      runBlocking {
        val (_, chatId) = seedSingleSnippetChat(library, host)
        val vm = library.viewModel<SummaryViewModel>()
        vm.show(chatId)
        val snippetId = vm.shownWhen { it.hasSnippets }.layers.single().snippets.single().id

        vm.on(SummaryIntent.StartEdit(snippetId))
        vm.on(SummaryIntent.TypeEdit("Draft that must not vanish"))
        vm.shownWhen { it.edit?.typed == "Draft that must not vanish" }

        val firstMsgId = library.koin.get<ChatRepository>().messages(chatId).first().first().id
        library.koin.get<MessageActions>().recall(chatId, firstMsgId)

        val afterRecall = vm.shownWhen { it.edit?.gone == true }
        assertEquals("Draft that must not vanish", afterRecall.edit?.typed)
        assertTrue(afterRecall.edit?.gone == true)

        vm.on(SummaryIntent.SaveEdit)
        val afterBlockedSave = vm.shownWhen { it.edit?.gone == true && !it.edit.saving }
        assertEquals("Draft that must not vanish", afterBlockedSave.edit?.typed)

        vm.on(SummaryIntent.CancelEdit)
        assertNull(vm.shownWhen { it.edit == null }.edit)
      }
    }
  }

  @Test
  fun snippetWriteResultGoneClearsSavingWithoutDroppingTypedEdit() = LiveLibrary.use { library ->
    LocalSummaryHost().use { host ->
      runBlocking {
        val (_, chatId) = seedSingleSnippetChat(library, host)
        val vm = library.viewModel<SummaryViewModel>()
        vm.show(chatId)
        val snippetId = vm.shownWhen { it.hasSnippets }.layers.single().snippets.single().id

        vm.on(SummaryIntent.StartEdit(snippetId))
        vm.on(SummaryIntent.TypeEdit("Edit racing with recall"))
        vm.shownWhen { it.edit?.typed == "Edit racing with recall" }

        val firstMsgId = library.koin.get<ChatRepository>().messages(chatId).first().first().id
        library.koin.get<MessageActions>().recall(chatId, firstMsgId)
        assertEquals(
          dev.marzahn.gloriana.logic.summary.SnippetWriteResult.Gone,
          library.koin.get<SnippetRepository>().updateText(snippetId, "Edit racing with recall"),
        )

        val shown = vm.shownWhen { it.edit?.gone == true && !it.edit.saving }
        assertEquals("Edit racing with recall", shown.edit?.typed)
      }
    }
  }

  @Test
  fun regenerateOnEditedSnippetAsksFirstAndRecordsPerSnippetFailure() = LiveLibrary.use { library ->
    LocalSummaryHost().use { host ->
      runBlocking {
        val (_, chatId) = seedSingleSnippetChat(library, host)
        val snippets = library.koin.get<SnippetRepository>()
        val snippetId = snippets.summary(chatId).single().id
        snippets.updateText(snippetId, "Manual summary")

        val broken = library.created("Unreachable", key = KeyInput.Entered("sk-test"), baseUrl = UNREACHABLE)
        val settings = library.koin.get<SummarySettingsStore>()
        assertEquals(
          SummarySettingsSave.Saved,
          settings.save(settings.current().copy(summaryConnection = ConnectionPick.Chosen(broken.id))),
        )

        val vm = library.viewModel<SummaryViewModel>()
        vm.show(chatId)
        vm.shownWhen { it.layers.singleOrNull()?.snippets?.singleOrNull()?.edited == true }

        vm.on(SummaryIntent.RequestRegenerate(snippetId))
        val confirm = vm.shownWhen { it.confirm is SummaryConfirm.RegenerateEdited }.confirm
        assertIs<SummaryConfirm.RegenerateEdited>(confirm)
        assertEquals(snippetId, confirm.snippetId)

        vm.on(SummaryIntent.ConfirmRegenerate)
        val failed = vm.shownWhen { !it.running && snippetId in it.regenerationFailures }
        val failure = assertIs<SummaryFailure.RequestFailed>(failed.regenerationFailures[snippetId])
        assertIs<ReplyFailure.Host>(failure.why)
        assertNull(failed.chatFailure)
      }
    }
  }

  @Test
  fun deletedCharacterMakesSummaryPageReadOnly() = LiveLibrary.use { library ->
    LocalSummaryHost().use { host ->
      runBlocking {
        val (characterId, chatId) = seedSingleSnippetChat(library, host)
        val snippetId = library.koin.get<SnippetRepository>().summary(chatId).single().id
        library.koin.get<CharacterDeletes>().delete(characterId, ChatsOfDeletedCharacter.Keep)

        val vm = library.viewModel<SummaryViewModel>()
        vm.show(chatId)
        val page = vm.shownWhen { it.readOnly && it.hasSnippets }

        assertTrue(page.readOnly)
        assertNull(page.chatFailure)
        assertNull(page.presetLeftOut)

        vm.on(SummaryIntent.StartEdit(snippetId))
        assertNull(vm.shownWhen { true }.edit)
      }
    }
  }

  private suspend fun seedChat(library: LiveLibrary, connectionId: Uuid? = null): Pair<Uuid, Uuid> {
    val characterId = library.importedCharacter("Aria")
    val chats = library.koin.get<ChatRepository>()
    val defaults = chats.newChatDefaults()
    val start = chats.start(
      NewChat(
        characterId = characterId,
        personaId = checkNotNull(defaults.personaId),
        presetId = checkNotNull(defaults.presetId),
        connectionId = connectionId,
      ),
    )
    return characterId to assertIs<StartChatResult.Started>(start).chatId
  }

  private suspend fun seedSingleSnippetChat(library: LiveLibrary, host: LocalSummaryHost): Pair<Uuid, Uuid> {
    val conn = library.created("LocalStub", key = KeyInput.Entered("sk-test"), baseUrl = host.baseUrl)
    val settings = library.koin.get<SummarySettingsStore>()
    assertEquals(
      SummarySettingsSave.Saved,
      settings.save(
        SummarySettings(
          verbatimMessages = 2,
          snippetMessages = 2,
          layerSize = 3,
          promoted = 2,
          layers = 3,
          summaryConnection = ConnectionPick.Chosen(conn.id),
        ),
      ),
    )
    val (charId, chatId) = seedChat(library, connectionId = conn.id)
    sendTurns(library, chatId, count = 2)
    val scheduler = library.koin.get<SummaryScheduler>()
    val snippets = library.koin.get<SnippetRepository>()
    withTimeout(HANG_LIMIT) { snippets.observeSnippets(chatId).first { it.isNotEmpty() } }
    withTimeout(HANG_LIMIT) { scheduler.observeRunning(chatId).first { !it } }
    return charId to chatId
  }

  private suspend fun seedTwoLayerChat(library: LiveLibrary, host: LocalSummaryHost): Pair<Uuid, Uuid> {
    val conn = library.created("LocalStub", key = KeyInput.Entered("sk-test"), baseUrl = host.baseUrl)
    val settings = library.koin.get<SummarySettingsStore>()
    assertEquals(
      SummarySettingsSave.Saved,
      settings.save(
        SummarySettings(
          verbatimMessages = 2,
          snippetMessages = 1,
          layerSize = 2,
          promoted = 2,
          layers = 2,
          summaryConnection = ConnectionPick.Chosen(conn.id),
        ),
      ),
    )
    val (charId, chatId) = seedChat(library, connectionId = conn.id)
    sendTurns(library, chatId, count = 3)
    val scheduler = library.koin.get<SummaryScheduler>()
    val snippets = library.koin.get<SnippetRepository>()
    withTimeout(HANG_LIMIT) { snippets.observeSnippets(chatId).first { list -> list.any { it.layer == 1 } } }
    withTimeout(HANG_LIMIT) { scheduler.observeRunning(chatId).first { !it } }
    return charId to chatId
  }

  private suspend fun sendTurns(library: LiveLibrary, chatId: Uuid, count: Int) {
    val writer = library.koin.get<ReplyWriter>()
    repeat(count) { turn ->
      writer.send(chatId, "User turn $turn")
      withTimeout(HANG_LIMIT) { writer.replies.first { chatId !in it } }
    }
  }
}

private fun sampleMessage(position: Long, hidden: Boolean = false) = ChatMessage(
  id = UuidV7IdFactory.newId(),
  position = position,
  role = if (position % 2L == 0L) MessageRole.Character else MessageRole.User,
  speakingCharacterId = null,
  hidden = hidden,
  shown = Swipe(UuidV7IdFactory.newId(), 0, "M$position", "", SwipeEnd.Complete),
  swipeCount = 1,
  failedNewSwipe = null,
)

private class LocalSummaryHost : AutoCloseable {
  private val counter = AtomicInteger(0)
  private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
    createContext("/v1/chat/completions") { exchange ->
      val n = counter.incrementAndGet()
      val requestText = exchange.requestBody.readAllBytes().decodeToString()
      val body = if ("\"stream\":true" in requestText) {
        listOf("""data: {"choices":[{"delta":{"content":"Reply $n"}}]}""", "data: [DONE]", "").joinToString("\n\n")
      } else {
        """{"choices":[{"message":{"content":"Summary $n"}}]}"""
      }
      val bytes = body.encodeToByteArray()
      val contentType = if ("\"stream\":true" in requestText) "text/event-stream" else "application/json"
      exchange.responseHeaders.add("Content-Type", contentType)
      exchange.sendResponseHeaders(HTTP_OK, bytes.size.toLong())
      exchange.responseBody.use { it.write(bytes) }
    }
    start()
  }

  val baseUrl: String get() = "http://127.0.0.1:${server.address.port}/v1"

  override fun close() = server.stop(0)
}
