package dev.marzahn.gloriana.logic.characters

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals

class CharacterPronounsTest {
  @TempDir
  lateinit var directory: Path

  private lateinit var library: CharacterLibrary

  @BeforeEach
  fun open() {
    library = CharacterLibrary(directory)
  }

  @AfterEach
  fun close() = library.close()

  @Test
  fun editedPronounsExportUnderGlorianasExtensionByMacroName() = runTest {
    val tamsin = library.importedCharacter(ImporterCorpus.charx)
    val loaded = CharacterDraft.of(tamsin)
    val saved = library.saves.save(
      tamsin.id,
      loaded,
      loaded.copy(pronouns = Pronouns(subject = "she", possessivePronoun = "hers")),
    )
    assertEquals(CharacterSaveResult.Saved(tamsin.id), saved)

    val (_, json) = library.export(tamsin.id, CardFormat.Json)

    val extensions = Json.parseToJsonElement(json.decodeToString()).jsonObject.getValue("data").jsonObject
      .getValue("extensions").jsonObject
    assertEquals(
      JsonObject(mapOf("sub" to JsonPrimitive("she"), "poss_p" to JsonPrimitive("hers"))),
      extensions.getValue("gloriana").jsonObject.getValue("pronouns"),
    )
  }
}
