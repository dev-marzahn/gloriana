package dev.marzahn.gloriana.logic.lorebook.file

import dev.marzahn.gloriana.logic.characters.storage.CharacterNameRow
import dev.marzahn.gloriana.logic.lorebook.CharacterFilter
import dev.marzahn.gloriana.logic.lorebook.EntryPosition
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookEntry
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.logic.lorebook.entryFields
import dev.marzahn.gloriana.logic.lorebook.everyFieldLorebook
import dev.marzahn.gloriana.logic.lorebook.everyFieldNames
import dev.marzahn.gloriana.logic.lorebook.withExtras
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs

class LorebookFilesTest {
  @Test
  fun worldInfoReadsBackEveryEntryFieldItWrites() {
    val lorebook = everyFieldLorebook()
      .withExtras(FileExtras.WorldInfo, "future" to "kept", "worldNote" to "kept too")

    val again = readWorldInfo(LorebookJson.write(lorebook, everyFieldNames), "Fallback")

    assertEquals(lorebook.entryFields(), again.entryFields())
    assertEquals(lorebook.extra, again.extra)
    assertEquals(lorebook.name, again.name)
  }

  @Test
  fun aCardBookReadsBackEveryEntryFieldItWrites() {
    val lorebook = everyFieldLorebook()

    val again = readCardBook(CharacterBook.write(lorebook, everyFieldNames))

    assertEquals(lorebook.entryFields(), again.entryFields())
    assertEquals(lorebook.name, again.name)
  }

  @Test
  fun aCardBookKeepsTheKeysGlorianaDoesNotRead() {
    val written = CharacterBook.write(readCardBook(bookWithOtherKeys), everyFieldNames)

    assertEquals("3", written.getValue("scan_depth").toString())
    val entry = written.getValue("entries").jsonArray.single().jsonObject
    assertEquals("5", entry.getValue("priority").toString())
    assertEquals("""{"x":1}""", entry.getValue("extensions").jsonObject.getValue("other_app").toString())
  }

  @Test
  fun keysKeptFromACardBookStayOutOfWorldInfo() {
    val worldInfo = Json.parseToJsonElement(LorebookJson.write(readCardBook(bookWithOtherKeys), everyFieldNames))
      .jsonObject

    assertFalse("scan_depth" in worldInfo)
    val entry = worldInfo.getValue("entries").jsonObject.values.single().jsonObject
    assertFalse("priority" in entry)
    assertFalse("other_app" in entry)
  }

  @Test
  fun keysKeptFromWorldInfoStayOutOfACardBook() {
    val lorebook = everyFieldLorebook().withExtras(FileExtras.WorldInfo, "future" to "kept", "worldNote" to "kept")

    val book = CharacterBook.write(lorebook, everyFieldNames)

    assertFalse("worldNote" in book)
    val entries = book.getValue("entries").jsonArray.map { it.jsonObject }
    assertFalse(entries.any { "future" in it || "future" in it.getValue("extensions").jsonObject })
  }

  @Test
  fun aCardBookWithoutANameIsNamedAfterItsCharacter() {
    val lorebook = readCardBook(JsonObject(emptyMap()))

    assertEquals("Wren's Lorebook", lorebook.name)
  }

  @Test
  fun aCardEntryFromAnotherAppReadsItsPositionAndMemo() {
    val book = Json.parseToJsonElement(
      """{"entries": [{"keys": ["a"], "comment": "Note", "position": "after_char"}]}""",
    ).jsonObject

    val fields = readCardBook(book).entryFields().single()

    assertEquals(EntryPosition.AfterCharacter, fields.position)
    assertEquals(true, fields.addMemo)
  }

  @Test
  fun worldInfoEntriesFollowTheirDisplayOrder() {
    val text = """{"entries": {"0": {"uid": 0, "key": ["b"], "displayIndex": 1},
      "1": {"uid": 1, "key": ["a"], "displayIndex": 0}}, "originalData": {"name": "stale"}}"""

    val lorebook = readWorldInfo(text, "World")

    assertEquals(listOf(listOf("a"), listOf("b")), lorebook.entryFields().map { it.keys })
    assertEquals("World", lorebook.name)
    assertEquals(JsonObject(emptyMap()), lorebook.extra)
  }

  @Test
  fun aFilterFileNameMatchesTheStoredNameOrTheExportName() {
    val filter = worldInfoFilter(""""names": [" Ada ", "Mira_ the bold"], "tags": ["Sailor "], "isExclude": true""")

    assertEquals(CharacterFilter(listOf(ada.id, mira.id), listOf("Sailor "), exclude = true), filter)
  }

  @Test
  fun aFilterFileNameWithoutACharacterIsDropped() {
    val filter = worldInfoFilter(""""names": ["Nobody", "ada"]""")

    assertEquals(CharacterFilter(), filter)
  }

  @Test
  fun aFilterFileNameSharedByCharactersPicksEachOfThem() {
    val filter = worldInfoFilter(""""names": ["Ada"]""", library + otherAda)

    assertEquals(listOf(ada.id, otherAda.id), filter.characterIds)
  }

  @Test
  fun aCardFilterIsReadFromTheEntryExtensions() {
    val book = Json.parseToJsonElement(
      """{"entries": [{"keys": ["a"], "extensions": {"character_filter": {"names": ["Ada"], "tags": ["x"]}}}]}""",
    ).jsonObject

    val fields = CharacterBook.read(book, "Wren", UuidV7IdFactory, CharacterFileNames(library)).entryFields().single()

    assertEquals(CharacterFilter(listOf(ada.id), listOf("x")), fields.characterFilter)
  }

  @Test
  fun anExportedFilterNamesItsCharactersAsTheirExportFileNames() {
    val filtered = filteredLorebook(CharacterFilter(listOf(mira.id, ada.id), listOf("Sailor "), exclude = true))

    val worldInfo = Json.parseToJsonElement(LorebookJson.write(filtered, CharacterFileNames(library))).jsonObject
    val card = CharacterBook.write(filtered, CharacterFileNames(library))

    val expected = """{"isExclude":true,"names":["Mira_ the bold","Ada"],"tags":["Sailor "]}"""
    val worldEntry = worldInfo.getValue("entries").jsonObject.values.single().jsonObject
    assertEquals(expected, worldEntry.getValue("characterFilter").toString())
    val cardEntry = card.getValue("entries").jsonArray.single().jsonObject
    assertEquals(expected, cardEntry.getValue("extensions").jsonObject.getValue("character_filter").toString())
  }

  private fun worldInfoFilter(filter: String, characters: List<CharacterNameRow> = library): CharacterFilter {
    val text = """{"entries": {"0": {"uid": 0, "key": ["a"], "characterFilter": {$filter}}}}"""
    val read = LorebookJson.read(text, "World", UuidV7IdFactory, CharacterFileNames(characters))
    return assertIs<LorebookFileRead.Read>(read).lorebook.entryFields().single().characterFilter
  }

  private fun filteredLorebook(filter: CharacterFilter) = Lorebook(
    id = UuidV7IdFactory.newId(),
    name = "Filtered",
    global = false,
    entries = listOf(
      LorebookEntry(UuidV7IdFactory.newId(), LorebookEntryFields(keys = listOf("a"), characterFilter = filter)),
    ),
  )

  private fun readCardBook(book: JsonObject): Lorebook =
    CharacterBook.read(book, "Wren", UuidV7IdFactory, everyFieldNames)

  private fun readWorldInfo(text: String, fallbackName: String): Lorebook =
    assertIs<LorebookFileRead.Read>(LorebookJson.read(text, fallbackName, UuidV7IdFactory, everyFieldNames)).lorebook
}

private val ada = CharacterNameRow(UuidV7IdFactory.newId(), "Ada")
private val mira = CharacterNameRow(UuidV7IdFactory.newId(), "Mira: the bold")
private val otherAda = CharacterNameRow(UuidV7IdFactory.newId(), "Ada")
private val library = listOf(ada, mira)

private val bookWithOtherKeys = Json.parseToJsonElement(
  """
  {"name": "Lore", "scan_depth": 3, "entries": [
    {"keys": ["a"], "content": "A", "priority": 5, "extensions": {"other_app": {"x": 1}}}
  ]}
  """,
).jsonObject
