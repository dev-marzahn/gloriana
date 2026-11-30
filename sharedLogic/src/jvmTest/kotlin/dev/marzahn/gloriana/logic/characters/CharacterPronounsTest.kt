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
  fun savedPronounsReplaceAllFiveFormsTrimmedAndBlankOnesAreNotSet() = runTest {
    val ash = library.importedCharacter(ImporterCorpus.withPronouns)

    val saved = library.repository.savePronouns(
      ash.id,
      Pronouns(subject = "  xe ", objective = "xem", possessive = "   ", reflexive = ""),
    )

    assertEquals(PronounSaveResult.Saved, saved)
    assertEquals(Pronouns(subject = "xe", objective = "xem"), library.character(ash.id).pronouns)
    assertEquals(ash.fields, library.character(ash.id).fields)
  }

  @Test
  fun editedPronounsExportUnderGlorianasExtensionByMacroName() = runTest {
    val tamsin = library.importedCharacter(ImporterCorpus.charx)
    library.repository.savePronouns(tamsin.id, Pronouns(subject = "she", possessivePronoun = "hers"))

    val (_, json) = library.export(tamsin.id, CardFormat.Json)

    val extensions = Json.parseToJsonElement(json.decodeToString()).jsonObject.getValue("data").jsonObject
      .getValue("extensions").jsonObject
    assertEquals(
      JsonObject(mapOf("sub" to JsonPrimitive("she"), "poss_p" to JsonPrimitive("hers"))),
      extensions.getValue("gloriana").jsonObject.getValue("pronouns"),
    )
  }

  @Test
  fun savingPronounsOfADeletedCharacterSaysGone() = runTest {
    val tamsin = library.importedCharacter(ImporterCorpus.charx)
    library.deletes.delete(tamsin.id, ChatsOfDeletedCharacter.Keep)

    assertEquals(PronounSaveResult.Gone, library.repository.savePronouns(tamsin.id, Pronouns(subject = "she")))
    assertEquals(emptyList(), library.list())
  }
}
