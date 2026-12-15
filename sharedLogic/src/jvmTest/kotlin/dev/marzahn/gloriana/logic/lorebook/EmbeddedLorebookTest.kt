package dev.marzahn.gloriana.logic.lorebook

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryChoice
import dev.marzahn.gloriana.logic.characters.CardFormat
import dev.marzahn.gloriana.logic.characters.CharacterDraft
import dev.marzahn.gloriana.logic.characters.CharacterLibrary
import dev.marzahn.gloriana.logic.characters.CharacterWritePoint
import dev.marzahn.gloriana.logic.characters.FileImportResult
import dev.marzahn.gloriana.logic.characters.ImportFailure
import dev.marzahn.gloriana.logic.characters.KeptLorebooks
import dev.marzahn.gloriana.logic.characters.LorebooksOnUpdate
import dev.marzahn.gloriana.logic.characters.card.CardJsonReader
import dev.marzahn.gloriana.logic.characters.kept
import dev.marzahn.gloriana.logic.files.CorpusFile
import dev.marzahn.gloriana.logic.lorebook.file.CharacterBook
import dev.marzahn.gloriana.logic.storage.StoredJson
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class EmbeddedLorebookTest {
  @TempDir
  lateinit var directory: Path

  private lateinit var lorebooks: LorebookLibrary
  private val characters: CharacterLibrary get() = lorebooks.chats.characters

  @BeforeEach
  fun open() {
    lorebooks = LorebookLibrary(directory)
  }

  @AfterEach
  fun close() = lorebooks.close()

  @Test
  fun importExportAndImportAgainKeepsEveryEntryFieldWithTheFilterOnTheCardsCharacter() = runTest {
    val written = everyFieldLorebook()
    val wren = characters.importedCharacter(cardWith(CharacterBook.write(written, everyFieldNamesCalling("Wren"))))
    val attached = characters.attachedLorebooks(wren.id).single()

    val (_, json) = characters.export(wren.id, CardFormat.Json)
    val again = characters.importedCharacter(CorpusFile("again.json", json))

    assertEquals(written.filteredTo(wren.id).entryFields(), attached.entryFields())
    val bothWrens = written.filteredTo(wren.id, again.id).entryFields()
    assertEquals(bothWrens, characters.attachedLorebooks(again.id).single().entryFields())
    assertEquals(written.name, characters.attachedLorebooks(again.id).single().name)
  }

  @Test
  fun aCharacterImportedWithoutALorebookAttachesNone() = runTest {
    val wren = characters.importedCharacter(cardWith(book = null))

    assertEquals(emptyList(), characters.attachedLorebooks(wren.id))
    assertNull(exportedBook(wren.id))
  }

  @Test
  fun aLibraryFromBeforeLorebooksGetsItsKeptLorebookAttachedOnce() = runTest {
    val book = CharacterBook.write(everyFieldLorebook("Harbor"), everyFieldNamesCalling("Wren"))
    val wren = keptFromBeforeLorebooks(book)

    repeat(2) { keptLorebooksAttachedAtStart() }

    val attached = characters.attachedLorebooks(wren)
    assertEquals(listOf("Harbor"), attached.map { it.name })
    assertEquals(everyFieldLorebook().filteredTo(wren).entryFields(), attached.single().entryFields())
    assertFalse(characters.character(wren).kept.hasEmbeddedLorebook)
    assertFalse("character_book" in storedCardJson(wren))
    assertEquals("Harbor", exportedBookName(wren))
  }

  @Test
  fun aRowWithoutTheLorebookKeyInKeptFieldsStillAttachesItsEmbeddedBook() = runTest {
    val wren = characters.importedCharacter(cardWith(book = null))
    val dao = characters.database.characterDao()
    val character = checkNotNull(dao.rows(wren.id)).character
    dao.update(
      character.copy(
        cardJson = cardJson(book("Harbor", "fog")).toString(),
        keptFields = StoredJson.encodeToString(CardJsonReader.keptFields(cardJson(book = null))),
      ),
    )
    assertFalse(characters.character(wren.id).kept.hasEmbeddedLorebook)

    keptLorebooksAttachedAtStart()

    assertEquals(listOf("Harbor"), characters.attachedLorebooks(wren.id).map { it.name })
    assertFalse("character_book" in storedCardJson(wren.id))
  }

  @Test
  fun updateBeforeTheStartTaskAttachesTheKeptLorebookBesideTheFiles() = runTest {
    val wren = keptFromBeforeLorebooks(book("Harbor", "fog"))

    updated(cardWith(book("Tides", "moon")))

    assertEquals(listOf("Tides", "Harbor"), characters.attachedLorebooks(wren).map { it.name })
    assertFalse("character_book" in storedCardJson(wren))
  }

  @Test
  fun askingAboutAnUpdateCountsTheKeptLorebookAndWritesNothingOnCancel() = runTest {
    val wren = keptFromBeforeLorebooks(book("Harbor", "fog"))
    val cardBefore = storedCardJson(wren)
    var asked: LorebooksOnUpdate? = null

    val results = characters.repository.import(
      listOf(cardWith(book("Harbor", "tide"))),
      alreadyInLibrary = { question ->
        asked = question.lorebooks
        AlreadyInLibraryAnswer(AlreadyInLibraryChoice.Cancel)
      },
    )

    assertEquals(listOf<FileImportResult>(FileImportResult.LeftOut), results)
    assertEquals(LorebooksOnUpdate.FileRefreshes("Harbor"), asked)
    assertEquals(cardBefore, storedCardJson(wren))
    assertEquals(emptyList(), characters.attachedLorebooks(wren))
  }

  @Test
  fun anUpdateThatCannotSaveFailsOnlyItsFileAndKeepsTheKeptLorebookInTheCard() = runTest {
    val wren = keptFromBeforeLorebooks(book("Harbor", "fog"))
    val cardBefore = storedCardJson(wren)
    lorebooks.chats.faults.failing = CharacterWritePoint.UpdateRowWritten

    val results = characters.repository.import(
      listOf(cardWith(book("Harbor", "tide")), cardWith(book = null, name = "Ash")),
      alreadyInLibrary = { AlreadyInLibraryAnswer(AlreadyInLibraryChoice.Update) },
    )

    assertEquals(FileImportResult.Failed(ImportFailure.CouldNotSave), results.first())
    assertIs<FileImportResult.Imported>(results.last())
    assertEquals(cardBefore, storedCardJson(wren))
    assertEquals(emptyList(), characters.attachedLorebooks(wren))
  }

  @Test
  fun updateBeforeTheStartTaskRefreshesTheKeptLorebookOfTheSameName() = runTest {
    val wren = keptFromBeforeLorebooks(book("Harbor", "fog"))

    updated(cardWith(book("Harbor", "tide")))

    val attached = characters.attachedLorebooks(wren).single()
    assertEquals(listOf(listOf("tide")), attached.entryFields().map { it.keys })
  }

  @Test
  fun updateKeepsTheAttachedLorebooksAndAttachesTheFilesBesideThem() = runTest {
    val wren = characters.importedCharacter(cardWith(book("Harbor", "fog")))

    updated(cardWith(book("Tides", "moon")))

    assertEquals(listOf("Tides", "Harbor"), characters.attachedLorebooks(wren.id).map { it.name })
    assertEquals("Tides", exportedBookName(wren.id))
  }

  @Test
  fun updateWithAFileWithoutALorebookAttachesNoneAndKeepsTheExportedOne() = runTest {
    val wren = characters.importedCharacter(cardWith(book("Harbor", "fog")))

    updated(cardWith(book = null))

    assertEquals(listOf("Harbor"), characters.attachedLorebooks(wren.id).map { it.name })
    assertEquals("Harbor", exportedBookName(wren.id))
  }

  @Test
  fun updateReplacesTheEntriesOfTheSameNamedLorebookAndAttachesNoSecond() = runTest {
    val wren = characters.importedCharacter(cardWith(book("Harbor", "fog")))
    val before = characters.attachedLorebooks(wren.id).single()

    updated(cardWith(book(" Harbor\n", "tide")))

    val after = characters.attachedLorebooks(wren.id).single()
    assertEquals(before.id, after.id)
    assertEquals(before.entries.map { it.id }, after.entries.map { it.id })
    assertEquals("Harbor", after.name)
    assertEquals(listOf(listOf("tide")), after.entryFields().map { it.keys })
  }

  @Test
  fun withSeveralSameNamedLorebooksUpdateReplacesTheOneAttachedLast() = runTest {
    val wren = characters.importedCharacter(cardWith(book("Harbor", "fog")))
    val first = characters.attachedLorebooks(wren.id).single()
    val second = lorebooks.created(lorebook("Harbor"))
    assertEquals(AttachResult.Attached, lorebooks.repository.attach(second.id, AttachTarget.Character(wren.id)))

    updated(cardWith(book("Harbor", "tide")))

    val attached = characters.attachedLorebooks(wren.id).associateBy { it.id }
    assertEquals(setOf(first.id, second.id), attached.keys)
    assertEquals(listOf(listOf("tide")), attached.getValue(second.id).entryFields().map { it.keys })
    assertEquals(listOf(listOf("fog")), attached.getValue(first.id).entryFields().map { it.keys })
  }

  @Test
  fun aSameNamedLorebookAttachedOnlyElsewhereIsNotReplaced() = runTest {
    val wren = characters.importedCharacter(cardWith(book = null))
    val other = characters.importedCharacter(cardWith(book("Harbor", "fog"), name = "Ash"))
    val elsewhere = characters.attachedLorebooks(other.id).single()

    updated(cardWith(book("Harbor", "tide")))

    val attached = characters.attachedLorebooks(wren.id).single()
    assertFalse(attached.id == elsewhere.id)
    assertEquals(listOf(listOf("tide")), attached.entryFields().map { it.keys })
    assertEquals(listOf(listOf("fog")), lorebooks.stored(elsewhere.id)?.entryFields()?.map { it.keys })
  }

  @Test
  fun exportEmbedsTheLorebookTheUserPicked() = runTest {
    val wren = characters.importedCharacter(cardWith(book("Harbor", "fog")))
    val picked = lorebooks.created(lorebook("Lighthouse"))
    lorebooks.repository.attach(picked.id, AttachTarget.Character(wren.id))

    assertEquals(AttachResult.Attached, lorebooks.cards.pick(picked.id, wren.id))
    updated(cardWith(book("Tides", "moon")))

    assertEquals("Lighthouse", exportedBookName(wren.id))
  }

  @Test
  fun noneSavedWithTheCharacterEmbedsNoLorebookThroughLaterEditsAndUpdates() = runTest {
    val wren = characters.importedCharacter(cardWith(book("Harbor", "fog")))
    val loaded = CharacterDraft.of(wren)
    val none = CharacterLorebookChanges(cardPick = CardPickChange.None)
    characters.saves.save(wren.id, loaded, loaded, none)

    characters.saves.save(wren.id, loaded, loaded.copy(fields = loaded.fields.copy(personality = "Warm")))
    updated(cardWith(book("Tides", "moon")))

    assertNull(exportedBook(wren.id))
  }

  @Test
  fun aLorebookAttachedAndPickedInTheCharactersSaveIsExported() = runTest {
    val wren = characters.importedCharacter(cardWith(book("Harbor", "fog")))
    val picked = lorebooks.created(lorebook("Lighthouse"))
    val loaded = CharacterDraft.of(wren)

    characters.saves.save(
      wren.id,
      loaded,
      loaded,
      CharacterLorebookChanges(AttachChanges(attached = setOf(picked.id)), CardPickChange.Picked(picked.id)),
    )

    assertEquals("Lighthouse", exportedBookName(wren.id))
  }

  private suspend fun updated(file: CorpusFile) {
    assertIs<FileImportResult.Updated>(characters.importOne(file, AlreadyInLibraryChoice.Update))
  }

  private suspend fun keptFromBeforeLorebooks(book: JsonObject): Uuid {
    val wren = characters.importedCharacter(cardWith(book = null))
    val heldCard = cardJson(book)
    val dao = characters.database.characterDao()
    val character = checkNotNull(dao.rows(wren.id)).character
    dao.update(
      character.copy(
        cardJson = heldCard.toString(),
        keptFields = StoredJson.encodeToString(CardJsonReader.keptFields(heldCard)),
      ),
    )
    assertTrue(characters.character(wren.id).kept.hasEmbeddedLorebook)
    return wren.id
  }

  private suspend fun storedCardJson(id: Uuid): String =
    checkNotNull(characters.database.characterDao().rows(id)).character.cardJson

  private suspend fun keptLorebooksAttachedAtStart() =
    KeptLorebooks(characters.database.characterDao(), characters.writes, nothingLogged).attachAll()

  private suspend fun exportedBookName(id: Uuid): String? = exportedBook(id)?.get("name")?.jsonPrimitive?.content

  private suspend fun exportedBook(id: Uuid): JsonObject? {
    val (_, json) = characters.export(id, CardFormat.Json)
    val data = Json.parseToJsonElement(json.decodeToString()).jsonObject.getValue("data").jsonObject
    return data["character_book"]?.jsonObject
  }
}

private val nothingLogged = ProblemLog { message, cause -> throw AssertionError("Logged: $message", cause) }

private fun book(name: String, key: String) = buildJsonObject {
  put("name", name)
  put("entries", Json.parseToJsonElement("""[{"keys": ["$key"], "content": "About $key."}]"""))
}

private fun cardJson(book: JsonObject?, name: String = "Wren") = buildJsonObject {
  put("spec", "chara_card_v3")
  put("spec_version", "3.0")
  put(
    "data",
    buildJsonObject {
      put("name", name)
      put("creator", "keeper")
      put("description", "A lighthouse keeper.")
      book?.let { put("character_book", it) }
    },
  )
}

private fun cardWith(book: JsonObject?, name: String = "Wren") =
  CorpusFile("${name.lowercase()}.json", cardJson(book, name).toString().encodeToByteArray())
