package dev.marzahn.gloriana.logic.tags

import androidx.room.useReaderConnection
import dev.marzahn.gloriana.logic.characters.CharacterLibrary
import dev.marzahn.gloriana.logic.characters.ImporterCorpus
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.favourites.FavouriteKind
import dev.marzahn.gloriana.logic.folders.FolderCreateResult
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookDeleteResult
import dev.marzahn.gloriana.logic.lorebook.LorebookLibrary
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookWrites
import dev.marzahn.gloriana.logic.personas.PersonaFields
import dev.marzahn.gloriana.logic.personas.storage.PersonaWrites
import dev.marzahn.gloriana.logic.presets.PresetSaveResult
import dev.marzahn.gloriana.logic.presets.storage.DecodedPreset
import dev.marzahn.gloriana.logic.presets.storage.PresetWrites
import dev.marzahn.gloriana.logic.storage.RowKey
import dev.marzahn.gloriana.logic.storage.SaveStep
import dev.marzahn.gloriana.logic.storage.Tombstones
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.storage.libraryItemTables
import dev.marzahn.gloriana.logic.storage.lorebookLinkRemoval
import dev.marzahn.gloriana.logic.tags.storage.ITEM_TAGS_TABLE
import dev.marzahn.gloriana.logic.tags.storage.TAGS_TABLE
import dev.marzahn.gloriana.logic.tags.storage.TagWrites
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class TagRepositoryTest {
  @TempDir
  lateinit var directory: Path

  private lateinit var library: CharacterLibrary
  private lateinit var tagWrites: TagWrites
  private lateinit var personaWrites: PersonaWrites
  private lateinit var lorebookWrites: LorebookWrites
  private lateinit var presetWrites: PresetWrites

  @BeforeEach
  fun open() {
    library = CharacterLibrary(directory)
    val db = library.database
    val tables = db.libraryItemTables()
    val tombstones = Tombstones(db, library.updatedAt)
    tagWrites = TagWrites(db, db.tagDao(), tables, UuidV7IdFactory, library.updatedAt, tombstones)
    personaWrites = PersonaWrites(
      db,
      db.personaDao(),
      UuidV7IdFactory,
      library.updatedAt,
      tombstones,
      db.lorebookLinkRemoval(library.updatedAt),
      Faults.None,
      tagWrites,
    )
    lorebookWrites = LorebookWrites(
      db,
      db.lorebookDao(),
      db.lorebookAttachmentDao(),
      db.lorebookTimedStateDao(),
      library.updatedAt,
      Faults.None,
      tagWrites,
    )
    presetWrites = PresetWrites(
      db,
      db.presetDao(),
      UuidV7IdFactory,
      library.updatedAt,
      tombstones,
      Faults.None,
      tagWrites,
    )
  }

  @AfterEach
  fun close() = library.close()

  @Test
  fun createTrimsRefusesBlankAndRefusesCaseInsensitiveDuplicates() = runTest {
    assertEquals(TagCreateResult.EmptyName, library.tags.create("   "))
    val created = assertIs<TagCreateResult.Created>(library.tags.create("  Fantasy  ")).tag
    assertEquals("Fantasy", created.name)
    assertEquals(TagCreateResult.NameTaken, library.tags.create("fantasy"))
    assertEquals(TagCreateResult.NameTaken, library.tags.create("FANTASY"))
    assertEquals(listOf(created), library.tags.tags().first())
  }

  @Test
  fun findOrCreateReusesExistingTagIgnoringCase() = runTest {
    assertEquals(TagFindOrCreateResult.EmptyName, library.tags.findOrCreate("  \t "))
    val first = assertIs<TagFindOrCreateResult.Found>(library.tags.findOrCreate("Sci-Fi")).tag
    val second = assertIs<TagFindOrCreateResult.Found>(library.tags.findOrCreate("sci-fi")).tag
    assertEquals(first, second)
  }

  @Test
  fun tagsAttachAcrossAllFourKindsAndMaintainDenormalisedTagsText() = runTest {
    val character = library.importedCharacter(ImporterCorpus.ccv3Json)
    val personaId = UuidV7IdFactory.newId()
    personaWrites.insert(personaId, PersonaFields(name = "Aria"), SaveStep.None, folderId = null)
    val lorebookId = UuidV7IdFactory.newId()
    lorebookWrites.insert(
      Lorebook(lorebookId, name = "Atlas", global = false, entries = emptyList()),
      folderId = null,
    )
    val presetId = presetWrites.insertShipped()

    val dark = assertIs<TagCreateResult.Created>(library.tags.create("Dark")).tag
    val cozy = assertIs<TagCreateResult.Created>(library.tags.create("Cozy")).tag

    assertEquals(TagAttachResult.Attached, library.tags.attach(LibraryItemKind.Character, character.id, dark.id))
    assertEquals(TagAttachResult.Attached, library.tags.attach(LibraryItemKind.Character, character.id, cozy.id))
    assertEquals(TagAttachResult.Attached, library.tags.attach(LibraryItemKind.Persona, personaId, dark.id))
    assertEquals(TagAttachResult.Attached, library.tags.attach(LibraryItemKind.Lorebook, lorebookId, cozy.id))
    assertEquals(TagAttachResult.Attached, library.tags.attach(LibraryItemKind.Preset, presetId, dark.id))

    assertEquals(
      listOf("maps", "Dark", "Cozy"),
      library.tags.tagsOf(LibraryItemKind.Character, character.id).first().map { it.name },
    )
    assertEquals(listOf(dark), library.tags.tagsOf(LibraryItemKind.Persona, personaId).first())
    assertEquals(listOf(cozy), library.tags.tagsOf(LibraryItemKind.Lorebook, lorebookId).first())
    assertEquals(listOf(dark), library.tags.tagsOf(LibraryItemKind.Preset, presetId).first())

    assertEquals("Cozy Dark maps", tagsTextOf("characters", character.id))
    assertEquals("Dark", tagsTextOf("personas", personaId))
    assertEquals("Cozy", tagsTextOf("lorebooks", lorebookId))

    assertEquals(
      TagAttachResult.ItemGone,
      library.tags.attach(LibraryItemKind.Character, UuidV7IdFactory.newId(), dark.id),
    )
    assertEquals(
      TagAttachResult.TagGone,
      library.tags.attach(LibraryItemKind.Character, character.id, UuidV7IdFactory.newId()),
    )
  }

  @Test
  fun renameRewritesDenormalisedTagsTextAndAllowsCasingChange() = runTest {
    val character = library.importedCharacter(ImporterCorpus.ccv3Json)
    val personaId = UuidV7IdFactory.newId()
    personaWrites.insert(personaId, PersonaFields(name = "Aria"), SaveStep.None, folderId = null)
    val dark = assertIs<TagCreateResult.Created>(library.tags.create("dark")).tag
    val light = assertIs<TagCreateResult.Created>(library.tags.create("light")).tag

    library.tags.attach(LibraryItemKind.Character, character.id, dark.id)
    library.tags.attach(LibraryItemKind.Persona, personaId, dark.id)

    assertEquals(TagRenameResult.EmptyName, library.tags.rename(dark.id, "  "))
    assertEquals(TagRenameResult.NameTaken, library.tags.rename(dark.id, "LIGHT"))
    assertEquals(TagRenameResult.Gone, library.tags.rename(UuidV7IdFactory.newId(), "Other"))

    val cased = assertIs<TagRenameResult.Renamed>(library.tags.rename(dark.id, "Dark")).tag
    assertEquals("Dark", cased.name)
    assertEquals("Dark maps", tagsTextOf("characters", character.id))
    assertEquals("Dark", tagsTextOf("personas", personaId))

    val renamed = assertIs<TagRenameResult.Renamed>(library.tags.rename(dark.id, "Grim")).tag
    assertEquals("Grim", renamed.name)
    assertEquals("Grim maps", tagsTextOf("characters", character.id))
    assertEquals("Grim", tagsTextOf("personas", personaId))
    assertEquals(light, library.tags.tags().first().first { it.id == light.id })
  }

  @Test
  fun detachAndDeleteRecordTombstonesAndUpdateTagsText() = runTest {
    val personaId = UuidV7IdFactory.newId()
    personaWrites.insert(personaId, PersonaFields(name = "Aria"), SaveStep.None, folderId = null)
    val alpha = assertIs<TagCreateResult.Created>(library.tags.create("Alpha")).tag
    val beta = assertIs<TagCreateResult.Created>(library.tags.create("Beta")).tag
    library.tags.setTagIds(LibraryItemKind.Persona, personaId, setOf(alpha.id, beta.id))
    assertEquals("Alpha Beta", tagsTextOf("personas", personaId))

    assertTrue(library.tags.detach(LibraryItemKind.Persona, personaId, alpha.id))
    assertFalse(library.tags.detach(LibraryItemKind.Persona, personaId, alpha.id))
    assertEquals("Beta", tagsTextOf("personas", personaId))

    assertTrue(library.tags.delete(beta.id))
    assertFalse(library.tags.delete(beta.id))
    assertEquals("", tagsTextOf("personas", personaId))

    val tombstones = library.database.tombstoneDao().all()
    assertTrue(tombstones.any { it.entityType == ITEM_TAGS_TABLE && it.rowKey == RowKey.JoinRow(alpha.id, personaId) })
    assertTrue(tombstones.any { it.entityType == ITEM_TAGS_TABLE && it.rowKey == RowKey.JoinRow(beta.id, personaId) })
    assertTrue(tombstones.any { it.entityType == TAGS_TABLE && it.rowKey == RowKey.Row(beta.id) })
  }

  @Test
  fun deletingNonCharacterItemTombstonesJoinRowsAndPrunesUnusedTags() = runTest {
    val personaId = UuidV7IdFactory.newId()
    personaWrites.insert(personaId, PersonaFields(name = "Aria"), SaveStep.None, folderId = null)
    val lorebookId = UuidV7IdFactory.newId()
    lorebookWrites.insert(
      Lorebook(lorebookId, name = "Atlas", global = false, entries = emptyList()),
      folderId = null,
    )

    val shared = assertIs<TagCreateResult.Created>(library.tags.create("Shared")).tag
    val onlyLorebook = assertIs<TagCreateResult.Created>(library.tags.create("OnlyLorebook")).tag
    library.tags.attach(LibraryItemKind.Persona, personaId, shared.id)
    library.tags.attach(LibraryItemKind.Lorebook, lorebookId, shared.id)
    library.tags.attach(LibraryItemKind.Lorebook, lorebookId, onlyLorebook.id)

    assertTrue(lorebookWrites.delete(lorebookId))

    assertEquals(listOf(shared), library.tags.tags().first())
    val tombstones = library.database.tombstoneDao().all()
    assertTrue(
      tombstones.any { it.entityType == ITEM_TAGS_TABLE && it.rowKey == RowKey.JoinRow(shared.id, lorebookId) },
    )
    assertTrue(
      tombstones.any { it.entityType == ITEM_TAGS_TABLE && it.rowKey == RowKey.JoinRow(onlyLorebook.id, lorebookId) },
    )
    assertTrue(tombstones.any { it.entityType == TAGS_TABLE && it.rowKey == RowKey.Row(onlyLorebook.id) })
  }

  @Test
  fun deletingALorebookThroughLorebookLibraryPrunesItsUnusedTags() = runTest {
    LorebookLibrary(directory.resolve("lorebooks")).use { lorebooks ->
      val db = lorebooks.database
      val tables = db.libraryItemTables()
      val clock = lorebooks.chats.characters.updatedAt
      val writes = TagWrites(db, db.tagDao(), tables, UuidV7IdFactory, clock, Tombstones(db, clock))
      val tags = TagRepository(db.tagDao(), writes)
      val book = lorebooks.created()
      val tag = assertIs<TagCreateResult.Created>(tags.create("World")).tag
      tags.attach(LibraryItemKind.Lorebook, book.id, tag.id)

      assertEquals(LorebookDeleteResult.Deleted, lorebooks.repository.delete(book.id))

      assertEquals(emptyList(), tags.currentTagsOf(LibraryItemKind.Lorebook, book.id))
      assertEquals(emptyList(), tags.tags().first())
    }
  }

  @Test
  fun deletingPersonaOrPresetTombstonesJoinRowsAndPrunesUnusedTags() = runTest {
    val personaId = UuidV7IdFactory.newId()
    personaWrites.insert(personaId, PersonaFields(name = "Aria"), SaveStep.None, folderId = null)
    val presetId = presetWrites.insertShipped()
    val keptLorebookId = UuidV7IdFactory.newId()
    lorebookWrites.insert(
      Lorebook(keptLorebookId, name = "Atlas", global = false, entries = emptyList()),
      folderId = null,
    )

    val shared = assertIs<TagCreateResult.Created>(library.tags.create("Shared")).tag
    val onlyPersona = assertIs<TagCreateResult.Created>(library.tags.create("OnlyPersona")).tag
    val onlyPreset = assertIs<TagCreateResult.Created>(library.tags.create("OnlyPreset")).tag

    library.tags.attach(LibraryItemKind.Lorebook, keptLorebookId, shared.id)
    library.tags.attach(LibraryItemKind.Persona, personaId, shared.id)
    library.tags.attach(LibraryItemKind.Persona, personaId, onlyPersona.id)
    library.tags.attach(LibraryItemKind.Preset, presetId, shared.id)
    library.tags.attach(LibraryItemKind.Preset, presetId, onlyPreset.id)

    personaWrites.removeAfterChatsMoved(personaId)
    presetWrites.removeAfterChatsMoved(presetId)

    assertEquals(listOf(shared), library.tags.tags().first())
    val tombstones = library.database.tombstoneDao().all()
    assertTrue(
      tombstones.any { it.entityType == ITEM_TAGS_TABLE && it.rowKey == RowKey.JoinRow(onlyPersona.id, personaId) },
    )
    assertTrue(tombstones.any { it.entityType == TAGS_TABLE && it.rowKey == RowKey.Row(onlyPersona.id) })
    assertTrue(
      tombstones.any { it.entityType == ITEM_TAGS_TABLE && it.rowKey == RowKey.JoinRow(onlyPreset.id, presetId) },
    )
    assertTrue(tombstones.any { it.entityType == TAGS_TABLE && it.rowKey == RowKey.Row(onlyPreset.id) })
    assertTrue(tombstones.none { it.entityType == TAGS_TABLE && it.rowKey == RowKey.Row(shared.id) })
  }

  @Test
  fun updatingPersonaOrLorebookPreservesFolderFavouriteAndTagsText() = runTest {
    val personaFolder =
      assertIs<FolderCreateResult.Created>(library.folders.create(LibraryItemKind.Persona, "Keep")).folder
    val lorebookFolder =
      assertIs<FolderCreateResult.Created>(library.folders.create(LibraryItemKind.Lorebook, "Keep")).folder
    val tag = assertIs<TagCreateResult.Created>(library.tags.create("Pinned")).tag

    val personaId = UuidV7IdFactory.newId()
    personaWrites.insert(personaId, PersonaFields(name = "Aria"), SaveStep.None, folderId = null)
    library.folders.moveItem(LibraryItemKind.Persona, personaId, personaFolder.id)
    library.favourites.setFavourite(FavouriteKind.Persona, personaId, true)
    library.tags.attach(LibraryItemKind.Persona, personaId, tag.id)

    val lorebookId = UuidV7IdFactory.newId()
    lorebookWrites.insert(
      Lorebook(lorebookId, name = "Atlas", global = false, entries = emptyList()),
      folderId = null,
    )
    library.folders.moveItem(LibraryItemKind.Lorebook, lorebookId, lorebookFolder.id)
    library.favourites.setFavourite(FavouriteKind.Lorebook, lorebookId, true)
    library.tags.attach(LibraryItemKind.Lorebook, lorebookId, tag.id)

    personaWrites.update(personaId, PersonaFields(name = "Aria Edited"), SaveStep.None)
    lorebookWrites.update(Lorebook(lorebookId, name = "Atlas Edited", global = true, entries = emptyList()))

    assertEquals(personaFolder.id, library.folders.folderOf(LibraryItemKind.Persona, personaId).first())
    assertTrue(library.favourites.isFavourite(FavouriteKind.Persona, personaId).first())
    assertEquals("Pinned", tagsTextOf("personas", personaId))

    assertEquals(lorebookFolder.id, library.folders.folderOf(LibraryItemKind.Lorebook, lorebookId).first())
    assertTrue(library.favourites.isFavourite(FavouriteKind.Lorebook, lorebookId).first())
    assertEquals("Pinned", tagsTextOf("lorebooks", lorebookId))
  }

  @Test
  fun updatingPresetPreservesFolderAndTags() = runTest {
    val presetFolder =
      assertIs<FolderCreateResult.Created>(library.folders.create(LibraryItemKind.Preset, "Keep")).folder
    val tag = assertIs<TagCreateResult.Created>(library.tags.create("Pinned")).tag
    val presetId = presetWrites.insertShipped()
    library.folders.moveItem(LibraryItemKind.Preset, presetId, presetFolder.id)
    library.tags.attach(LibraryItemKind.Preset, presetId, tag.id)

    val stored = assertIs<DecodedPreset.Readable>(library.database.presetDao().rows(presetId)?.decoded())
      .preset
      .copy(tags = presetWrites.observeTagNames(presetId).first())
    assertEquals(PresetSaveResult.Saved, presetWrites.save(stored.copy(name = "Edited Preset")))

    assertEquals(presetFolder.id, library.folders.folderOf(LibraryItemKind.Preset, presetId).first())
    assertEquals(listOf(tag), library.tags.currentTagsOf(LibraryItemKind.Preset, presetId))
  }

  @Test
  fun detachingOrSettingTagIdsKeepsUnusedTagsWhileReplaceAndDeletePruneThem() = runTest {
    val personaId = UuidV7IdFactory.newId()
    personaWrites.insert(personaId, PersonaFields(name = "Aria"), SaveStep.None, folderId = null)
    val detached = assertIs<TagCreateResult.Created>(library.tags.create("Detached")).tag
    val cleared = assertIs<TagCreateResult.Created>(library.tags.create("Cleared")).tag
    val replaced = assertIs<TagCreateResult.Created>(library.tags.create("Replaced")).tag
    val keptOnItem = assertIs<TagCreateResult.Created>(library.tags.create("KeptOnItem")).tag

    library.tags.setTagIds(
      LibraryItemKind.Persona,
      personaId,
      setOf(detached.id, cleared.id, replaced.id, keptOnItem.id),
    )

    assertTrue(library.tags.detach(LibraryItemKind.Persona, personaId, detached.id))
    assertEquals(
      TagAttachResult.Attached,
      library.tags.setTagIds(LibraryItemKind.Persona, personaId, setOf(replaced.id, keptOnItem.id)),
    )
    assertEquals(
      listOf("Cleared", "Detached", "KeptOnItem", "Replaced"),
      library.tags.tags().first().map { it.name },
    )

    library.tags.replaceTagNames(LibraryItemKind.Persona, personaId, listOf("KeptOnItem"))
    assertEquals(
      listOf("Cleared", "Detached", "KeptOnItem"),
      library.tags.tags().first().map { it.name },
    )

    personaWrites.removeAfterChatsMoved(personaId)
    assertEquals(
      listOf("Cleared", "Detached"),
      library.tags.tags().first().map { it.name },
    )
  }

  private suspend fun tagsTextOf(table: String, id: Uuid): String =
    library.database.useReaderConnection { connection ->
      connection.usePrepared("SELECT tagsText FROM $table WHERE id = ?") { statement ->
        statement.bindBlob(1, id.toByteArray())
        check(statement.step()) { "Row $id missing in $table" }
        statement.getText(0)
      }
    }
}
