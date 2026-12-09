package dev.marzahn.gloriana.logic.chat

import dev.marzahn.gloriana.logic.characters.ChatsOfDeletedCharacter
import dev.marzahn.gloriana.logic.chat.file.ChatRowsForTests
import dev.marzahn.gloriana.logic.chat.file.TestSwipe
import dev.marzahn.gloriana.logic.prompt.AssemblyWrites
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
      val draft = checkNotNull(
        library.replyRows.startReply(chat.id, "Hi Ada", ada.id, AssemblyWrites.None, emptyList()),
      )

      val listed = library.repository.chats().first().single()

      assertEquals(chat.id, listed.id)
      assertEquals("Ada", listed.title)
      assertEquals(ada.id, listed.characterId)
      assertEquals(MessageRole.User to "Hi Ada", listed.latestText?.said())
      assertEquals(SwipeState.Complete, listed.latest?.state)

      library.replyRows.settle(draft, ReplyText("Hello", ""), SwipeEnd.Failed(logId = null), AssemblyWrites.None)
      val settled = library.repository.chats().first().single()

      assertEquals(MessageRole.Character to "Hello", settled.latestText?.said())
      assertEquals(SwipeState.Failed, settled.latest?.state)
    }
  }

  @Test
  fun theGreetingIsTheLatestTextOfAChatWithNothingSent() = runTest {
    ChatLibrary(directory).use { library ->
      library.started(library.newChat(library.character(firstMessage = "Welcome in.")))

      assertEquals(
        MessageRole.Character to "Welcome in.",
        library.repository.chats().first().single().latestText?.said(),
      )
    }
  }

  @Test
  fun aReplyWithNoTextLeavesTheLatestTextOnTheMessageBefore() = runTest {
    ChatLibrary(directory).use { library ->
      val chat = library.started(library.newChat(library.character(firstMessage = "")))
      ChatRowsForTests(library, chat).apply {
        user("Are you there?")
        character(TestSwipe(" \n\t", state = SwipeState.Failed))
      }

      val listed = library.repository.chats().first().single()

      assertEquals(MessageRole.User to "Are you there?", listed.latestText?.said())
      assertEquals(SwipeState.Failed, listed.latest?.state)
    }
  }

  @Test
  fun aReplyBeingWrittenLeavesTheLatestTextOnTheMessageBefore() = runTest {
    ChatLibrary(directory).use { library ->
      val chat = library.started(library.newChat(library.character(firstMessage = "")))
      ChatRowsForTests(library, chat).apply {
        user("Tell me a story")
        replyBeingWritten("Once upon")
      }

      assertEquals(
        MessageRole.User to "Tell me a story",
        library.repository.chats().first().single().latestText?.said(),
      )
    }
  }

  @Test
  fun aRetryBeingWrittenLeavesTheLatestTextOnTheMessageBefore() = runTest {
    ChatLibrary(directory).use { library ->
      val chat = library.started(library.newChat(library.character(firstMessage = "")))
      ChatRowsForTests(library, chat).apply {
        user("Tell me a story")
        character(TestSwipe("Once upon", state = SwipeState.Unfinished))
      }
      checkNotNull(library.replyRows.startRetry(chat.id, chat.characterIds.single()))

      val listed = library.repository.chats().first().single()

      assertEquals(MessageRole.User to "Tell me a story", listed.latestText?.said())
      assertEquals(SwipeState.Unfinished, listed.latest?.state)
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

      assertEquals("Still shown", library.repository.chats().first().single().latestText?.text)
    }
  }

  @Test
  fun theTextBeforeAMessageSkipsHiddenEmptyAndRunningMessages() = runTest {
    ChatLibrary(directory).use { library ->
      val chat = library.started(library.newChat(library.character(firstMessage = "")))
      ChatRowsForTests(library, chat).apply {
        user("First words")
        character(TestSwipe("Hidden away"), hidden = true)
        character(TestSwipe(" \n", state = SwipeState.Failed))
        user("* *")
        replyBeingWritten("Once upon")
      }
      val latest = checkNotNull(library.repository.chats().first().single().latestText)

      val before = library.repository.textBefore(chat.id, latest.position)

      assertEquals(MessageRole.User to "* *", latest.said())
      assertEquals(MessageRole.User to "First words", before?.said())
      assertNull(library.repository.textBefore(chat.id, checkNotNull(before).position))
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
      library.replyRows.startReply(older.id, "Back again", ada.id, AssemblyWrites.None, emptyList())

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
      assertNull(listed.latestText)
      assertEquals(chat.startedAt, listed.activeAt)
      assertTrue(chat.startedAt > before && chat.startedAt <= Clock.System.now())
    }
  }

  @Test
  fun aKeptChatWhoseCharacterWasDeletedHasNoCharacter() = runTest {
    ChatLibrary(directory).use { library ->
      val ada = library.character()
      library.started(library.newChat(ada))
      library.characters.deletes.delete(ada.id, ChatsOfDeletedCharacter.Keep)

      assertNull(library.repository.chats().first().single().characterId)
    }
  }

  private fun LatestText.said() = role to text
}
