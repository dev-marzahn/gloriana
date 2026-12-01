package dev.marzahn.gloriana.logic.chat

import dev.marzahn.gloriana.logic.generation.ReplyHarness
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.uuid.Uuid

private const val GREETING = "Hello, User. I am Ada."

class MessageActionPromptTest {
  @TempDir
  lateinit var directory: Path

  private val harness by lazy { ReplyHarness(directory) }

  @AfterEach
  fun close() = harness.close()

  private fun afterOneExchange(test: suspend Exchange.() -> Unit) = runBlocking {
    val chatId = harness.chat().id
    harness.sent(chatId, "First")
    harness.settled(chatId)
    val messages = harness.library.messages(chatId)
    Exchange(chatId, messages.map { it.id }, messages[2].shown.text).test()
  }

  private inner class Exchange(val chatId: Uuid, val ids: List<Uuid>, val reply: String) {
    val actions get() = harness.library.messageActions

    suspend fun nextPromptHistory(text: String = "Second"): List<String> {
      harness.sent(chatId, text)
      harness.settled(chatId)
      return harness.stub.recordedRequests().last().history()
    }
  }

  @Test
  fun anEditedMessageIsSentAsEdited() = afterOneExchange {
    actions.editMessage(ids[1], "Edited first")
    actions.editMessage(ids[2], "Edited reply")

    assertEquals(listOf(GREETING, "Edited first", "Edited reply", "Second"), nextPromptHistory())
  }

  @Test
  fun anOlderMessagesSwitchedSwipeIsSentAndLaterMessagesAsBefore() = afterOneExchange {
    harness.writer.retry(chatId)
    harness.settled(chatId)
    actions.editMessage(ids[2], "Second Swipe")
    assertEquals(listOf(GREETING, "First", "Second Swipe", "Second"), nextPromptHistory())

    actions.showSwipe(ids[2], 0)
    val third = nextPromptHistory("Third")

    assertEquals(listOf(GREETING, "First", reply, "Second"), third.take(4))
    assertEquals("Third", third.last())
  }

  @Test
  fun aDeletedMessageIsNotSent() = afterOneExchange {
    actions.deleteMessages(chatId, setOf(ids[1]))

    assertEquals(listOf(GREETING, reply, "Second"), nextPromptHistory())
  }

  @Test
  fun aHiddenMessageIsNotSentAndIsSentAgainOnceUnhidden() = afterOneExchange {
    actions.setHidden(chatId, setOf(ids[1], ids[2]), hidden = true)
    assertEquals(listOf(GREETING, "Second"), nextPromptHistory())

    actions.setHidden(chatId, setOf(ids[1], ids[2]), hidden = false)
    val third = nextPromptHistory("Third")

    assertEquals(listOf(GREETING, "First", reply, "Second"), third.take(4))
    assertEquals("Third", third.last())
  }

  @Test
  fun recalledMessagesAreNotSentAndAreSentAgainAfterUndo() = afterOneExchange {
    val recalled = assertIs<RecallResult.Recalled>(actions.recall(chatId, ids[1]))
    actions.undoRecall(recalled.undo)
    assertEquals(listOf(GREETING, "First", reply, "Second"), nextPromptHistory())

    actions.recall(chatId, ids[1])
    assertEquals(listOf(GREETING, "Rewritten"), nextPromptHistory("Rewritten"))
  }
}

private fun JsonObject.history(): List<String> =
  getValue("body").jsonObject.getValue("messages").jsonArray
    .map { it.jsonObject }
    .filter { it.getValue("role").jsonPrimitive.content != "system" }
    .map { it.getValue("content").jsonPrimitive.content }
