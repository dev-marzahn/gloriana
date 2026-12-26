package dev.marzahn.gloriana.logic.characters

import androidx.room.useReaderConnection
import dev.marzahn.gloriana.logic.favourites.FavouriteKind
import dev.marzahn.gloriana.logic.files.CorpusFile
import dev.marzahn.gloriana.logic.folders.FolderCreateResult
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.storage.RowKey
import dev.marzahn.gloriana.logic.tags.TagCreateResult
import dev.marzahn.gloriana.logic.tags.TagRenameResult
import dev.marzahn.gloriana.logic.tags.storage.ITEM_TAGS_TABLE
import dev.marzahn.gloriana.logic.tags.storage.TAGS_TABLE
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class CharacterTagsLifecycleTest {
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
  fun exportWritesLiveTagsAfterAttachRenameAndDetach() = runTest {
    val character = library.importedCharacter(ImporterCorpus.ccv2Json)
    val initialTags = library.tags.currentTagsOf(LibraryItemKind.Character, character.id)
    val smith = initialTags.first { it.name == "smith" }
    val fantasy = initialTags.first { it.name == "fantasy" }
    val epic = assertIs<TagCreateResult.Created>(library.tags.create("epic")).tag

    library.tags.rename(smith.id, "blacksmith")
    library.tags.detach(LibraryItemKind.Character, character.id, fantasy.id)
    library.tags.attach(LibraryItemKind.Character, character.id, epic.id)

    val (jsonResult, jsonBytes) = library.export(character.id, CardFormat.Json)
    assertIs<ExportResult.Saved>(jsonResult)
    val exportedTags = Json.parseToJsonElement(jsonBytes.decodeToString())
      .jsonObject.getValue("data").jsonObject.getValue("tags").jsonArray.map { it.jsonPrimitive.content }
    assertEquals(listOf("blacksmith", "epic"), exportedTags)

    val (pngResult, pngBytes) = library.export(character.id, CardFormat.Png)
    assertIs<ExportResult.Saved>(pngResult)
    val reimported = library.importedCharacter(CorpusFile("reimported.png", pngBytes))
    assertEquals(listOf("blacksmith", "epic"), reimported.kept.tags)
    assertEquals(
      listOf("blacksmith", "epic"),
      library.tags.currentTagsOf(LibraryItemKind.Character, reimported.id).map { it.name },
    )
  }

  @Test
  fun updatingACharacterFromAFileReplacesItsTagsAndDeletesUnusedTags() = runTest {
    val charA = library.importedCharacter(card("Mira", "ash", listOf("shared", "only-a")))
    val charB = library.importedCharacter(card("Toren", "ash", listOf("shared")))
    val folder =
      assertIs<FolderCreateResult.Created>(library.folders.create(LibraryItemKind.Character, "Keep")).folder
    library.folders.moveItem(LibraryItemKind.Character, charA.id, folder.id)
    library.favourites.setFavourite(FavouriteKind.Character, charA.id, true)

    val onlyAId = library.tags.tags().first().first { it.name == "only-a" }.id
    val sharedId = library.tags.tags().first().first { it.name == "shared" }.id

    val updateResult = library.importOne(
      card("Mira", "ash", listOf("SHARED", "fresh")),
      AlreadyInLibraryChoice.Update,
    )
    assertIs<FileImportResult.Updated>(updateResult)
    assertEquals(charA.id, updateResult.id)

    assertEquals(
      listOf("shared", "fresh"),
      library.tags.currentTagsOf(LibraryItemKind.Character, charA.id).map { it.name },
    )
    assertEquals(listOf("fresh", "shared"), library.tags.tags().first().map { it.name })
    assertEquals(sharedId, library.tags.tags().first().first { it.name == "shared" }.id)
    assertEquals(listOf("shared"), library.tags.currentTagsOf(LibraryItemKind.Character, charB.id).map { it.name })
    assertEquals("fresh shared", tagsTextOf(charA.id))
    assertEquals(folder.id, library.folders.folderOf(LibraryItemKind.Character, charA.id).first())
    assertTrue(library.favourites.isFavourite(FavouriteKind.Character, charA.id).first())

    val tombstones = library.database.tombstoneDao().all()
    assertTrue(tombstones.any { it.entityType == ITEM_TAGS_TABLE && it.rowKey == RowKey.JoinRow(onlyAId, charA.id) })
    assertTrue(tombstones.any { it.entityType == TAGS_TABLE && it.rowKey == RowKey.Row(onlyAId) })
  }

  @Test
  fun deletingACharacterDeletesTagsNoOtherItemCarriesAndKeepsSharedTags() = runTest {
    val charA = library.importedCharacter(card("Mira", "ash", listOf("shared", "only-a")))
    val charB = library.importedCharacter(card("Toren", "ash", listOf("shared")))

    val onlyAId = library.tags.tags().first().first { it.name == "only-a" }.id
    val sharedId = library.tags.tags().first().first { it.name == "shared" }.id

    assertEquals(DeleteResult.Deleted, library.deletes.delete(charA.id, ChatsOfDeletedCharacter.Keep))

    assertEquals(listOf("shared"), library.tags.tags().first().map { it.name })
    assertEquals(listOf("shared"), library.tags.currentTagsOf(LibraryItemKind.Character, charB.id).map { it.name })

    val tombstones = library.database.tombstoneDao().all()
    assertTrue(tombstones.any { it.entityType == ITEM_TAGS_TABLE && it.rowKey == RowKey.JoinRow(sharedId, charA.id) })
    assertTrue(tombstones.any { it.entityType == ITEM_TAGS_TABLE && it.rowKey == RowKey.JoinRow(onlyAId, charA.id) })
    assertTrue(tombstones.any { it.entityType == TAGS_TABLE && it.rowKey == RowKey.Row(onlyAId) })
    assertTrue(tombstones.none { it.entityType == TAGS_TABLE && it.rowKey == RowKey.Row(sharedId) })
  }

  @Test
  fun editingTagsInEditorPreservesTagsAttachedAndRenamedThroughTagRepository() = runTest {
    val character = library.importedCharacter(card("Mira", "ash", listOf("a")))
    val tagA = library.tags.currentTagsOf(LibraryItemKind.Character, character.id).single()
    val tagB = assertIs<TagCreateResult.Created>(library.tags.create("b")).tag
    library.tags.attach(LibraryItemKind.Character, character.id, tagB.id)
    val renamedA = assertIs<TagRenameResult.Renamed>(library.tags.rename(tagA.id, "Alpha")).tag

    val loaded = CharacterDraft.of(library.character(character.id))
    assertEquals("Alpha, b", loaded.tagsText)

    val saved = library.saves.save(character.id, loaded, loaded.copy(tagsText = "${loaded.tagsText}, c"))
    assertIs<CharacterSaveResult.Saved>(saved)

    val live = library.tags.currentTagsOf(LibraryItemKind.Character, character.id)
    assertEquals(listOf("Alpha", "b", "c"), live.map { it.name })
    assertEquals(renamedA.id, live.first { it.name == "Alpha" }.id)
    assertEquals(tagB.id, live.first { it.name == "b" }.id)
    assertEquals("Alpha b c", tagsTextOf(character.id))
  }

  @Test
  fun characterEditorEditPreservesFolderFavouriteAndTagsTextAndPrunesRemovedUnusedTags() = runTest {
    val charA = library.importedCharacter(card("Mira", "ash", listOf("shared", "only-a")))
    val charB = library.importedCharacter(card("Toren", "ash", listOf("shared")))
    val folder =
      assertIs<FolderCreateResult.Created>(library.folders.create(LibraryItemKind.Character, "Keep")).folder
    library.folders.moveItem(LibraryItemKind.Character, charA.id, folder.id)
    library.favourites.setFavourite(FavouriteKind.Character, charA.id, true)
    val onlyAId = library.tags.tags().first().first { it.name == "only-a" }.id

    val loaded = CharacterDraft.of(library.character(charA.id))
    assertIs<CharacterSaveResult.Saved>(
      library.saves.save(charA.id, loaded, loaded.copy(fields = loaded.fields.copy(description = "Updated"))),
    )
    assertEquals(folder.id, library.folders.folderOf(LibraryItemKind.Character, charA.id).first())
    assertTrue(library.favourites.isFavourite(FavouriteKind.Character, charA.id).first())
    assertEquals("only-a shared", tagsTextOf(charA.id))

    val afterDescEdit = CharacterDraft.of(library.character(charA.id))
    assertIs<CharacterSaveResult.Saved>(
      library.saves.save(charA.id, afterDescEdit, afterDescEdit.copy(tagsText = "shared")),
    )
    assertEquals(listOf("shared"), library.tags.currentTagsOf(LibraryItemKind.Character, charA.id).map { it.name })
    assertEquals(listOf("shared"), library.tags.tags().first().map { it.name })
    assertEquals(listOf("shared"), library.tags.currentTagsOf(LibraryItemKind.Character, charB.id).map { it.name })
    assertEquals("shared", tagsTextOf(charA.id))
    assertEquals(folder.id, library.folders.folderOf(LibraryItemKind.Character, charA.id).first())
    assertTrue(library.favourites.isFavourite(FavouriteKind.Character, charA.id).first())
    val tombstones = library.database.tombstoneDao().all()
    assertTrue(tombstones.any { it.entityType == TAGS_TABLE && it.rowKey == RowKey.Row(onlyAId) })
  }

  @Test
  fun tagOrderIsPreservedThroughImportDraftAndExport() = runTest {
    val ordered = listOf("zeta", "Alpha", "middle")
    val character = library.importedCharacter(card("Orin", "ash", ordered))

    assertEquals(ordered, library.tags.currentTagsOf(LibraryItemKind.Character, character.id).map { it.name })
    assertEquals("zeta, Alpha, middle", CharacterDraft.of(library.character(character.id)).tagsText)

    val (jsonResult, jsonBytes) = library.export(character.id, CardFormat.Json)
    assertIs<ExportResult.Saved>(jsonResult)
    val exportedJsonTags = Json.parseToJsonElement(jsonBytes.decodeToString())
      .jsonObject.getValue("data").jsonObject.getValue("tags").jsonArray.map { it.jsonPrimitive.content }
    assertEquals(ordered, exportedJsonTags)

    val (pngResult, pngBytes) = library.export(character.id, CardFormat.Png)
    assertIs<ExportResult.Saved>(pngResult)
    val reimported = library.importedCharacter(CorpusFile("orin.png", pngBytes))
    assertEquals(ordered, library.tags.currentTagsOf(LibraryItemKind.Character, reimported.id).map { it.name })
  }

  private fun card(name: String, creator: String, tags: List<String>): CorpusFile {
    val tagJson = tags.joinToString(",") { "\"$it\"" }
    val json = """{"spec":"chara_card_v3","data":{"name":"$name","creator":"$creator","tags":[$tagJson]}}"""
    return CorpusFile("$name.json", json.toByteArray())
  }

  private suspend fun tagsTextOf(id: Uuid): String =
    library.database.useReaderConnection { connection ->
      connection.usePrepared("SELECT tagsText FROM characters WHERE id = ?") { statement ->
        statement.bindBlob(1, id.toByteArray())
        check(statement.step()) { "Character $id missing" }
        statement.getText(0)
      }
    }
}
