package dev.marzahn.gloriana.logic.chat

import dev.marzahn.gloriana.logic.characters.ChatsOfDeletedCharacter
import dev.marzahn.gloriana.logic.chat.file.ChatRowsForTests
import dev.marzahn.gloriana.logic.chat.file.TestSwipe
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes

class ChatListTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun eachChatShowsItsCharacterAndItsLatestShownMessage() = runTest {
    ChatLibrary(directory).use { library ->
      val ada = library.character()
      val chat = library.started(library.newChat(ada))
      val draft = checkNotNull(library.replyRows.startReply(chat.id, "Hi Ada", ada.id))

      val listed = library.repository.chats().first().single()

      assertEquals(chat.id, listed.id)
      assertEquals("Ada", listed.title)
      assertEquals(ada.id, listed.characterId)
      assertEquals(MessageRole.User, listed.latest?.role)
      assertEquals("Hi Ada", listed.latest?.text)

      library.replyRows.settle(draft, ReplyText("Hello", ""), SwipeState.Failed)
      val settled = library.repository.chats().first().single().latest

      assertEquals(MessageRole.Character, settled?.role)
      assertEquals("Hello", settled?.text)
      assertEquals(SwipeState.Failed, settled?.state)
    }
  }

  @Test
  fun aHiddenMessageIsNotTheLatestShown() = runTest {
    ChatLibrary(directory).use { library ->
      val chat = library.started(library.newChat(library.character(firstMessage = "")))
      ChatRowsForTests(library, chat).apply {
        user("Still shown")
        character(TestSwipe("Hidden away"), hidden = true)
      }

      assertEquals("Still shown", library.repository.chats().first().single().latest?.text)
    }
  }

  @Test
  fun chatsComeNewestFirstByTheirLatestMessage() = runTest {
    ChatLibrary(directory).use { library ->
      val ada = library.character()
      library.clock.epochMillis = Clock.System.now().toEpochMilliseconds()
      val older = library.started(library.newChat(ada))
      library.clock.epochMillis += 1.minutes.inWholeMilliseconds
      val newer = library.started(library.newChat(ada))
      assertEquals(listOf(newer.id, older.id), library.repository.chats().first().map { it.id })

      library.clock.epochMillis += 1.minutes.inWholeMilliseconds
      library.replyRows.startReply(older.id, "Back again", ada.id)

      assertEquals(listOf(older.id, newer.id), library.repository.chats().first().map { it.id })
    }
  }

  @Test
  fun aChatWithNoMessageCountsFromWhenItStarted() = runTest {
    ChatLibrary(directory).use { library ->
      val before = Clock.System.now() - 1.minutes
      val chat = library.started(library.newChat(library.character(firstMessage = "")))

      val listed = library.repository.chats().first().single()

      assertNull(listed.latest)
      assertEquals(chat.startedAt, listed.activeAt)
      assertTrue(chat.startedAt > before && chat.startedAt <= Clock.System.now())
    }
  }

  @Test
  fun aKeptChatWhoseCharacterWasDeletedHasNoCharacter() = runTest {
    ChatLibrary(directory).use { library ->
      val ada = library.character()
      library.started(library.newChat(ada))
      library.characters.repository.delete(ada.id, ChatsOfDeletedCharacter.Keep)

      assertNull(library.repository.chats().first().single().characterId)
    }
  }
}
