package dev.marzahn.gloriana.logic.regexscripts.storage

import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.RowKey
import dev.marzahn.gloriana.logic.storage.TestClock
import dev.marzahn.gloriana.logic.storage.Tombstones
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.testing.guardedGlorianaDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RegexScriptRepositoryTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun everySillyTavernFieldAndScopeSetReadsBackVerbatim() = runTest {
    val script = RegexScript(
      id = UuidV7IdFactory.newId(),
      sourceId = "4661f9aa-0c22-472e-9fa2-5a2378560001",
      scriptName = "Format thoughts",
      findRegex = "/<thought>([\\s\\S]*?)<\\/thought>/gi",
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
      scopes = setOf(RegexScope.Global, RegexScope.Character, RegexScope.Preset, RegexScope.Summarisation),
      extra = JsonObject(mapOf("customFlag" to JsonPrimitive(true), "version" to JsonPrimitive(3))),
    )

    withRepository { repo, _ ->
      repo.save(script)
      assertEquals(script, repo.find(script.id))
      assertEquals(listOf(script), repo.all())
      assertEquals(listOf(script), repo.observeAll().first())
    }
  }

  @Test
  fun updatingAndPartialReorderingKeepUniquePositionsAndBumpUpdatedAt() = runTest {
    val clock = TestClock(epochMillis = 5_000)
    val first = sampleScript("First")
    val second = sampleScript("Second")
    val third = sampleScript("Third")

    withRepository(clock) { repo, database ->
      repo.save(first)
      repo.save(second)
      repo.save(third)
      clock.epochMillis = 1_000
      val edited = first.copy(scriptName = "First edited", disabled = true)
      repo.save(edited)

      assertEquals(listOf(edited, second, third), repo.all())
      assertEquals(5_001L, database.regexScriptDao().find(first.id)?.updatedAt)

      repo.reorder(listOf(third.id))
      assertEquals(listOf(third, edited, second), repo.all())
      assertEquals(listOf(0L, 1L, 2L), database.regexScriptDao().all().map { it.position })
    }
  }

  @Test
  fun linksEnforceScopesCoexistAcrossKindsAndLeaveTombstonesWhenRemoved() = runTest {
    val script = sampleScript("Scoped", scopes = setOf(RegexScope.Character, RegexScope.Preset))
    val sharedId = UuidV7IdFactory.newId()
    val character = RegexScriptTarget.Character(sharedId)
    val preset = RegexScriptTarget.Preset(sharedId)

    withRepository { repo, database ->
      assertFalse(repo.setTargets(script.id, setOf(character)))

      repo.save(script.copy(scopes = setOf(RegexScope.Global)))
      assertFalse(repo.setTargets(script.id, setOf(character)))

      repo.save(script)
      assertTrue(repo.setTargets(script.id, setOf(character, preset)))
      assertEquals(setOf(character, preset), repo.targetsOf(script.id).toSet())
      assertEquals(listOf(script), repo.forTarget(character))
      assertEquals(listOf(script), repo.observeForTarget(preset).first())

      repo.save(script.copy(scopes = setOf(RegexScope.Preset)))
      assertEquals(emptyList(), repo.forTarget(character))
      assertEquals(listOf(preset), repo.targetsOf(script.id))
      assertEquals(
        listOf(REGEX_SCRIPT_LINKS_TABLE to RowKey.JoinRow(script.id, character.id)),
        database.tombstoneDao().all().map { it.entityType to it.rowKey },
      )
    }
  }

  @Test
  fun deletingAScriptRemovesItsLinksAndRecordsTombstonesForBoth() = runTest {
    val script = sampleScript("To delete", scopes = setOf(RegexScope.Character))
    val character = RegexScriptTarget.Character(UuidV7IdFactory.newId())

    withRepository { repo, database ->
      repo.save(script)
      assertTrue(repo.setTargets(script.id, setOf(character)))

      assertTrue(repo.delete(script.id))
      assertFalse(repo.delete(script.id))
      assertNull(repo.find(script.id))
      assertEquals(emptyList(), repo.forTarget(character))

      val tombstones = database.tombstoneDao().all().map { it.entityType to it.rowKey }.toSet()
      assertEquals(
        setOf(
          REGEX_SCRIPTS_TABLE to RowKey.Row(script.id),
          REGEX_SCRIPT_LINKS_TABLE to RowKey.JoinRow(script.id, character.id),
        ),
        tombstones,
      )
    }
  }

  private fun sampleScript(name: String, scopes: Set<RegexScope> = setOf(RegexScope.Global)) = RegexScript(
    id = UuidV7IdFactory.newId(),
    scriptName = name,
    findRegex = "/foo/g",
    replaceString = "bar",
    scopes = scopes,
  )

  private suspend fun withRepository(
    clock: TestClock = TestClock(epochMillis = 1_000),
    use: suspend (RegexScriptRepository, GlorianaDatabase) -> Unit,
  ) {
    val database = guardedGlorianaDatabase(directory)
    try {
      val updatedAt = UpdatedAtClock(clock)
      val repository =
        RegexScriptRepository(database, database.regexScriptDao(), updatedAt, Tombstones(database, updatedAt))
      use(repository, database)
    } finally {
      database.close()
    }
  }
}
