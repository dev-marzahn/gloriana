package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.NewChat
import dev.marzahn.gloriana.logic.chat.StartChatResult
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionDeleteResult
import dev.marzahn.gloriana.logic.connection.ConnectionDraft
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.connection.ConnectionSaveResult
import dev.marzahn.gloriana.logic.connection.KeyInput
import dev.marzahn.gloriana.logic.connection.api.FinishReason
import dev.marzahn.gloriana.logic.connection.api.ModelApi
import dev.marzahn.gloriana.logic.connection.api.ModelApiError
import dev.marzahn.gloriana.logic.connection.api.ModelEvent
import dev.marzahn.gloriana.logic.generation.ImpersonationWriter
import dev.marzahn.gloriana.logic.generation.LiveImpersonation
import dev.marzahn.gloriana.logic.generation.LiveReply
import dev.marzahn.gloriana.logic.generation.ReplyFailure
import dev.marzahn.gloriana.logic.generation.ReplyStartResult
import dev.marzahn.gloriana.logic.generation.ReplyWriter
import dev.marzahn.gloriana.logic.summary.SummaryFailure
import dev.marzahn.gloriana.logic.summary.SummaryFailureOccurrence
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.GlorianaApp
import dev.marzahn.gloriana.ui.contextlog.ContextLogRoute
import dev.marzahn.gloriana.ui.contextlog.LogOpenedFrom
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EscapeKey
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.continue_failed_because
import dev.marzahn.gloriana.ui.resources.impersonate_failed_because
import dev.marzahn.gloriana.ui.resources.new_swipe_failed_because
import dev.marzahn.gloriana.ui.resources.open_connection
import dev.marzahn.gloriana.ui.resources.reason_refused
import dev.marzahn.gloriana.ui.resources.reply_failed_because
import dev.marzahn.gloriana.ui.resources.reply_reason_key_rejected
import dev.marzahn.gloriana.ui.resources.reply_step_no_key
import dev.marzahn.gloriana.ui.resources.reply_step_replace_key
import dev.marzahn.gloriana.ui.resources.summary_warning_failed_because
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.hostSayingNothing
import dev.marzahn.gloriana.ui.testing.importedCharacter
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.koin.compose.koinInject
import org.koin.compose.navigation3.koinEntryProvider
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.dsl.module
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 10_000L
private const val INITIAL_CONNECTION = "Home box"
private const val UPDATED_CONNECTION = "Work box"

@OptIn(ExperimentalTestApi::class, KoinExperimentalAPI::class)
@HeavyUi
class FailureWordsAtFailureTimeTest {
  private fun text(resource: StringResource, vararg args: Any) = runBlocking { getString(resource, *args) }

  private fun modelApi(failWith401: AtomicBoolean) = module {
    single<ModelApi> {
      ModelApi { _, _ ->
        flow {
          if (failWith401.get()) {
            emit(ModelEvent.Failed(ModelApiError.KeyRejected(401, hostSayingNothing)))
          } else {
            emit(ModelEvent.TextDelta("Mira nods."))
            emit(ModelEvent.Finish(FinishReason.Completed))
          }
        }
      }
    }
  }

  private fun LiveLibrary.chatOn(connectionId: Uuid): Uuid = runBlocking {
    val chats = koin.get<ChatRepository>()
    val defaults = chats.newChatDefaults()
    val chat = NewChat(
      importedCharacter("Ada"),
      checkNotNull(defaults.personaId),
      checkNotNull(defaults.presetId),
      connectionId,
    )
    assertIs<StartChatResult.Started>(chats.start(chat)).chatId
  }

  private fun LiveLibrary.addKeyAndRename(connection: Connection) = runBlocking {
    val connections = koin.get<ConnectionRepository>()
    val draft = ConnectionDraft(
      fields = connection.fields.copy(name = UPDATED_CONNECTION),
      key = KeyInput.Entered("sk-added-after-failure"),
      headers = emptyList(),
    )
    assertIs<ConnectionSaveResult.Saved>(connections.update(connection.id, draft))
  }

  private fun ComposeUiTest.openChat(library: LiveLibrary, chatId: Uuid): ShellNavigator {
    lateinit var navigator: ShellNavigator
    setContent {
      library.Show {
        navigator = rememberShellNavigator(Destination.Library)
        Box(Modifier.size(400.dp, 800.dp)) {
          GlorianaApp(koinEntryProvider(), escapeKey = EscapeKey(), navigator = navigator, messages = koinInject())
        }
      }
    }
    runOnIdle {
      navigator.select(Destination.Chats)
      navigator.push(ChatRoute(chatId), Destination.Chats)
    }
    return navigator
  }

  private fun ComposeUiTest.waitFor(matcher: SemanticsMatcher) =
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }

  private fun ComposeUiTest.waitUntilGone(matcher: SemanticsMatcher) =
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isEmpty() }

  private fun ComposeUiTest.assertStillNoKeyWords(headlineResource: StringResource) {
    val expectedHeadline = text(headlineResource, text(Res.string.reason_refused, 401))
    val expectedStep = text(Res.string.reply_step_no_key, INITIAL_CONNECTION)
    waitFor(hasText(expectedHeadline, substring = true))
    waitFor(hasText(expectedStep, substring = true))
    val rejectedOriginal = text(Res.string.reply_reason_key_rejected, INITIAL_CONNECTION, 401)
    val rejectedUpdated = text(Res.string.reply_reason_key_rejected, UPDATED_CONNECTION, 401)
    assertEquals(0, onAllNodes(hasText(rejectedOriginal, substring = true)).fetchSemanticsNodes().size)
    assertEquals(0, onAllNodes(hasText(rejectedUpdated, substring = true)).fetchSemanticsNodes().size)
    assertEquals(
      0,
      onAllNodes(hasText(text(Res.string.open_connection, UPDATED_CONNECTION), substring = true))
        .fetchSemanticsNodes()
        .size,
    )
  }

  @Test
  fun aFailedReplyAndItsContextLogKeepNoKeyWordsAfterAKeyIsAdded() = runComposeUiTest {
    val failWith401 = AtomicBoolean(true)
    LiveLibrary.use(extraModule = modelApi(failWith401)) { library ->
      val connection = library.created(INITIAL_CONNECTION, KeyInput.Removed)
      val chatId = library.chatOn(connection.id)
      val replies = library.koin.get<ReplyWriter>()

      val failed = runBlocking {
        assertIs<ReplyStartResult.Started>(replies.send(chatId, "Hello"))
        assertIs<LiveReply.Failed>(replies.replies.first { it[chatId] is LiveReply.Failed }[chatId])
      }
      val logId = assertNotNull(failed.logId)

      library.addKeyAndRename(connection)

      val navigator = openChat(library, chatId)
      assertStillNoKeyWords(Res.string.reply_failed_because)

      runOnIdle { navigator.push(ContextLogRoute(chatId, logId, LogOpenedFrom.Chat), Destination.Chats) }
      assertStillNoKeyWords(Res.string.reply_failed_because)
    }
  }

  @Test
  fun aFailedSwipeKeepsNoKeyWordsAfterAKeyIsAdded() = runComposeUiTest {
    val failWith401 = AtomicBoolean(false)
    LiveLibrary.use(extraModule = modelApi(failWith401)) { library ->
      val connection = library.created(INITIAL_CONNECTION, KeyInput.Removed)
      val chatId = library.chatOn(connection.id)
      val replies = library.koin.get<ReplyWriter>()

      val replyId = runBlocking {
        val started = assertIs<ReplyStartResult.Started>(replies.send(chatId, "Hello"))
        replies.replies.first { it[chatId] == null }
        started.messageId
      }

      failWith401.set(true)
      runBlocking {
        assertIs<ReplyStartResult.Started>(replies.swipe(chatId, replyId))
        assertIs<LiveReply.Failed>(replies.replies.first { it[chatId] is LiveReply.Failed }[chatId])
      }

      library.addKeyAndRename(connection)

      openChat(library, chatId)
      assertStillNoKeyWords(Res.string.new_swipe_failed_because)
    }
  }

  @Test
  fun aFailedContinueKeepsNoKeyWordsAfterAKeyIsAdded() = runComposeUiTest {
    val failWith401 = AtomicBoolean(false)
    LiveLibrary.use(extraModule = modelApi(failWith401)) { library ->
      val connection = library.created(INITIAL_CONNECTION, KeyInput.Removed)
      val chatId = library.chatOn(connection.id)
      val replies = library.koin.get<ReplyWriter>()

      val replyId = runBlocking {
        val started = assertIs<ReplyStartResult.Started>(replies.send(chatId, "Hello"))
        replies.replies.first { it[chatId] == null }
        started.messageId
      }

      failWith401.set(true)
      runBlocking {
        assertIs<ReplyStartResult.Started>(replies.continueMessage(chatId, replyId))
        assertIs<LiveReply.Failed>(replies.replies.first { it[chatId] is LiveReply.Failed }[chatId])
      }

      library.addKeyAndRename(connection)

      openChat(library, chatId)
      assertStillNoKeyWords(Res.string.continue_failed_because)
    }
  }

  @Test
  fun aFailedImpersonateKeepsNoKeyWordsAfterAKeyIsAdded() = runComposeUiTest {
    val failWith401 = AtomicBoolean(true)
    LiveLibrary.use(extraModule = modelApi(failWith401)) { library ->
      val connection = library.created(INITIAL_CONNECTION, KeyInput.Removed)
      val chatId = library.chatOn(connection.id)
      val impersonations = library.koin.get<ImpersonationWriter>()

      openChat(library, chatId)
      waitFor(hasText("Ada", substring = true))

      runBlocking {
        assertEquals(ReplyStartResult.Impersonating, impersonations.impersonate(chatId))
        impersonations.impersonations.first { it[chatId] is LiveImpersonation.Failed || it[chatId] == null }
      }

      library.addKeyAndRename(connection)

      assertStillNoKeyWords(Res.string.impersonate_failed_because)
    }
  }

  @Test
  fun aSnippetFailureNoteKeepsNoKeyWordsWhenTheLiveConnectionGetsAKey() = runComposeUiTest {
    LiveLibrary.use { library ->
      val atFailure = library.created(INITIAL_CONNECTION, KeyInput.Removed)
      library.addKeyAndRename(atFailure)
      val updated = runBlocking {
        checkNotNull(library.koin.get<ConnectionRepository>().connection(atFailure.id).first())
      }

      val page = testChatPage(chat = testChat(connectionId = updated.id)).copy(
        connection = updated,
        summary = ChatSummaryUi(
          snippetCount = 0,
          lastCoveredPosition = null,
          countdown = SummaryCountdownState.Overdue,
          shownFailure = SummaryFailureOccurrence(
            id = 1L,
            failure = SummaryFailure.RequestFailed(
              ReplyFailure.Host(ModelApiError.KeyRejected(401, hostSayingNothing)),
              atFailure,
              Uuid.random(),
            ),
          ),
          presetLeftOut = null,
        ),
      )

      setContent {
        GlorianaTheme(widthClass = WidthClass.Compact) {
          ChatNotes(
            page = page,
            note = null,
            recalled = null,
            improved = false,
            actions = NoteActions(
              onDismiss = {},
              onOpenConnection = {},
              onOpenLog = {},
              onExportAgain = {},
              onRetryDelete = {},
              onMessage = {},
              summary = SummaryNoteActions(
                onDismissFailure = {},
                onTryNow = {},
                onOpenLog = {},
                onOpenSummarySettings = {},
                onDismissPresetWarning = {},
                onOpenPreset = {},
              ),
              onOpenWritingSettings = {},
            ),
          )
        }
      }

      val expected = text(Res.string.summary_warning_failed_because, text(Res.string.reason_refused, 401))
      waitFor(hasText(expected, substring = true))
      val rejectedUpdated = text(Res.string.reply_reason_key_rejected, UPDATED_CONNECTION, 401)
      assertEquals(0, onAllNodes(hasText(rejectedUpdated, substring = true)).fetchSemanticsNodes().size)
    }
  }

  @Test
  fun openConnectionFollowsRenameAndDisappearsWhenTheConnectionIsDeleted() = runComposeUiTest {
    val failWith401 = AtomicBoolean(true)
    LiveLibrary.use(extraModule = modelApi(failWith401)) { library ->
      val connection = library.created(INITIAL_CONNECTION, KeyInput.Entered("sk-rejected"))
      val chatId = library.chatOn(connection.id)
      val replies = library.koin.get<ReplyWriter>()

      runBlocking {
        assertIs<ReplyStartResult.Started>(replies.send(chatId, "Hello"))
        assertIs<LiveReply.Failed>(replies.replies.first { it[chatId] is LiveReply.Failed }[chatId])
      }

      openChat(library, chatId)
      val expectedHeadline = text(
        Res.string.reply_failed_because,
        text(Res.string.reply_reason_key_rejected, INITIAL_CONNECTION, 401),
      )
      val expectedStep = text(Res.string.reply_step_replace_key, INITIAL_CONNECTION)
      val openInitial = hasText(text(Res.string.open_connection, INITIAL_CONNECTION))
      val openUpdated = hasText(text(Res.string.open_connection, UPDATED_CONNECTION))
      waitFor(hasText(expectedHeadline, substring = true))
      waitFor(hasText(expectedStep, substring = true))
      waitFor(openInitial)

      library.addKeyAndRename(connection)
      waitFor(openUpdated)
      waitUntilGone(openInitial)
      waitFor(hasText(expectedHeadline, substring = true))
      waitFor(hasText(expectedStep, substring = true))

      runBlocking {
        assertEquals(
          ConnectionDeleteResult.Deleted,
          library.koin.get<ConnectionRepository>().delete(connection.id),
        )
      }
      waitUntilGone(openUpdated)
      waitUntilGone(openInitial)
      waitFor(hasText(expectedHeadline, substring = true))
      waitFor(hasText(expectedStep, substring = true))
    }
  }
}
