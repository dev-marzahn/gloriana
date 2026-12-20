package dev.marzahn.gloriana.logic.rendering.storage

import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.RowKey
import dev.marzahn.gloriana.logic.storage.TestClock
import dev.marzahn.gloriana.logic.storage.Tombstones
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.testing.guardedGlorianaDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RenderingStorageTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun chatAndMessageTierOverridesReadBackUpdateAndLeaveTombstonesWhenCleared() = runTest {
    val chatId = UuidV7IdFactory.newId()
    val otherChatId = UuidV7IdFactory.newId()
    val firstMessage = UuidV7IdFactory.newId()
    val secondMessage = UuidV7IdFactory.newId()
    val otherMessage = UuidV7IdFactory.newId()

    withStorage { tiers, _, _, database ->
      assertNull(tiers.chatOverride(chatId))
      assertNull(tiers.messageOverride(firstMessage))

      tiers.setChatOverride(chatId, RenderingTier.Web)
      assertEquals(RenderingTier.Web, tiers.chatOverride(chatId))
      assertEquals(RenderingTier.Web, tiers.observeChatOverride(chatId).first())

      val chatRowId = checkNotNull(database.renderingStorageDao().findChatTierOverride(chatId)).id
      tiers.setChatOverride(chatId, RenderingTier.Native)
      assertEquals(RenderingTier.Native, tiers.chatOverride(chatId))
      assertEquals(chatRowId, database.renderingStorageDao().findChatTierOverride(chatId)?.id)

      tiers.setMessageOverride(chatId, firstMessage, RenderingTier.Web)
      tiers.setMessageOverride(chatId, secondMessage, RenderingTier.Native)
      tiers.setMessageOverride(otherChatId, otherMessage, RenderingTier.Web)

      assertEquals(RenderingTier.Web, tiers.messageOverride(firstMessage))
      assertEquals(
        mapOf(firstMessage to RenderingTier.Web, secondMessage to RenderingTier.Native),
        tiers.messageOverrides(chatId),
      )
      assertEquals(
        mapOf(firstMessage to RenderingTier.Web, secondMessage to RenderingTier.Native),
        tiers.observeMessageOverrides(chatId).first(),
      )

      val firstRowId = checkNotNull(database.renderingStorageDao().findMessageTierOverride(firstMessage)).id
      tiers.setMessageOverride(chatId, firstMessage, null)
      assertNull(tiers.messageOverride(firstMessage))

      tiers.setChatOverride(chatId, null)
      assertNull(tiers.chatOverride(chatId))
      assertEquals(RenderingTier.Web, tiers.messageOverride(otherMessage))

      val tombstones = database.tombstoneDao().all().map { it.entityType to it.rowKey }.toSet()
      assertTrue((CHAT_TIER_OVERRIDES_TABLE to RowKey.Row(chatRowId)) in tombstones)
      assertTrue((MESSAGE_TIER_OVERRIDES_TABLE to RowKey.Row(firstRowId)) in tombstones)
    }
  }

  @Test
  fun chatScriptsAllowedDefaultsToFalseAndUpdatesInPlace() = runTest {
    val chatId = UuidV7IdFactory.newId()

    withStorage { _, _, scriptsAllowed, database ->
      assertFalse(scriptsAllowed.isAllowed(chatId))
      assertFalse(scriptsAllowed.observe(chatId).first())

      scriptsAllowed.setAllowed(chatId, allowed = true)
      assertTrue(scriptsAllowed.isAllowed(chatId))
      assertTrue(scriptsAllowed.observe(chatId).first())

      val rowId = checkNotNull(database.renderingStorageDao().findChatScriptsAllowed(chatId)).id
      scriptsAllowed.setAllowed(chatId, allowed = false)
      assertFalse(scriptsAllowed.isAllowed(chatId))
      assertEquals(rowId, database.renderingStorageDao().findChatScriptsAllowed(chatId)?.id)
    }
  }

  @Test
  fun blockStatesRememberReasoningAndHtmlBlocksSeparatelyPerChat() = runTest {
    val chatId = UuidV7IdFactory.newId()
    val otherChatId = UuidV7IdFactory.newId()

    withStorage { _, blocks, _, _ ->
      assertNull(blocks.isOpen(chatId, BlockKind.Reasoning))
      assertEquals(emptyMap(), blocks.statesForChat(chatId))

      blocks.setOpen(chatId, BlockKind.Reasoning, open = true)
      blocks.setOpen(chatId, BlockKind.Html(""), open = false)
      blocks.setOpen(chatId, BlockKind.Html("Status panel"), open = true)
      blocks.setOpen(otherChatId, BlockKind.Reasoning, open = false)

      assertEquals(true, blocks.isOpen(chatId, BlockKind.Reasoning))
      assertEquals(false, blocks.isOpen(chatId, BlockKind.Html("")))
      assertEquals(true, blocks.isOpen(chatId, BlockKind.Html("Status panel")))
      assertEquals(
        mapOf(
          BlockKind.Reasoning to true,
          BlockKind.Html("") to false,
          BlockKind.Html("Status panel") to true,
        ),
        blocks.observeForChat(chatId).first(),
      )

      blocks.setOpen(chatId, BlockKind.Html("Status panel"), open = false)
      assertEquals(false, blocks.isOpen(chatId, BlockKind.Html("Status panel")))
      assertEquals(false, blocks.isOpen(otherChatId, BlockKind.Reasoning))
    }
  }

  @Test
  fun repeatedBlockStateWritesAdvanceRevisionWithinTheSameMillisecond() = runTest {
    val chatId = UuidV7IdFactory.newId()
    val status = BlockKind.Html("Status panel")

    withStorage { _, blocks, _, _ ->
      val first = blocks.setOpen(chatId, status, open = false)
      val second = blocks.setOpen(chatId, status, open = true)
      val third = blocks.setOpen(chatId, status, open = false)

      assertEquals(first + 1, second)
      assertEquals(second + 1, third)
      assertEquals(
        StoredBlockState(open = false, updatedAt = third),
        blocks.observeStored(chatId).first()[status],
      )
    }
  }

  private suspend fun withStorage(
    use: suspend (TierOverrideRepository, BlockStateRepository, ChatScriptsAllowed, GlorianaDatabase) -> Unit,
  ) {
    val database = guardedGlorianaDatabase(directory)
    try {
      val clock = UpdatedAtClock(TestClock(epochMillis = 1_000))
      val tombstones = Tombstones(database, clock)
      val dao = database.renderingStorageDao()
      use(
        TierOverrideRepository(database, dao, UuidV7IdFactory, clock, tombstones),
        BlockStateRepository(database, dao, UuidV7IdFactory, clock),
        ChatScriptsAllowed(database, dao, UuidV7IdFactory, clock),
        database,
      )
    } finally {
      database.close()
    }
  }
}
