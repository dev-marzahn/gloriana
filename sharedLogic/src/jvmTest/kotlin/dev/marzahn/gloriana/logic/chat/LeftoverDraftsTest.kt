package dev.marzahn.gloriana.logic.chat

import dev.marzahn.gloriana.logic.chat.storage.MessageEntity
import dev.marzahn.gloriana.logic.chat.storage.MessagesEntityType
import dev.marzahn.gloriana.logic.chat.storage.SwipeDraftEntity
import dev.marzahn.gloriana.logic.chat.storage.SwipeEntity
import dev.marzahn.gloriana.logic.storage.EntityType
import dev.marzahn.gloriana.logic.storage.RowKey
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.storage.createdAt
import dev.marzahn.gloriana.logic.storage.idCreatedAt
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

class LeftoverDraftsTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun aDraftWithTextIsKeptAsAnUnfinishedSwipeAfterTheLastAndShown() = runTest {
    ChatLibrary(directory).use { library ->
      val chat = library.started(library.newChat(library.character()))
      val greeting = library.messages(chat.id).single()
      library.draft(greeting.id, text = "Half a reply", reasoning = "thinking")

      assertTrue(library.leftoverDrafts.keepAsUnfinished())

      val shown = library.messages(chat.id).single().shown
      assertEquals(Swipe(shown.id, 1, "Half a reply", "thinking", SwipeEnd.Unfinished), shown)
      assertEquals(emptyList(), library.tombstones())
      assertEquals(emptyList(), library.database.swipeDraftDao().all())
    }
  }

  @Test
  fun aDraftKeptAtALaterStartIsDatedWhenItsReplyBegan() = runTest {
    ChatLibrary(directory).use { library ->
      val chat = library.started(library.newChat(library.character()))
      val greeting = library.messages(chat.id).single()
      val began = Instant.parse("2026-11-28T13:57:00.431Z")
      library.draft(greeting.id, text = "Half a reply", id = idCreatedAt(began))

      assertTrue(library.leftoverDrafts.keepAsUnfinished())

      val kept = library.database.chatDao().messagesWithSwipes(chat.id).single().swipes.single { it.swipeIndex == 1 }
      assertEquals(began, createdAt(kept.id))
    }
  }

  @Test
  fun anEmptyDraftOnARetryKeepsShowingTheSwipeShownBeforeIt() = runTest {
    ChatLibrary(directory).use { library ->
      val chat = library.started(library.newChat(library.character()))
      val greeting = library.messages(chat.id).single()
      library.swipes(greeting.id, 1, 2)
      library.draft(greeting.id)

      assertTrue(library.leftoverDrafts.keepAsUnfinished())

      assertEquals(greeting.copy(swipeCount = 3), library.messages(chat.id).single())
    }
  }

  @Test
  fun aDraftWithTextOnARetryFromAnEarlierSwipeGoesAfterTheLastSwipe() = runTest {
    ChatLibrary(directory).use { library ->
      val chat = library.started(library.newChat(library.character()))
      val greeting = library.messages(chat.id).single()
      library.swipes(greeting.id, 1, 2)
      library.draft(greeting.id, text = "Another take")

      assertTrue(library.leftoverDrafts.keepAsUnfinished())

      val shown = library.messages(chat.id).single().shown
      assertEquals(Swipe(shown.id, 3, "Another take", "", SwipeEnd.Unfinished), shown)
    }
  }

  @Test
  fun aContinueDraftGrowsTheSwipeItContinuedAndLeavesItUnfinished() = runTest {
    ChatLibrary(directory).use { library ->
      val chat = library.started(library.newChat(library.character(firstMessage = "Hello.")))
      val greeting = library.messages(chat.id).single()
      library.swipes(greeting.id, 1)
      library.draft(greeting.id, text = " And more.", continuesSwipe = 0)

      assertTrue(library.leftoverDrafts.keepAsUnfinished())

      assertEquals(
        Swipe(greeting.shown.id, 0, "Hello. And more.", "", SwipeEnd.Unfinished),
        library.messages(chat.id).single().shown,
      )
      assertEquals(1, library.database.swipeDraftDao().lastSwipeIndex(greeting.id))
      assertEquals(emptyList(), library.database.swipeDraftDao().all())
    }
  }

  @Test
  fun aContinueDraftWithOnlyReasoningLeavesTheSwipeTextAsItWas() = runTest {
    ChatLibrary(directory).use { library ->
      val chat = library.started(library.newChat(library.character(firstMessage = "Hello.")))
      val greeting = library.messages(chat.id).single()
      library.draft(greeting.id, reasoning = "thinking", continuesSwipe = 0)

      assertTrue(library.leftoverDrafts.keepAsUnfinished())

      assertEquals(
        Swipe(greeting.shown.id, 0, "Hello.", "thinking", SwipeEnd.Unfinished),
        library.messages(chat.id).single().shown,
      )
    }
  }

  @Test
  fun anEmptyDraftOnAReplyWithNoSwipesLeavesNoReply() = runTest {
    ChatLibrary(directory).use { library ->
      val chat = library.started(library.newChat(library.character(firstMessage = "")))
      val reply = library.reply(chat)
      library.draft(reply)

      assertTrue(library.leftoverDrafts.keepAsUnfinished())

      assertNull(library.database.swipeDraftDao().message(reply))
      assertEquals(listOf(MessagesEntityType to RowKey.Row(reply)), library.tombstones())
    }
  }

  @Test
  fun aDraftThatCannotBeKeptIsLoggedAndLeftWhileTheOthersAreKept() = runTest {
    ChatLibrary(directory).use { library ->
      val ada = library.character()
      val greeting = library.messages(library.started(library.newChat(ada)).id).single()
      val failing = library.draft(greeting.id, text = "Half a reply")
      val reply = library.reply(library.started(library.newChat(library.character(name = "Bo", firstMessage = ""))))
      library.draft(reply)
      library.faults.failing = ChatWritePoint.DraftSwipeWritten

      assertFalse(library.leftoverDrafts.keepAsUnfinished())

      assertEquals(listOf(failing), library.database.swipeDraftDao().all().map { it.id })
      assertNull(library.database.swipeDraftDao().message(reply))
      assertEquals(1, library.problems.size)
    }
  }

  private suspend fun ChatLibrary.draft(
    messageId: Uuid,
    text: String = "",
    reasoning: String = "",
    id: Uuid = UuidV7IdFactory.newId(),
    continuesSwipe: Int? = null,
  ): Uuid {
    database.swipeDraftDao().upsert(SwipeDraftEntity(id, messageId, text, reasoning, updatedAt = 1, continuesSwipe))
    return id
  }

  private suspend fun ChatLibrary.swipes(messageId: Uuid, vararg indexes: Int) = indexes.forEach { index ->
    database.chatDao().insert(
      SwipeEntity(Uuid.random(), messageId, index, "Take $index", "", SwipeState.Complete, 1, failedLogId = null),
    )
  }

  private suspend fun ChatLibrary.reply(chat: Chat) = Uuid.random().also { id ->
    database.chatDao().insert(
      MessageEntity(id, chat.id, 0, MessageRole.Character, chat.characterIds.single(), false, 0, updatedAt = 1),
    )
  }

  private suspend fun ChatLibrary.tombstones() =
    database.tombstoneDao().all().map { EntityType(it.entityType) to it.rowKey }
}
