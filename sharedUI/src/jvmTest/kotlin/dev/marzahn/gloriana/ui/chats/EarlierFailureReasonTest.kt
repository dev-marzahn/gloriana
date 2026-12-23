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
import dev.marzahn.gloriana.logic.chat.MessageActions
import dev.marzahn.gloriana.logic.chat.NewChat
import dev.marzahn.gloriana.logic.chat.StartChatResult
import dev.marzahn.gloriana.logic.connection.KeyInput
import dev.marzahn.gloriana.logic.connection.api.FinishReason
import dev.marzahn.gloriana.logic.connection.api.ModelApi
import dev.marzahn.gloriana.logic.connection.api.ModelApiError
import dev.marzahn.gloriana.logic.connection.api.ModelEvent
import dev.marzahn.gloriana.logic.generation.LiveReply
import dev.marzahn.gloriana.logic.generation.ReplyStartResult
import dev.marzahn.gloriana.logic.generation.ReplyWriter
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.GlorianaApp
import dev.marzahn.gloriana.ui.contextlog.ContextLogRoute
import dev.marzahn.gloriana.ui.contextlog.LogOpenedFrom
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EscapeKey
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.host_said
import dev.marzahn.gloriana.ui.resources.new_swipe_failed_because
import dev.marzahn.gloriana.ui.resources.reason_host_error
import dev.marzahn.gloriana.ui.resources.reason_rate_limited
import dev.marzahn.gloriana.ui.resources.reply_failed
import dev.marzahn.gloriana.ui.resources.reply_failed_because
import dev.marzahn.gloriana.ui.resources.reply_step_after_restart
import dev.marzahn.gloriana.ui.resources.reply_step_host_error
import dev.marzahn.gloriana.ui.resources.reply_step_rate_limited
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.hostSaying
import dev.marzahn.gloriana.ui.testing.importedCharacter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.koin.compose.koinInject
import org.koin.compose.navigation3.koinEntryProvider
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.dsl.module
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 10_000L
private const val CONNECTION_NAME = "Home box"

private sealed interface ScriptedReply {
  data class Succeed(val text: String) : ScriptedReply

  data class Fail(val error: ModelApiError) : ScriptedReply
}

@OptIn(ExperimentalTestApi::class, KoinExperimentalAPI::class)
@HeavyUi
class EarlierFailureReasonTest {
  private fun text(resource: StringResource, vararg args: Any) = runBlocking { getString(resource, *args) }

  private fun scriptedModel(vararg replies: ScriptedReply) = module {
    val queue = ConcurrentLinkedQueue(replies.toList())
    single<ModelApi> {
      ModelApi { _, _ ->
        val next = checkNotNull(queue.poll()) { "No scripted reply left" }
        flow {
          when (next) {
            is ScriptedReply.Succeed -> {
              emit(ModelEvent.TextDelta(next.text))
              emit(ModelEvent.Finish(FinishReason.Completed))
            }
            is ScriptedReply.Fail -> emit(ModelEvent.Failed(next.error))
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

  private fun ComposeUiTest.waitFor(matcher: SemanticsMatcher, useUnmergedTree: Boolean = false) =
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher, useUnmergedTree).fetchSemanticsNodes().isNotEmpty() }

  private fun ComposeUiTest.assertNoRestartWords() {
    assertEquals(0, onAllNodes(hasText(text(Res.string.reply_failed))).fetchSemanticsNodes().size)
    assertEquals(
      0,
      onAllNodes(hasText(text(Res.string.reply_step_after_restart, CONNECTION_NAME), substring = true))
        .fetchSemanticsNodes()
        .size,
    )
  }

  @Test
  fun earlierHostErrorKeepsItsReasonAndLogResultAfterALaterReplySucceeds() = runComposeUiTest {
    val firstError = ModelApiError.HostError(500, hostSaying("upstream broke"))
    LiveLibrary.use(
      extraModule = scriptedModel(ScriptedReply.Fail(firstError), ScriptedReply.Succeed("Mira nods.")),
    ) { library ->
      val connection = library.created(CONNECTION_NAME, KeyInput.Entered("sk-test"))
      val chatId = library.chatOn(connection.id)
      val replies = library.koin.get<ReplyWriter>()

      val firstLogId = runBlocking {
        assertIs<ReplyStartResult.Started>(replies.send(chatId, "First"))
        val failed = assertIs<LiveReply.Failed>(replies.replies.first { it[chatId] is LiveReply.Failed }[chatId])
        assertNotNull(failed.logId)
      }

      runBlocking {
        assertIs<ReplyStartResult.Started>(replies.send(chatId, "Second"))
        replies.replies.first { it[chatId] == null }
      }

      val navigator = openChat(library, chatId)
      val hostHeadline = text(Res.string.reply_failed_because, text(Res.string.reason_host_error, 500))
      val hostSaid = text(Res.string.host_said, "upstream broke")
      val hostStep = text(Res.string.reply_step_host_error, CONNECTION_NAME)
      waitFor(hasText("Mira nods.", substring = true), useUnmergedTree = true)
      waitFor(hasText(hostHeadline, substring = true))
      waitFor(hasText(hostSaid, substring = true))
      waitFor(hasText(hostStep, substring = true))
      assertNoRestartWords()

      runOnIdle { navigator.push(ContextLogRoute(chatId, firstLogId, LogOpenedFrom.Chat), Destination.Chats) }
      waitFor(hasText(hostHeadline, substring = true))
      waitFor(hasText(hostSaid, substring = true))
      waitFor(hasText(hostStep, substring = true))
      assertNoRestartWords()
    }
  }

  @Test
  fun twoFailedRepliesEachKeepTheirOwnReasonAndStep() = runComposeUiTest {
    val firstError = ModelApiError.HostError(500, hostSaying("first boom"))
    val secondError = ModelApiError.RateLimited(hostSaying("slow down"), retryAfterSeconds = null)
    LiveLibrary.use(
      extraModule = scriptedModel(ScriptedReply.Fail(firstError), ScriptedReply.Fail(secondError)),
    ) { library ->
      val connection = library.created(CONNECTION_NAME, KeyInput.Entered("sk-test"))
      val chatId = library.chatOn(connection.id)
      val replies = library.koin.get<ReplyWriter>()

      runBlocking {
        assertIs<ReplyStartResult.Started>(replies.send(chatId, "First"))
        assertIs<LiveReply.Failed>(replies.replies.first { it[chatId] is LiveReply.Failed }[chatId])
        val second = assertIs<ReplyStartResult.Started>(replies.send(chatId, "Second"))
        replies.replies.first {
          val live = it[chatId]
          live is LiveReply.Failed && live.messageId == second.messageId
        }
      }

      openChat(library, chatId)
      waitFor(hasText(text(Res.string.reply_failed_because, text(Res.string.reason_host_error, 500)), substring = true))
      waitFor(hasText(text(Res.string.host_said, "first boom"), substring = true))
      waitFor(hasText(text(Res.string.reply_step_host_error, CONNECTION_NAME), substring = true))
      waitFor(hasText(text(Res.string.reply_failed_because, text(Res.string.reason_rate_limited)), substring = true))
      waitFor(hasText(text(Res.string.host_said, "slow down"), substring = true))
      waitFor(hasText(text(Res.string.reply_step_rate_limited), substring = true))
      assertNoRestartWords()
    }
  }

  @Test
  fun failedSwipeAndItsLogKeepTheirReasonAfterALaterSend() = runComposeUiTest {
    val swipeError = ModelApiError.HostError(500, hostSaying("swipe boom"))
    LiveLibrary.use(
      extraModule = scriptedModel(
        ScriptedReply.Succeed("First take."),
        ScriptedReply.Fail(swipeError),
        ScriptedReply.Succeed("Later reply."),
      ),
    ) { library ->
      val connection = library.created(CONNECTION_NAME, KeyInput.Entered("sk-test"))
      val chatId = library.chatOn(connection.id)
      val replies = library.koin.get<ReplyWriter>()
      val actions = library.koin.get<MessageActions>()

      val (firstReplyId, swipeLogId) = runBlocking {
        val started = assertIs<ReplyStartResult.Started>(replies.send(chatId, "First"))
        replies.replies.first { it[chatId] == null }
        assertIs<ReplyStartResult.Started>(replies.swipe(chatId, started.messageId))
        val failed = assertIs<LiveReply.Failed>(replies.replies.first { it[chatId] is LiveReply.Failed }[chatId])
        started.messageId to assertNotNull(failed.logId)
      }

      runBlocking {
        assertIs<ReplyStartResult.Started>(replies.send(chatId, "Second"))
        replies.replies.first { it[chatId] == null }
        actions.showSwipe(firstReplyId, swipeIndex = 1)
      }

      val navigator = openChat(library, chatId)
      val replyHeadline = text(Res.string.reply_failed_because, text(Res.string.reason_host_error, 500))
      val swipeHeadline = text(Res.string.new_swipe_failed_because, text(Res.string.reason_host_error, 500))
      val said = text(Res.string.host_said, "swipe boom")
      val step = text(Res.string.reply_step_host_error, CONNECTION_NAME)
      waitFor(hasText("Later reply.", substring = true), useUnmergedTree = true)
      waitFor(hasText(replyHeadline, substring = true))
      waitFor(hasText(said, substring = true))
      waitFor(hasText(step, substring = true))
      assertNoRestartWords()

      runOnIdle { navigator.push(ContextLogRoute(chatId, swipeLogId, LogOpenedFrom.Chat), Destination.Chats) }
      waitFor(hasText(swipeHeadline, substring = true))
      waitFor(hasText(said, substring = true))
      waitFor(hasText(step, substring = true))
      assertNoRestartWords()
    }
  }
}
