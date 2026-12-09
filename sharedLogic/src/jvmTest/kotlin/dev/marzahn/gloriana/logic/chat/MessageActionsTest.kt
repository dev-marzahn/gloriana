package dev.marzahn.gloriana.logic.chat

import dev.marzahn.gloriana.logic.chat.storage.MessageWithSwipes
import dev.marzahn.gloriana.logic.chat.storage.MessagesEntityType
import dev.marzahn.gloriana.logic.chat.storage.SwipesEntityType
import dev.marzahn.gloriana.logic.prompt.AssemblyWrites
import dev.marzahn.gloriana.logic.storage.RowKey
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.io.IOException
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.uuid.Uuid

class MessageActionsTest {
  @TempDir
  lateinit var directory: Path

  private fun story(test: suspend StoryChat.() -> Unit) = runTest {
    ChatLibrary(directory).use { library -> StoryChat.started(library).test() }
  }

  @Test
  fun editingACharacterMessageChangesOnlyItsShownSwipe() = story {
    replied("First reply")
    retried("Second reply")

    assertEquals(MessageActionResult.Done, actions.editMessage(message(2), "Edited reply"))

    assertEquals(listOf("First reply", "Edited reply"), swipeTexts(2))
    assertEquals(1, rows()[2].message.shownSwipe)
  }

  @Test
  fun editingAUserMessageChangesItsText() = story {
    replied("Reply")

    assertEquals(MessageActionResult.Done, actions.editMessage(message(1), "Edited question"))

    assertEquals(listOf("Edited question"), swipeTexts(1))
  }

  @Test
  fun editingAMessageThatIsGoneSaysSo() = story {
    assertEquals(MessageActionResult.Gone, actions.editMessage(Uuid.random(), "Text"))
  }

  @Test
  fun showingAnOlderMessagesSwipeLeavesTheLaterMessagesAsTheyAre() = story {
    replied("First reply")
    retried("Second reply")
    replied("Later reply")
    val later = rows().drop(3)

    assertEquals(MessageActionResult.Done, actions.showSwipe(message(2), 0))

    assertEquals(0, rows()[2].message.shownSwipe)
    assertEquals("First reply", library.messages(chatId)[2].shown.text)
    assertEquals(later, rows().drop(3))
  }

  @Test
  fun eachShownMessageCountsItsSwipes() = story {
    replied("First reply")
    retried("Second reply")

    assertEquals(listOf(1, 1, 2), library.messages(chatId).map { it.swipeCount })
  }

  @Test
  fun showingASwipeTheMessageDoesNotHaveSaysGoneAndChangesNothing() = story {
    replied("Reply")
    val before = rows()

    assertEquals(MessageActionResult.Gone, actions.showSwipe(message(2), 1))
    assertEquals(MessageActionResult.Gone, actions.showSwipe(Uuid.random(), 0))

    assertEquals(before, rows())
  }

  @Test
  fun hidingASelectionHidesEachOfItAndUnhidingShowsEachAgain() = story {
    replied("Reply")
    replied("Another reply")
    val selection = setOf(message(1), message(2), message(4))

    assertEquals(MessageActionResult.Done, actions.setHidden(chatId, selection, hidden = true))
    assertEquals(listOf(false, true, true, false, true), rows().map { it.message.hidden })

    assertEquals(MessageActionResult.Done, actions.setHidden(chatId, selection, hidden = false))
    assertEquals(List(5) { false }, rows().map { it.message.hidden })
  }

  @Test
  fun deletingASelectionRemovesItsMessagesAndSwipesWithATombstoneForEach() = story {
    replied("First reply")
    retried("Second reply")
    replied("Later reply")
    val deleted = rows().slice(1..2)

    assertEquals(MessageActionResult.Done, actions.deleteMessages(chatId, deleted.ids()))

    assertEquals(listOf(0L, 3L, 4L), rows().map { it.message.position })
    assertEquals(tombstonesOf(deleted), tombstones())
  }

  @Test
  fun deletingAMessageWhoseReplyIsWrittenRemovesItsDraftToo() = story {
    val draft = checkNotNull(
      library.replyRows.startReply(chatId, "Question", characterId, AssemblyWrites.None, emptyList()),
    )

    assertEquals(MessageActionResult.Done, actions.deleteMessages(chatId, setOf(draft.messageId)))

    assertNull(library.database.swipeDraftDao().forMessage(draft.messageId))
    assertEquals(listOf(0L, 1L), rows().map { it.message.position })
  }

  @Test
  fun aSelectionWithAMessageThatIsGoneOrInAnotherChatChangesNothing() = story {
    replied("Reply")
    val other = StoryChat.started(library)
    val before = rows()

    val withGone = setOf(message(1), Uuid.random())
    val withOther = setOf(message(1), other.message(0))

    assertEquals(MessageActionResult.Gone, actions.deleteMessages(chatId, withGone))
    assertEquals(MessageActionResult.Gone, actions.deleteMessages(chatId, withOther))
    assertEquals(MessageActionResult.Gone, actions.setHidden(chatId, withOther, hidden = true))
    assertEquals(before, rows())
    assertEquals(1, other.rows().size)
    assertEquals(emptyList(), library.database.tombstoneDao().all())
  }

  @Test
  fun recallRemovesTheMessageAndEveryLaterOneAndHandsBackTheUsersText() = story {
    replied("Reply")
    replied("Another reply")
    val recalled = rows().drop(1)

    val result = assertIs<RecallResult.Recalled>(actions.recall(chatId, message(1)))

    assertEquals("Question", result.undo.composerText)
    assertEquals(listOf(0L), rows().map { it.message.position })
    assertEquals(tombstonesOf(recalled), tombstones())
  }

  @Test
  fun recallingACharacterMessageHandsBackNoText() = story {
    replied("Reply")

    val result = assertIs<RecallResult.Recalled>(actions.recall(chatId, message(2)))

    assertNull(result.undo.composerText)
  }

  @Test
  fun recallingAMessageThatIsGoneSaysSo() = story {
    assertEquals(RecallResult.Gone, actions.recall(chatId, Uuid.random()))
  }

  @Test
  fun recallingAMessageOfAnotherChatSaysGoneAndChangesNothing() = story {
    replied("Reply")
    val other = StoryChat.started(library)
    val before = rows()

    assertEquals(RecallResult.Gone, actions.recall(chatId, other.message(0)))

    assertEquals(before, rows())
    assertEquals(1, other.rows().size)
  }

  @Test
  fun undoingARecallPutsEveryMessageBackAsItWasAndDropsTheirTombstones() = story {
    replied("First reply")
    retried("Second reply")
    actions.showSwipe(message(2), 0)
    actions.setHidden(chatId, setOf(message(2)), hidden = true)
    replied("Later reply")
    val before = rows()
    val recalled = assertIs<RecallResult.Recalled>(actions.recall(chatId, message(1)))

    assertEquals(MessageActionResult.Done, actions.undoRecall(recalled.undo))

    assertEquals(before.withoutTimes(), rows().withoutTimes())
    assertEquals(emptyList(), library.database.tombstoneDao().all())
  }

  @Test
  fun undoingARecallLeavesOutTheReplyItDiscarded() = story {
    replied("Reply")
    val draft = checkNotNull(
      library.replyRows.startReply(chatId, "Next question", characterId, AssemblyWrites.None, emptyList()),
    )
    val beforeTheDiscardedReply = rows().dropLast(1)
    val recalled = assertIs<RecallResult.Recalled>(actions.recall(chatId, message(1)))

    assertEquals(MessageActionResult.Done, actions.undoRecall(recalled.undo))

    assertEquals(beforeTheDiscardedReply.withoutTimes(), rows().withoutTimes())
    assertNull(library.database.swipeDraftDao().forMessage(draft.messageId))
    assertEquals(
      setOf(RowKey.Row(draft.messageId)),
      library.database.tombstoneDao().all().map { it.rowKey }.toSet(),
    )
  }

  @Test
  fun undoingARecallAfterTheChatMovedOnSaysGoneAndChangesNothing() = story {
    replied("Reply")
    val recalled = assertIs<RecallResult.Recalled>(actions.recall(chatId, message(1)))
    replied("A new reply")
    val after = rows()

    assertEquals(MessageActionResult.Gone, actions.undoRecall(recalled.undo))

    assertEquals(after, rows())
  }

  @Test
  fun undoingARecallAfterTheChatMovedOnPastAGapSaysGoneAndChangesNothing() = story {
    replied("Reply")
    replied("Another reply")
    actions.deleteMessages(chatId, setOf(message(1), message(2)))
    val recalled = assertIs<RecallResult.Recalled>(actions.recall(chatId, rows()[1].message.id))
    replied("A new reply")
    val after = rows()

    assertEquals(MessageActionResult.Gone, actions.undoRecall(recalled.undo))

    assertEquals(after, rows())
  }

  @Test
  fun undoingARecallAfterTheMessageBeforeItWasDeletedSaysGone() = story {
    replied("Reply")
    val recalled = assertIs<RecallResult.Recalled>(actions.recall(chatId, message(1)))
    actions.deleteMessages(chatId, setOf(message(0)))

    assertEquals(MessageActionResult.Gone, actions.undoRecall(recalled.undo))
    assertEquals(emptyList(), rows())
  }

  @Test
  fun aMessageBeingWrittenCannotBeEditedSwitchedOrHiddenButAnEarlierOneCan() = story {
    replied("Reply")
    checkNotNull(library.replyRows.startRetry(chatId, characterId))
    val before = rows()

    assertEquals(MessageActionResult.BeingWritten, actions.editMessage(message(2), "Edited"))
    assertEquals(MessageActionResult.BeingWritten, actions.showSwipe(message(2), 0))
    assertEquals(MessageActionResult.BeingWritten, actions.setHidden(chatId, setOf(message(1), message(2)), true))
    assertEquals(before, rows())

    assertEquals(MessageActionResult.Done, actions.setHidden(chatId, setOf(message(1)), hidden = true))
  }

  @Test
  fun anEmptySelectionChangesNothingAndWritesNothing() = story {
    library.faults.failing = ChatWritePoint.HiddenWritten
    val reachedBefore = library.faults.reachedPoints.toList()

    assertEquals(MessageActionResult.Done, actions.setHidden(chatId, emptySet(), hidden = true))
    assertEquals(MessageActionResult.Done, actions.deleteMessages(chatId, emptySet()))
    assertEquals(reachedBefore, library.faults.reachedPoints)
  }

  @Test
  fun undoingARecallInAChatThatIsGoneSaysSo() = story {
    replied("Reply")
    val recalled = assertIs<RecallResult.Recalled>(actions.recall(chatId, message(1)))
    library.repository.delete(chatId)

    assertEquals(MessageActionResult.Gone, actions.undoRecall(recalled.undo))
  }

  @Test
  fun undoingARecallClearsASpeakerNoLongerInTheChat() = story {
    replied("Reply")
    val recalled = assertIs<RecallResult.Recalled>(actions.recall(chatId, message(1)))
    library.characters.chats.keepWithout(characterId)

    assertEquals(MessageActionResult.Done, actions.undoRecall(recalled.undo))

    assertNull(rows()[2].message.speakingCharacterId)
  }

  @Test
  fun anActionCutShortLeavesTheChatAsItWas() = story {
    replied("First reply")
    retried("Second reply")
    replied("Later reply")
    val before = rows()
    val cutShort = mapOf<ChatWritePoint, suspend () -> Any>(
      ChatWritePoint.MessageEdited to { actions.editMessage(message(2), "Edited") },
      ChatWritePoint.SwipeShown to { actions.showSwipe(message(2), 0) },
      ChatWritePoint.HiddenWritten to { actions.setHidden(chatId, rows().ids(), hidden = true) },
      ChatWritePoint.MessageSwipesRemoved to { actions.deleteMessages(chatId, rows().ids()) },
    )

    cutShort.forEach { (point, action) ->
      library.faults.failing = point
      assertEquals(MessageActionResult.Failed, action(), point.key)
      assertEquals(before, rows(), point.key)
    }
    library.faults.failing = ChatWritePoint.MessageSwipesRemoved
    assertEquals(RecallResult.Failed, actions.recall(chatId, message(1)))
    assertEquals(before, rows())
    assertEquals(emptyList(), library.database.tombstoneDao().all())
  }

  @Test
  fun anUndoCutShortLeavesTheRecallStanding() = story {
    replied("Reply")
    val recalled = assertIs<RecallResult.Recalled>(actions.recall(chatId, message(1)))
    val after = rows()
    val tombstones = tombstones()
    library.faults.failing = ChatWritePoint.RecalledMessagesWritten

    assertEquals(MessageActionResult.Failed, actions.undoRecall(recalled.undo))

    assertEquals(after, rows())
    assertEquals(tombstones, tombstones())
  }

  @Test
  fun anActionThatRunsOutOfSpaceSaysStorageFull() = story {
    replied("Reply")
    library.faults.failure = { IOException("No space left on device") }
    library.faults.failing = ChatWritePoint.MessageEdited
    assertEquals(MessageActionResult.StorageFull, actions.editMessage(message(2), "Edited"))
    library.faults.failing = ChatWritePoint.MessageSwipesRemoved
    assertEquals(RecallResult.StorageFull, actions.recall(chatId, message(1)))
  }

  private fun List<MessageWithSwipes>.ids(): Set<Uuid> = map { it.message.id }.toSet()

  private fun List<MessageWithSwipes>.withoutTimes() = map { row ->
    row.message.copy(updatedAt = 0) to row.swipes.map { it.copy(updatedAt = 0) }.sortedBy { it.swipeIndex }
  }

  private fun tombstonesOf(rows: List<MessageWithSwipes>): Set<Pair<String, RowKey>> =
    rows.map { MessagesEntityType.name to RowKey.Row(it.message.id) }.toSet() +
      rows.flatMap { row -> row.swipes.map { SwipesEntityType.name to RowKey.Row(it.id) } }

  private suspend fun StoryChat.tombstones(): Set<Pair<String, RowKey>> =
    library.database.tombstoneDao().all().map { it.entityType to it.rowKey }.toSet()
}

internal class StoryChat private constructor(val library: ChatLibrary, val chatId: Uuid, val characterId: Uuid) {
  val actions get() = library.messageActions

  suspend fun replied(reply: String, question: String = "Question") {
    val draft = checkNotNull(
      library.replyRows.startReply(chatId, question, characterId, AssemblyWrites.None, emptyList()),
    )
    library.replyRows.settle(draft, ReplyText(reply, ""), SwipeEnd.Complete, AssemblyWrites.None)
  }

  suspend fun retried(reply: String) {
    val draft = checkNotNull(library.replyRows.startRetry(chatId, characterId))
    library.replyRows.settle(draft, ReplyText(reply, ""), SwipeEnd.Complete, AssemblyWrites.None)
  }

  suspend fun rows(): List<MessageWithSwipes> =
    library.database.chatDao().messagesWithSwipes(chatId).map { row ->
      row.copy(swipes = row.swipes.sortedBy { it.swipeIndex })
    }

  suspend fun message(position: Int): Uuid = rows()[position].message.id

  suspend fun swipeTexts(position: Int): List<String> = rows()[position].swipes.map { it.text }

  companion object {
    suspend fun started(library: ChatLibrary): StoryChat {
      val character = library.character()
      return StoryChat(library, library.started(library.newChat(character)).id, character.id)
    }
  }
}
