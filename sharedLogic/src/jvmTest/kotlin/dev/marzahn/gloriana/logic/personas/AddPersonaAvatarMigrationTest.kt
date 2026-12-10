package dev.marzahn.gloriana.logic.personas

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.storage.MigrationHarness
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.uuid.Uuid

class AddPersonaAvatarMigrationTest {
  @TempDir
  lateinit var dataDirectory: Path

  @Test
  fun aVersionFifteenPersonaReadsBackWithNoAvatar() = runTest {
    val harness = MigrationHarness(dataDirectory)
    harness.createAt(version = 15, ::storePersona)

    val persona = harness.migrateToLatest { database ->
      database.personaDao().find(Uuid.parseHex(WREN))?.persona
    }

    val restored = assertNotNull(persona)
    assertEquals("Wren", restored.fields.name)
    assertEquals("A night-shift archivist.", restored.fields.description)
    assertEquals("Wren, noir", restored.fields.personaLabel)
    assertEquals("Quiet.", restored.fields.personaNote)
    assertEquals(Pronouns(subject = "she"), restored.fields.pronouns)
    assertNull(restored.fields.avatar)
  }

  private fun storePersona(connection: SQLiteConnection) {
    connection.execSQL(
      "INSERT INTO personas (id, name, description, personaLabel, personaNote, " +
        "pronoun_subject, pronoun_objective, pronoun_possessive, pronoun_possessivePronoun, pronoun_reflexive, " +
        "position, updatedAt) VALUES " +
        "(x'$WREN', 'Wren', 'A night-shift archivist.', 'Wren, noir', 'Quiet.', 'she', NULL, NULL, NULL, NULL, 0, 10)",
    )
  }

  private companion object {
    const val WREN = "0192f6a0d4c37a1b8c2d3e4f5a6b7c09"
  }
}
