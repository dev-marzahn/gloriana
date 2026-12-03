package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.chat.ChatChangeResult
import dev.marzahn.gloriana.logic.chat.ChatSettingChange
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookEntry
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.logic.lorebook.LorebookTimedState
import dev.marzahn.gloriana.logic.lorebook.TimedEffect
import dev.marzahn.gloriana.logic.lorebook.TimedStateReplaceResult
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.uuid.Uuid

private val sticky = LorebookEntry(
  UuidV7IdFactory.newId(),
  LorebookEntryFields(keys = listOf("lantern"), comment = "Sticky", content = "Sticky lore.", sticky = 3),
)

private val world = Lorebook(UuidV7IdFactory.newId(), "World", true, listOf(sticky))

class LorebookTimedStateTest {
  @TempDir
  lateinit var directory: Path

  private suspend fun ReplyHarness.replied(chatId: Uuid, text: String) {
    sent(chatId, text)
    settled(chatId)
  }

  private suspend fun ReplyHarness.firedInNewestLog(chatId: Uuid): List<String> {
    val summary = library.contextLogs.logs(chatId).first().first()
    return assertNotNull(library.contextLogs.log(summary.id).first()).firedEntries.map { it.name }
  }

  @Test
  fun aStickyEntryStaysAfterARestart() = runBlocking {
    val chatId = ReplyHarness(directory).use { harness ->
      val chat = harness.chat()
      harness.lorebooks.created(world)
      harness.replied(chat.id, "Is the lantern lit?")
      assertEquals(listOf(TimedEffect.Sticky), harness.lorebooks.timedStates.of(chat.id).map { it.effect })
      chat.id
    }

    ReplyHarness(directory).use { restarted ->
      val reconnected = ChatSettingChange.Connection(restarted.connected())
      assertEquals(ChatChangeResult.Changed, restarted.library.repository.change(chatId, reconnected))
      restarted.replied(chatId, "Nothing to see.")

      assertEquals(listOf("Sticky"), restarted.firedInNewestLog(chatId))
    }
  }

  @Test
  fun aFailedReplyLeavesTheTimedStateAsItWas() = runBlocking {
    ReplyHarness(directory).use { harness ->
      val chat = harness.chat("delay-3000", streaming = false)
      harness.lorebooks.created(world)
      val ended = listOf(LorebookTimedState(sticky.id, TimedEffect.Sticky, 0, 1, protected = false))
      assertEquals(TimedStateReplaceResult.Replaced, harness.lorebooks.timedStates.replace(chat.id, ended))

      harness.sent(chat.id, "Is the lantern lit?")
      assertIs<LiveReply.Failed>(harness.settled(chat.id))

      assertEquals(listOf("Sticky"), harness.firedInNewestLog(chat.id))
      assertEquals(ended, harness.lorebooks.timedStates.of(chat.id))
    }
  }
}
