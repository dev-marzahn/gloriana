package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.NewChat
import dev.marzahn.gloriana.logic.chat.StartChatResult
import dev.marzahn.gloriana.logic.generation.LiveReply
import dev.marzahn.gloriana.logic.generation.ReplyWriter
import dev.marzahn.gloriana.logic.tasks.TaskNotice
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.importedCharacter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 10_000L

private val writing = flowOf(TaskNotice("Writing a reply", "", progress = null))

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModelTest {
  @BeforeTest
  fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

  @AfterTest
  fun reset() = Dispatchers.resetMain()

  private suspend fun LiveLibrary.startedChat(): Uuid {
    created("Local", baseUrl = "http://127.0.0.1:9/v1")
    val chats = koin.get<ChatRepository>()
    val defaults = chats.newChatDefaults()
    val chat = NewChat(
      importedCharacter("Ada"),
      checkNotNull(defaults.personaId),
      checkNotNull(defaults.presetId),
      defaults.connectionId,
    )
    return assertIs<StartChatResult.Started>(chats.start(chat)).chatId
  }

  private suspend fun CoroutineScope.shownChat(library: LiveLibrary, id: Uuid): ChatViewModel {
    val chat = library.koin.get<ChatViewModel>()
    launch(Dispatchers.Main) { chat.ui.collect {} }
    chat.show(id)
    chat.awaitUi { it.state.page != null }
    return chat
  }

  private suspend fun ChatViewModel.awaitUi(until: (ChatUi) -> Boolean): ChatUi =
    withTimeout(WAIT_MILLIS) { ui.first(until) }

  @Test
  fun aDeleteRefusedWhileAReplyIsStartingShowsTheNotDeletedNoteOnConfirmAndOnRetry() = LiveLibrary.use { library ->
    runBlocking {
      val id = library.startedChat()
      val chat = shownChat(library, id)
      val replies = library.koin.get<ReplyWriter>()
      library.writes.hold()
      val sending = async(Dispatchers.IO) { replies.send(id, "Hi", writing) }
      try {
        library.writes.awaitCaught()

        chat.on(ChatIntent.AskToDelete)
        chat.on(ChatIntent.ConfirmDelete)
        assertEquals(null, chat.awaitUi { it.note == ChatNote.NotDeleted }.ask)

        chat.on(ChatIntent.RetryDelete)
        assertEquals(ChatNote.NotDeleted, chat.ui.value.note)
      } finally {
        library.writes.release()
        sending.await()
        withTimeout(WAIT_MILLIS) { replies.replies.first { it[id] != null && it[id] !is LiveReply.Writing } }
        coroutineContext.cancelChildren()
      }
    }
  }
}
