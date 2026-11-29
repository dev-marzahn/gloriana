package dev.marzahn.gloriana.logic.characters

import dev.marzahn.gloriana.logic.characters.storage.CharacterAssetEntity
import dev.marzahn.gloriana.logic.characters.storage.CharacterGreetingEntity
import dev.marzahn.gloriana.logic.characters.storage.CharacterRows
import dev.marzahn.gloriana.logic.files.ExportProblem
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.uuid.Uuid

private const val NOT_A_HASH = "not a hash"

class DamagedCharacterRowTest {
  @TempDir
  lateinit var directory: Path

  private lateinit var library: CharacterLibrary

  private val characters get() = library.database.characterDao()
  private val children get() = library.database.characterChildDao()

  @BeforeEach
  fun open() {
    library = CharacterLibrary(directory)
  }

  @AfterEach
  fun close() = library.close()

  @Test
  fun keptFieldsThatDontDecodeLeaveTheRestReadableAndTheKeptFieldsUnreadable() = runTest {
    val rows = maraRows()
    characters.update(rows.character.copy(keptFields = """{"tags": 5}"""))
    val before = characters.rows(rows.character.id)

    val stored = assertIs<StoredCharacter.Readable>(library.repository.storedCharacter(rows.character.id).first())

    assertEquals(StoredKeptFields.Unreadable, stored.character.keptFields)
    assertEquals(EmbeddedLorebook.Unknown, stored.character.embeddedLorebook)
    assertEquals(rows.character.name, stored.character.fields.name)
    assertIs<ExportResult.Saved>(library.export(rows.character.id, CardFormat.Json).first)
    assertEquals(before, characters.rows(rows.character.id))
  }

  @Test
  fun aCardJsonThatDoesntParseLeavesTheCharacterReadableAndRefusesTheExport() = runTest {
    val rows = maraRows()
    characters.update(rows.character.copy(cardJson = "{not json"))
    val before = characters.rows(rows.character.id)

    assertIs<StoredCharacter.Readable>(library.repository.storedCharacter(rows.character.id).first())
    assertEquals(
      ExportResult.NotSaved(ExportProblem.StoredCardUnreadable),
      library.export(rows.character.id, CardFormat.Json).first,
    )
    assertEquals(before, characters.rows(rows.character.id))
  }

  @Test
  fun anAssetsOtherKeysThatArentAnObjectMakeTheCharacterUnreadable() = runTest {
    val rows = maraRows()
    replaceAssets(rows, rows.assets.first().copy(otherKeys = "[1]"))

    assertUnreadableAndUnchanged(rows)
  }

  @Test
  fun anAssetHashThatIsntOneMakesTheCharacterUnreadable() = runTest {
    val rows = maraRows()
    replaceAssets(rows, rows.assets.first().copy(hash = NOT_A_HASH, uri = null))

    assertUnreadableAndUnchanged(rows)
  }

  @Test
  fun anAvatarHashThatIsntOneMakesTheCharacterUnreadable() = runTest {
    val rows = maraRows()
    characters.update(rows.character.copy(avatarHash = NOT_A_HASH))

    assertUnreadableAndUnchanged(rows)
  }

  @Test
  fun aGreetingOfAKindThisVersionDoesntKnowMakesTheCharacterUnreadable() = runTest {
    val rows = maraRows()
    replaceGreetings(rows, rows.greetings.first().copy(kind = "Farewell"))

    assertUnreadableAndUnchanged(rows)
  }

  @Test
  fun aReadableRowReadsTheSameThroughEveryRead() = runTest {
    val mara = library.importedCharacter(ImporterCorpus.ccv3PngFile)

    assertEquals(StoredCharacter.Readable(mara), library.repository.storedCharacter(mara.id).first())
    assertEquals(StoredCharacter.Readable(mara), CharacterLookup(characters).character(mara.id))
    assertEquals(listOf("First", "Second"), mara.fields.alternateGreetings)
    assertEquals(listOf("sky"), mara.assets.map { it.name })
    assertEquals(listOf("shared"), mara.kept.tags)
  }

  @Test
  fun anImportMatchingAnUnreadableCharacterImportsAsNewWithoutAskingAndLeavesItAsItWas() = runTest {
    val tamsin = library.importedCharacter(ImporterCorpus.charx)
    val damaged = checkNotNull(characters.rows(tamsin.id))
    characters.update(damaged.character.copy(avatarHash = NOT_A_HASH))
    val before = characters.rows(tamsin.id)
    val questions = mutableListOf<AlreadyInLibrary>()

    val result = library.repository.import(listOf(ImporterCorpus.charxUpdated), { question ->
      questions += question
      AlreadyInLibraryAnswer(AlreadyInLibraryChoice.Update)
    }).single()

    val inserted = assertIs<FileImportResult.Imported>(result)
    assertEquals(emptyList(), questions)
    assertEquals(before, characters.rows(tamsin.id))
    assertEquals("Retired.", library.character(inserted.id).fields.description)
  }

  private suspend fun maraRows(): CharacterRows {
    val mara = library.importedCharacter(ImporterCorpus.ccv3PngFile)
    return checkNotNull(characters.rows(mara.id))
  }

  private suspend fun replaceAssets(rows: CharacterRows, first: CharacterAssetEntity) {
    children.deleteAssets(rows.character.id)
    children.insertAssets(listOf(first) + rows.assets.drop(1))
  }

  private suspend fun replaceGreetings(rows: CharacterRows, first: CharacterGreetingEntity) {
    children.deleteGreetings(rows.character.id)
    children.insertGreetings(listOf(first) + rows.greetings.drop(1))
  }

  private suspend fun assertUnreadableAndUnchanged(rows: CharacterRows) {
    val id: Uuid = rows.character.id
    val before = characters.rows(id)
    val unreadable = StoredCharacter.Unreadable(rows.character.name)

    assertEquals(unreadable, library.repository.storedCharacter(id).first())
    assertEquals(unreadable, CharacterLookup(characters).character(id))
    assertEquals(listOf(rows.character.name), library.list().map { it.name })
    assertEquals(
      ExportResult.NotSaved(ExportProblem.StoredCardUnreadable),
      library.export(id, CardFormat.Json).first,
    )
    assertEquals(before, characters.rows(id))
  }
}
