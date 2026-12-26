package dev.marzahn.gloriana.logic.chat.storage

import androidx.sqlite.SQLiteException
import dev.marzahn.gloriana.logic.chat.ChatLibrary
import dev.marzahn.gloriana.logic.chat.GREETING_POSITION
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.ReplyText
import dev.marzahn.gloriana.logic.chat.SwipeEnd
import dev.marzahn.gloriana.logic.chat.refuseInsertsInto
import dev.marzahn.gloriana.logic.presets.ContinuePostfix
import dev.marzahn.gloriana.logic.prompt.AssemblyWrites
import dev.marzahn.gloriana.logic.variables.VariableChange
import dev.marzahn.gloriana.logic.variables.VariableScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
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

  @Test
  fun aReplyThatCannotStartLeavesNoMessageAndNoVariableChange() = runTest {
    ChatLibrary(directory).use { library ->
      val ada = library.character()
      val chat = library.started(library.newChat(ada))
      val before = library.messages(chat.id)
      val writes = AssemblyWrites(listOf(VariableChange.Set(VariableScope.Chat, "mood", "calm")))
      library.database.refuseInsertsInto(SWIPE_DRAFTS_TABLE)

      assertFailsWith<SQLiteException> {
        library.replyRows.startReply(chat.id, "Hi Ada", ada.id, writes, emptyList())
      }

      assertEquals(before, library.messages(chat.id))
      assertEquals(emptyMap(), library.variables.chat(chat.id))
    }
  }

  @Test
  fun aRetryThatCannotStartLeavesTheHalfWrittenReplyBeforeItAsItWas() = runTest {
    ChatLibrary(directory).use { library ->
      val ada = library.character()
      val chat = library.started(library.newChat(ada))
      val halfWritten =
        checkNotNull(library.replyRows.startReply(chat.id, "Hi Ada", ada.id, AssemblyWrites.None, emptyList()))
      library.replyRows.save(halfWritten, ReplyText("Hel", ""))
      val before = library.messages(chat.id) to library.database.swipeDraftDao().all()
      library.database.refuseInsertsInto(SWIPE_DRAFTS_TABLE)

      assertFailsWith<SQLiteException> { library.replyRows.startRetry(chat.id, ada.id) }

      assertEquals(before, library.messages(chat.id) to library.database.swipeDraftDao().all())
    }
  }

  @Test
  fun aContinueThatCannotStartLeavesTheFailedSwipeAndTheHalfWrittenOneAsTheyWere() = runTest {
    ChatLibrary(directory).use { library ->
      val ada = library.character()
      val chat = library.started(library.newChat(ada))
      val rows = library.replyRows
      val reply = checkNotNull(rows.startReply(chat.id, "Hi Ada", ada.id, AssemblyWrites.None, emptyList()))
      rows.settle(reply, ReplyText("Hello", ""), SwipeEnd.Complete, AssemblyWrites.None)
      val failed = checkNotNull(rows.startSwipe(chat.id, reply.messageId))
      rows.settle(failed, ReplyText.Empty, SwipeEnd.Failed(logId = null), AssemblyWrites.None)
      val halfWritten = checkNotNull(rows.startSwipe(chat.id, reply.messageId))
      rows.save(halfWritten, ReplyText("Hel", ""))
      val drafts = library.database.swipeDraftDao()
      suspend fun stored() = Triple(library.messages(chat.id), drafts.swipe(reply.messageId, 1), drafts.all())
      val before = stored()
      assertEquals(false, before.second?.superseded)
      library.database.refuseInsertsInto(SWIPE_DRAFTS_TABLE)

      assertFailsWith<SQLiteException> { rows.startContinue(chat.id, reply.messageId, ContinuePostfix.Empty) }

      assertEquals(before, stored())
    }
  }
}
