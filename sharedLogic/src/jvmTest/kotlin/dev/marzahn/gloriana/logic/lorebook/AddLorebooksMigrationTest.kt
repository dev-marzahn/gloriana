package dev.marzahn.gloriana.logic.lorebook

import androidx.sqlite.execSQL
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookWrites
import dev.marzahn.gloriana.logic.storage.MigrationHarness
import dev.marzahn.gloriana.logic.storage.TestClock
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.variableRepository
import dev.marzahn.gloriana.logic.variables.storage.GlobalVariableEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

class AddLorebooksMigrationTest {
  @TempDir
  lateinit var dataDirectory: Path

  @Test
  fun aVersionTenLibraryKeepsItsRowsAndStoresLorebooksAndVariablesAfterTheMigration() = runTest {
    val harness = MigrationHarness(dataDirectory)
    harness.createAt(version = 10) { connection ->
      connection.execSQL(
        "INSERT INTO personas (id, name, description, personaLabel, personaNote, position, updatedAt) " +
          "VALUES (x'0192f6a0d4c37a1b8c2d3e4f5a6b7c01', 'Wren', '', '', '', 0, 10)",
      )
    }
    val harbor = lorebook()

    val migrated = harness.migrateToLatest { database ->
      val clock = UpdatedAtClock(TestClock(epochMillis = 1_000))
      val dao = database.lorebookDao()
      LorebookWrites(
        database,
        dao,
        database.lorebookAttachmentDao(),
        database.lorebookTimedStateDao(),
        clock,
        Faults.None,
      ).insert(harbor)
      database.variableDao().upsertGlobal(listOf(GlobalVariableEntity(Uuid.random(), "day", "1", 1_000)))
      Triple(
        database.personaDao().placedRows().map { it.id },
        dao.observe(harbor.id).first()?.toLorebook(),
        database.variableRepository(clock).global(),
      )
    }

    val wren = Uuid.parse("0192f6a0-d4c3-7a1b-8c2d-3e4f5a6b7c01")
    assertEquals(Triple(listOf(wren), harbor, mapOf("day" to "1")), migrated)
  }
}
