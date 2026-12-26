package dev.marzahn.gloriana.logic.regexscripts.storage

import dev.marzahn.gloriana.logic.chat.ChatLibrary
import dev.marzahn.gloriana.logic.chat.ChatLookup
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.RowKey
import dev.marzahn.gloriana.logic.storage.TestClock
import dev.marzahn.gloriana.logic.storage.Tombstones
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class RegexSetRepositoryTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun everySillyTavernFieldAndSummarisationFlagReadBackVerbatimInOrder() = runTest {
    val first = RegexScript(
      id = UuidV7IdFactory.newId(),
      sourceId = "4661f9aa-0c22-472e-9fa2-5a2378560001",
      scriptName = "Format thoughts",
      findRegex = """/<thought>([\s\S]*?)<\/thought>/gi""",
      replaceString = "<details><summary>Thought</summary>$1</details>",
      trimStrings = listOf("<thought>", "</thought>"),
      placement = listOf(1, 2, 5, 6),
      disabled = true,
      markdownOnly = true,
      promptOnly = false,
      runOnEdit = true,
      substituteRegex = 2,
      minDepth = 0,
      maxDepth = 12,
      summarisationOnly = false,
      extra = JsonObject(mapOf("customFlag" to JsonPrimitive(true), "version" to JsonPrimitive(3))),
    )
    val second = RegexScript(
      id = UuidV7IdFactory.newId(),
      scriptName = "Mark summary",
      findRegex = "/note/g",
      replaceString = "NOTE",
      summarisationOnly = true,
    )
    val set = RegexSet(id = UuidV7IdFactory.newId(), name = "Story formatting", scripts = listOf(first, second))

    withRepository { repo, _, _ ->
      repo.save(set)
      assertEquals(set, repo.find(set.id))
      assertEquals(listOf(set), repo.all())
      assertEquals(listOf(set), repo.observeAll().first())
    }
  }

  @Test
  fun updatingASetSyncsScriptsRecordsTombstonesAndBumpsUpdatedAt() = runTest {
    val clock = TestClock(epochMillis = 5_000)
    val first = sampleScript("First")
    val second = sampleScript("Second")
    val third = sampleScript("Third")
    val set = RegexSet(id = UuidV7IdFactory.newId(), name = "Initial", scripts = listOf(first, second))

    withRepository(clock) { repo, database, _ ->
      repo.save(set)
      clock.epochMillis = 1_000
      val editedFirst = first.copy(scriptName = "First edited", disabled = true)
      val updated = set.copy(name = "Renamed", scripts = listOf(third, editedFirst))
      repo.save(updated)

      assertEquals(updated, repo.find(set.id))
      assertEquals(5_001L, database.regexSetDao().findSet(set.id)?.updatedAt)
      assertEquals(
        listOf(REGEX_SET_SCRIPTS_TABLE to RowKey.Row(second.id)),
        database.tombstoneDao().all().map { it.entityType to it.rowKey },
      )
    }
  }

  @Test
  fun savingAScriptOwnedByAnotherSetIsRefused() = runTest {
    val shared = sampleScript("Shared")
    val first = RegexSet(id = UuidV7IdFactory.newId(), name = "First", scripts = listOf(shared))
    val second = RegexSet(id = UuidV7IdFactory.newId(), name = "Second", scripts = listOf(shared))

    withRepository { repo, _, _ ->
      repo.save(first)
      assertFailsWith<IllegalArgumentException> { repo.save(second) }
      assertNull(repo.find(second.id))
    }
  }

  @Test
  fun chatAttachmentsRefuseUnknownChatsPreserveOrderAndLeaveTombstonesWhenDetached() = runTest {
    val first = RegexSet(id = UuidV7IdFactory.newId(), name = "First", scripts = listOf(sampleScript("A")))
    val second = RegexSet(id = UuidV7IdFactory.newId(), name = "Second", scripts = listOf(sampleScript("B")))
    val missingChatId = UuidV7IdFactory.newId()

    withRepository { repo, database, chatId ->
      assertFalse(repo.attachToChat(chatId, first.id))

      repo.save(first)
      repo.save(second)
      assertFalse(repo.attachToChat(missingChatId, first.id))
      assertFalse(repo.setChatSets(missingChatId, listOf(first.id)))

      assertTrue(repo.attachToChat(chatId, first.id))
      assertTrue(repo.attachToChat(chatId, second.id))
      assertTrue(repo.attachToChat(chatId, first.id))
      assertEquals(listOf(first, second), repo.forChat(chatId))
      assertEquals(listOf(first, second), repo.observeForChat(chatId).first())

      assertTrue(repo.detachFromChat(chatId, first.id))
      assertFalse(repo.detachFromChat(chatId, first.id))
      assertEquals(listOf(second), repo.forChat(chatId))
      assertEquals(
        listOf(CHAT_REGEX_SETS_TABLE to RowKey.JoinRow(chatId, first.id)),
        database.tombstoneDao().all().map { it.entityType to it.rowKey },
      )

      assertTrue(repo.setChatSets(chatId, listOf(first.id)))
      assertEquals(listOf(first), repo.forChat(chatId))
      assertEquals(
        setOf(
          CHAT_REGEX_SETS_TABLE to RowKey.JoinRow(chatId, first.id),
          CHAT_REGEX_SETS_TABLE to RowKey.JoinRow(chatId, second.id),
        ),
        database.tombstoneDao().all().map { it.entityType to it.rowKey }.toSet(),
      )
    }
  }

  @Test
  fun setChatSetsReordersAlreadyAttachedSetsWithoutTouchingUnmovedRows() = runTest {
    val clock = TestClock(epochMillis = 1_000)
    val first = RegexSet(id = UuidV7IdFactory.newId(), name = "First", scripts = listOf(sampleScript("A")))
    val second = RegexSet(id = UuidV7IdFactory.newId(), name = "Second", scripts = listOf(sampleScript("B")))

    withRepository(clock) { repo, database, chatId ->
      repo.save(first)
      repo.save(second)
      assertTrue(repo.attachToChat(chatId, first.id))
      assertTrue(repo.attachToChat(chatId, second.id))
      val secondBefore = database.regexSetDao().attachmentsOfChat(chatId).single { it.setId == second.id }
      assertEquals(listOf(first, second), repo.forChat(chatId))

      clock.epochMillis = 5_000
      assertTrue(repo.setChatSets(chatId, listOf(second.id, first.id)))
      assertEquals(listOf(second, first), repo.forChat(chatId))
      val secondAfter = database.regexSetDao().attachmentsOfChat(chatId).single { it.setId == second.id }
      assertEquals(secondBefore.updatedAt, secondAfter.updatedAt)
    }
  }

  @Test
  fun deletingASetRemovesItsScriptsAndChatAttachmentsWithTombstones() = runTest {
    val script = sampleScript("To delete")
    val set = RegexSet(id = UuidV7IdFactory.newId(), name = "Gone", scripts = listOf(script))

    withRepository { repo, database, chatId ->
      repo.save(set)
      assertTrue(repo.attachToChat(chatId, set.id))

      assertTrue(repo.delete(set.id))
      assertFalse(repo.delete(set.id))
      assertNull(repo.find(set.id))
      assertEquals(emptyList(), repo.forChat(chatId))

      val tombstones = database.tombstoneDao().all().map { it.entityType to it.rowKey }.toSet()
      assertEquals(
        setOf(
          REGEX_SETS_TABLE to RowKey.Row(set.id),
          REGEX_SET_SCRIPTS_TABLE to RowKey.Row(script.id),
          CHAT_REGEX_SETS_TABLE to RowKey.JoinRow(chatId, set.id),
        ),
        tombstones,
      )
    }
  }

  private fun sampleScript(name: String) = RegexScript(
    id = UuidV7IdFactory.newId(),
    scriptName = name,
    findRegex = "/foo/g",
    replaceString = "bar",
  )

  private suspend fun withRepository(
    clock: TestClock = TestClock(epochMillis = 1_000),
    use: suspend (RegexSetRepository, GlorianaDatabase, Uuid) -> Unit,
  ) {
    ChatLibrary(directory).use { chats ->
      val chat = chats.started(chats.newChat(chats.character()))
      val updatedAt = UpdatedAtClock(clock)
      val repository = RegexSetRepository(
        chats.database,
        chats.database.regexSetDao(),
        ChatLookup(chats.database.chatDao()),
        updatedAt,
        Tombstones(chats.database, updatedAt),
      )
      use(repository, chats.database, chat.id)
    }
  }
}
