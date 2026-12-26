package dev.marzahn.gloriana.logic.rendering.storage

import dev.marzahn.gloriana.logic.chat.ChatLibrary
import dev.marzahn.gloriana.logic.chat.ChatLookup
import dev.marzahn.gloriana.logic.chat.MessageActionResult
import dev.marzahn.gloriana.logic.chat.RecallResult
import dev.marzahn.gloriana.logic.chat.StoryChat
import dev.marzahn.gloriana.logic.chat.fork.ForkResult
import dev.marzahn.gloriana.logic.regexscripts.storage.CHAT_REGEX_SETS_TABLE
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetRepository
import dev.marzahn.gloriana.logic.storage.RowKey
import dev.marzahn.gloriana.logic.storage.Tombstones
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OwnerDeleteAndForkRenderingTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun deletingAChatRemovesAndTombstonesItsRenderingState() = runTest {
    ChatLibrary(directory).use { library ->
      val story = StoryChat.started(library)
      val greeting = story.message(0)
      val clock = UpdatedAtClock(library.clock)
      val dao = library.database.renderingStorageDao()
      val tombstones = Tombstones(library.database, clock)
      val tiers = TierOverrideRepository(library.database, dao, UuidV7IdFactory, clock, tombstones)
      val blocks = BlockStateRepository(library.database, dao, UuidV7IdFactory, clock)
      val scriptsAllowed = ChatScriptsAllowed(library.database, dao, UuidV7IdFactory, clock)

      tiers.setChatOverride(story.chatId, RenderingTier.Web)
      tiers.setMessageOverride(story.chatId, greeting, RenderingTier.Native)
      blocks.setOpen(story.chatId, BlockKind.Reasoning, open = true)
      blocks.setOpen(story.chatId, BlockKind.Html("Stats"), open = false)
      scriptsAllowed.setAllowed(story.chatId, allowed = true)

      library.repository.delete(story.chatId)

      assertNull(tiers.chatOverride(story.chatId))
      assertEquals(emptyMap(), tiers.messageOverrides(story.chatId))
      assertEquals(emptyMap(), blocks.statesForChat(story.chatId))
      assertFalse(scriptsAllowed.isAllowed(story.chatId))
      val types = library.database.tombstoneDao().all().map { it.entityType }.toSet()
      assertTrue(CHAT_TIER_OVERRIDES_TABLE in types)
      assertTrue(MESSAGE_TIER_OVERRIDES_TABLE in types)
      assertTrue(CHAT_BLOCK_STATES_TABLE in types)
      assertTrue(CHAT_SCRIPTS_ALLOWED_TABLE in types)
    }
  }

  @Test
  fun deletingOrRecallingMessagesRemovesAndTombstonesTheirTierOverridesAndUndoRestoresThem() = runTest {
    ChatLibrary(directory).use { library ->
      val story = StoryChat.started(library)
      story.replied("Reply")
      val first = story.message(0)
      val second = story.message(1)
      val third = story.message(2)
      val clock = UpdatedAtClock(library.clock)
      val dao = library.database.renderingStorageDao()
      val tombstones = Tombstones(library.database, clock)
      val tiers = TierOverrideRepository(library.database, dao, UuidV7IdFactory, clock, tombstones)

      tiers.setChatOverride(story.chatId, RenderingTier.Web)
      tiers.setMessageOverride(story.chatId, first, RenderingTier.Native)
      tiers.setMessageOverride(story.chatId, second, RenderingTier.Web)
      tiers.setMessageOverride(story.chatId, third, RenderingTier.Native)

      assertEquals(MessageActionResult.Done, library.messageActions.deleteMessages(story.chatId, setOf(third)))
      assertNull(tiers.messageOverride(third))
      assertEquals(RenderingTier.Web, tiers.chatOverride(story.chatId))
      assertTrue(library.database.tombstoneDao().all().any { it.entityType == MESSAGE_TIER_OVERRIDES_TABLE })

      val recalled = assertIs<RecallResult.Recalled>(library.messageActions.recall(story.chatId, second))
      assertNull(tiers.messageOverride(second))
      assertEquals(RenderingTier.Native, tiers.messageOverride(first))

      assertEquals(MessageActionResult.Done, library.messageActions.undoRecall(recalled.undo))
      assertEquals(RenderingTier.Web, tiers.messageOverride(second))
      assertEquals(1, library.messageOverrideTombstones())

      assertIs<RecallResult.Recalled>(library.messageActions.recall(story.chatId, second))
      assertNull(tiers.messageOverride(second))
      assertEquals(2, library.messageOverrideTombstones())
    }
  }

  private suspend fun ChatLibrary.messageOverrideTombstones(): Int =
    database.tombstoneDao().all().count { it.entityType == MESSAGE_TIER_OVERRIDES_TABLE }

  @Test
  fun deletingAChatRemovesAndTombstonesItsAttachedRegexSets() = runTest {
    ChatLibrary(directory).use { library ->
      val story = StoryChat.started(library)
      val clock = UpdatedAtClock(library.clock)
      val tombstones = Tombstones(library.database, clock)
      val regexRepo = RegexSetRepository(
        library.database,
        library.database.regexSetDao(),
        ChatLookup(library.database.chatDao()),
        clock,
        tombstones,
      )
      val set = RegexSet(
        id = UuidV7IdFactory.newId(),
        name = "Dialogue",
        scripts = listOf(
          RegexScript(
            id = UuidV7IdFactory.newId(),
            scriptName = "Swap",
            findRegex = "/a/g",
            replaceString = "b",
          ),
        ),
      )
      regexRepo.save(set)
      assertTrue(regexRepo.attachToChat(story.chatId, set.id))

      library.repository.delete(story.chatId)

      assertEquals(emptyList(), regexRepo.forChat(story.chatId))
      assertEquals(set, regexRepo.find(set.id))
      assertTrue(
        library.database.tombstoneDao().all().any {
          it.entityType == CHAT_REGEX_SETS_TABLE && it.rowKey == RowKey.JoinRow(story.chatId, set.id)
        },
      )
    }
  }

  @Test
  fun forkingAChatCopiesItsRenderingStateAndAttachedRegexSetsToTheNewChat() = runTest {
    ChatLibrary(directory).use { library ->
      val story = StoryChat.started(library)
      story.replied("Later")
      val first = story.message(0)
      val second = story.message(1)
      val clock = UpdatedAtClock(library.clock)
      val dao = library.database.renderingStorageDao()
      val tombstones = Tombstones(library.database, clock)
      val tiers = TierOverrideRepository(library.database, dao, UuidV7IdFactory, clock, tombstones)
      val blocks = BlockStateRepository(library.database, dao, UuidV7IdFactory, clock)
      val scriptsAllowed = ChatScriptsAllowed(library.database, dao, UuidV7IdFactory, clock)
      val regexRepo = RegexSetRepository(
        library.database,
        library.database.regexSetDao(),
        ChatLookup(library.database.chatDao()),
        clock,
        tombstones,
      )
      val firstSet = RegexSet(id = UuidV7IdFactory.newId(), name = "First set")
      val secondSet = RegexSet(id = UuidV7IdFactory.newId(), name = "Second set")
      regexRepo.save(firstSet)
      regexRepo.save(secondSet)
      assertTrue(regexRepo.attachToChat(story.chatId, firstSet.id))
      assertTrue(regexRepo.attachToChat(story.chatId, secondSet.id))

      tiers.setChatOverride(story.chatId, RenderingTier.Web)
      tiers.setMessageOverride(story.chatId, first, RenderingTier.Native)
      tiers.setMessageOverride(story.chatId, second, RenderingTier.Web)
      blocks.setOpen(story.chatId, BlockKind.Reasoning, open = true)
      blocks.setOpen(story.chatId, BlockKind.Html("HUD"), open = false)
      scriptsAllowed.setAllowed(story.chatId, allowed = true)

      val forked = assertIs<ForkResult.Forked>(library.fork.fork(story.chatId, first) { "$it (fork)" })
      val forkedMessage = library.messages(forked.chatId).single()

      assertEquals(RenderingTier.Web, tiers.chatOverride(forked.chatId))
      assertEquals(mapOf(forkedMessage.id to RenderingTier.Native), tiers.messageOverrides(forked.chatId))
      assertEquals(
        mapOf(BlockKind.Reasoning to true, BlockKind.Html("HUD") to false),
        blocks.statesForChat(forked.chatId),
      )
      assertTrue(scriptsAllowed.isAllowed(forked.chatId))
      assertEquals(listOf(firstSet, secondSet), regexRepo.forChat(forked.chatId))
    }
  }
}
