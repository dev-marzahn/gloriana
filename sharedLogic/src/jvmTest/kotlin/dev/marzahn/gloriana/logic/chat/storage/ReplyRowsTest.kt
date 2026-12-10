package dev.marzahn.gloriana.logic.chat.storage

import dev.marzahn.gloriana.logic.chat.ChatLibrary
import dev.marzahn.gloriana.logic.chat.GREETING_POSITION
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.ReplyText
import dev.marzahn.gloriana.logic.chat.SwipeEnd
import dev.marzahn.gloriana.logic.chat.SwipeState
import dev.marzahn.gloriana.logic.prompt.AssemblyWrites
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class ReplyRowsTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun aReplyIsNeverWrittenWhereOnlyTheGreetingGoes() = runTest {
    ChatLibrary(directory).use { library ->
      val ada = library.character(firstMessage = "")
      val chat = library.started(library.newChat(ada))
      val draft = checkNotNull(
        library.replyRows.startReply(chat.id, "Hi Ada", ada.id, AssemblyWrites.None, emptyList()),
      )
      library.replyRows.settle(draft, ReplyText("Hello", ""), SwipeEnd.Complete, AssemblyWrites.None)

      val messages = library.messages(chat.id)

      assertEquals(
        listOf(MessageRole.User to GREETING_POSITION, MessageRole.Character to GREETING_POSITION + 1),
        messages.map { it.role to it.position },
      )
      assertFalse(messages.any { it.isGreeting })
    }
  }
}
