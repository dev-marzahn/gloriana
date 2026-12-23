package dev.marzahn.gloriana.logic.folders

import dev.marzahn.gloriana.logic.characters.CharacterLibrary
import dev.marzahn.gloriana.logic.characters.FileImportResult
import dev.marzahn.gloriana.logic.characters.ImporterCorpus
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.folders.storage.FOLDERS_TABLE
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookWrites
import dev.marzahn.gloriana.logic.personas.PersonaFields
import dev.marzahn.gloriana.logic.personas.storage.PersonaWrites
import dev.marzahn.gloriana.logic.presets.storage.PresetWrites
import dev.marzahn.gloriana.logic.presets.storage.readShippedPreset
import dev.marzahn.gloriana.logic.storage.RowKey
import dev.marzahn.gloriana.logic.storage.SaveStep
import dev.marzahn.gloriana.logic.storage.Tombstones
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.storage.lorebookLinkRemoval
import dev.marzahn.gloriana.logic.storage.tagLinkStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class FolderRepositoryTest {
  @TempDir
  lateinit var directory: Path

  private lateinit var library: CharacterLibrary
  private lateinit var personaWrites: PersonaWrites
  private lateinit var lorebookWrites: LorebookWrites
  private lateinit var presetWrites: PresetWrites

  @BeforeEach
  fun open() {
    library = CharacterLibrary(directory)
    val db = library.database
    val tombstones = Tombstones(db, library.updatedAt)
    val tagStore = db.tagLinkStore(library.updatedAt)
    personaWrites = PersonaWrites(
      db,
      db.personaDao(),
      UuidV7IdFactory,
      library.updatedAt,
      tombstones,
      db.lorebookLinkRemoval(library.updatedAt),
      Faults.None,
      tagStore,
    )
    lorebookWrites = LorebookWrites(
      db,
      db.lorebookDao(),
      db.lorebookAttachmentDao(),
      db.lorebookTimedStateDao(),
      library.updatedAt,
      Faults.None,
      tagStore,
    )
    presetWrites = PresetWrites(
      db,
      db.presetDao(),
      UuidV7IdFactory,
      library.updatedAt,
      tombstones,
      Faults.None,
      tagStore,
    )
  }

  @AfterEach
  fun close() = library.close()

  @Test
  fun createRenameAndMoveNestFoldersAndRejectCycles() = runTest {
    assertEquals(FolderCreateResult.EmptyName, library.folders.create(LibraryItemKind.Character, "  "))
    assertEquals(
      FolderCreateResult.ParentGone,
      library.folders.create(LibraryItemKind.Character, "Orphan", UuidV7IdFactory.newId()),
    )

    val stories =
      assertIs<FolderCreateResult.Created>(library.folders.create(LibraryItemKind.Character, "  Stories  ")).folder
    val fantasy =
      assertIs<FolderCreateResult.Created>(library.folders.create(LibraryItemKind.Character, "Fantasy", stories.id))
        .folder
    val dragons =
      assertIs<FolderCreateResult.Created>(library.folders.create(LibraryItemKind.Character, "Dragons", fantasy.id))
        .folder

    assertEquals("Stories", stories.name)
    assertEquals(LibraryItemKind.Character, stories.kind)
    assertEquals(LibraryItemKind.Character, fantasy.kind)
    assertEquals(listOf(stories), library.folders.childrenOf(LibraryItemKind.Character, null).first())
    assertEquals(listOf(fantasy), library.folders.childrenOf(LibraryItemKind.Character, stories.id).first())
    assertEquals(
      setOf(stories.id, fantasy.id, dragons.id),
      library.folders.descendantIdsOf(LibraryItemKind.Character, stories.id),
    )
    assertEquals(emptySet(), library.folders.descendantIdsOf(LibraryItemKind.Persona, stories.id))
    assertEquals(emptySet(), library.folders.descendantIdsOf(LibraryItemKind.Character, UuidV7IdFactory.newId()))

    assertEquals(FolderRenameResult.EmptyName, library.folders.rename(dragons.id, " "))
    assertEquals(FolderRenameResult.Gone, library.folders.rename(UuidV7IdFactory.newId(), "X"))
    val renamed = assertIs<FolderRenameResult.Renamed>(library.folders.rename(dragons.id, "Wyrms")).folder
    assertEquals("Wyrms", renamed.name)

    assertEquals(FolderMoveResult.Cycle, library.folders.move(stories.id, stories.id))
    assertEquals(FolderMoveResult.Cycle, library.folders.move(stories.id, dragons.id))
    assertEquals(FolderMoveResult.ParentGone, library.folders.move(dragons.id, UuidV7IdFactory.newId()))
    assertEquals(FolderMoveResult.Gone, library.folders.move(UuidV7IdFactory.newId(), stories.id))

    assertEquals(FolderMoveResult.Moved, library.folders.move(dragons.id, null))
    assertNull(library.folders.folder(dragons.id).first()?.parentId)
  }

  @Test
  fun eachKindHasItsOwnFoldersAndCrossKindNestingOrMovesAreRefused() = runTest {
    val charFolder =
      assertIs<FolderCreateResult.Created>(library.folders.create(LibraryItemKind.Character, "Heroes")).folder
    val personaFolder =
      assertIs<FolderCreateResult.Created>(library.folders.create(LibraryItemKind.Persona, "Masks")).folder
    val lorebookFolder =
      assertIs<FolderCreateResult.Created>(library.folders.create(LibraryItemKind.Lorebook, "Atlas")).folder
    val presetFolder =
      assertIs<FolderCreateResult.Created>(library.folders.create(LibraryItemKind.Preset, "Defaults")).folder

    assertEquals(listOf(charFolder), library.folders.folders(LibraryItemKind.Character).first())
    assertEquals(listOf(personaFolder), library.folders.folders(LibraryItemKind.Persona).first())
    assertEquals(listOf(lorebookFolder), library.folders.folders(LibraryItemKind.Lorebook).first())
    assertEquals(listOf(presetFolder), library.folders.folders(LibraryItemKind.Preset).first())

    assertEquals(
      FolderCreateResult.WrongKind,
      library.folders.create(LibraryItemKind.Persona, "Cross", charFolder.id),
    )
    assertEquals(FolderMoveResult.WrongKind, library.folders.move(personaFolder.id, charFolder.id))

    val character = library.importedCharacter(ImporterCorpus.ccv3Json)
    val personaId = UuidV7IdFactory.newId()
    personaWrites.insert(personaId, PersonaFields(name = "Aria"), SaveStep.None, folderId = null)
    val lorebookId = UuidV7IdFactory.newId()
    lorebookWrites.insert(
      Lorebook(lorebookId, name = "Atlas", global = false, entries = emptyList()),
      folderId = null,
    )
    val presetId = presetWrites.insertShipped()

    assertEquals(
      ItemFolderResult.WrongKind,
      library.folders.moveItem(LibraryItemKind.Character, character.id, personaFolder.id),
    )
    assertEquals(
      ItemFolderResult.WrongKind,
      library.folders.moveItem(LibraryItemKind.Persona, personaId, lorebookFolder.id),
    )
    assertEquals(
      ItemFolderResult.WrongKind,
      library.folders.moveItem(LibraryItemKind.Lorebook, lorebookId, presetFolder.id),
    )
    assertEquals(
      ItemFolderResult.WrongKind,
      library.folders.moveItem(LibraryItemKind.Preset, presetId, charFolder.id),
    )
    assertNull(library.folders.folderOf(LibraryItemKind.Character, character.id).first())
    assertNull(library.folders.folderOf(LibraryItemKind.Persona, personaId).first())
    assertNull(library.folders.folderOf(LibraryItemKind.Lorebook, lorebookId).first())
    assertNull(library.folders.folderOf(LibraryItemKind.Preset, presetId).first())
  }

  @Test
  fun aNewItemKeepsAFolderOfItsKindAndLandsAtTopLevelForAnyOther() = runTest {
    val cards = listOf(ImporterCorpus.ccv1Json, ImporterCorpus.ccv2Json, ImporterCorpus.ccv3Json).iterator()
    val shippedPreset = readShippedPreset(UuidV7IdFactory)
    val savedInto = mapOf<LibraryItemKind, suspend (Uuid) -> Uuid>(
      LibraryItemKind.Character to { folderId ->
        val imported = library.repository.import(listOf(cards.next()), { error("asked") }, folderId).single()
        assertIs<FileImportResult.Imported>(imported).id
      },
      LibraryItemKind.Persona to { folderId ->
        UuidV7IdFactory.newId().also {
          personaWrites.insert(it, PersonaFields(name = "Aria"), SaveStep.None, folderId)
        }
      },
      LibraryItemKind.Lorebook to { folderId ->
        UuidV7IdFactory.newId().also {
          lorebookWrites.insert(Lorebook(it, name = "Atlas", global = false, entries = emptyList()), folderId)
        }
      },
      LibraryItemKind.Preset to { folderId ->
        presetWrites.insert("Story", shippedPreset.content, shippedPreset.source, folderId)
      },
    )
    val folderOfKind = LibraryItemKind.entries.associateWith { kind ->
      assertIs<FolderCreateResult.Created>(library.folders.create(kind, "Stories")).folder.id
    }

    savedInto.forEach { (kind, saveInto) ->
      val ownFolder = folderOfKind.getValue(kind)
      val otherKindsFolder = folderOfKind.entries.first { it.key != kind }.value
      val missingFolder = UuidV7IdFactory.newId()

      val folders = listOf(ownFolder, otherKindsFolder, missingFolder)
        .map { library.folders.folderOf(kind, saveInto(it)).first() }

      assertEquals(listOf(ownFolder, null, null), folders, kind.name)
    }
  }

  @Test
  fun eachItemSitsInAtMostOneFolderAndDeletingAFolderMovesContentsUpALevel() = runTest {
    val character = library.importedCharacter(ImporterCorpus.ccv3Json)
    val personaId = UuidV7IdFactory.newId()
    personaWrites.insert(personaId, PersonaFields(name = "Aria"), SaveStep.None, folderId = null)
    val lorebookId = UuidV7IdFactory.newId()
    lorebookWrites.insert(
      Lorebook(lorebookId, name = "Atlas", global = false, entries = emptyList()),
      folderId = null,
    )
    val presetId = presetWrites.insertShipped()

    val itemByKind = mapOf(
      LibraryItemKind.Character to character.id,
      LibraryItemKind.Persona to personaId,
      LibraryItemKind.Lorebook to lorebookId,
      LibraryItemKind.Preset to presetId,
    )

    assertEquals(
      ItemFolderResult.FolderGone,
      library.folders.moveItem(LibraryItemKind.Character, character.id, UuidV7IdFactory.newId()),
    )

    itemByKind.forEach { (kind, itemId) ->
      val stories = assertIs<FolderCreateResult.Created>(library.folders.create(kind, "Stories")).folder
      val fantasy = assertIs<FolderCreateResult.Created>(library.folders.create(kind, "Fantasy", stories.id)).folder
      val dragons = assertIs<FolderCreateResult.Created>(library.folders.create(kind, "Dragons", fantasy.id)).folder

      assertEquals(ItemFolderResult.ItemGone, library.folders.moveItem(kind, UuidV7IdFactory.newId(), fantasy.id))
      assertEquals(ItemFolderResult.Moved, library.folders.moveItem(kind, itemId, stories.id))
      assertEquals(ItemFolderResult.Moved, library.folders.moveItem(kind, itemId, fantasy.id))
      assertEquals(fantasy.id, library.folders.folderOf(kind, itemId).first())

      val deletedFantasy = assertNotNull(library.folders.delete(fantasy.id))
      assertEquals(setOf(fantasy.id, dragons.id), deletedFantasy.descendantIds)
      assertNull(library.folders.delete(fantasy.id))
      assertEquals(stories.id, library.folders.folder(dragons.id).first()?.parentId)
      assertEquals(stories.id, library.folders.folderOf(kind, itemId).first())

      assertNotNull(library.folders.delete(stories.id))
      assertNull(library.folders.folder(dragons.id).first()?.parentId)
      assertNull(library.folders.folderOf(kind, itemId).first())

      val tombstones = library.database.tombstoneDao().all()
      assertTrue(tombstones.any { it.entityType == FOLDERS_TABLE && it.rowKey == RowKey.Row(fantasy.id) })
      assertTrue(tombstones.any { it.entityType == FOLDERS_TABLE && it.rowKey == RowKey.Row(stories.id) })
    }
  }

  @Test
  fun duplicateSiblingNamesAreRefusedCaseInsensitively() = runTest {
    val stories = assertIs<FolderCreateResult.Created>(
      library.folders.create(LibraryItemKind.Character, "Stories"),
    ).folder
    assertEquals(
      FolderCreateResult.DuplicateName,
      library.folders.create(LibraryItemKind.Character, "stories"),
    )
    val sciFi = assertIs<FolderCreateResult.Created>(
      library.folders.create(LibraryItemKind.Character, "Sci-Fi"),
    ).folder
    assertEquals(
      FolderRenameResult.DuplicateName,
      library.folders.rename(sciFi.id, "STORIES"),
    )
    assertIs<FolderRenameResult.Renamed>(library.folders.rename(stories.id, "stories"))

    val nested = assertIs<FolderCreateResult.Created>(
      library.folders.create(LibraryItemKind.Character, "Sci-Fi", stories.id),
    ).folder
    assertEquals(FolderMoveResult.DuplicateName, library.folders.move(nested.id, null))
  }

  @Test
  fun deletingFolderRenamesCollidingSubFoldersAndPreviewMatches() = runTest {
    val character = library.importedCharacter(ImporterCorpus.ccv3Json)
    val topFantasy = assertIs<FolderCreateResult.Created>(
      library.folders.create(LibraryItemKind.Character, "Fantasy"),
    ).folder
    val topFantasyTwo = assertIs<FolderCreateResult.Created>(
      library.folders.create(LibraryItemKind.Character, "Fantasy (2)"),
    ).folder
    val stories = assertIs<FolderCreateResult.Created>(
      library.folders.create(LibraryItemKind.Character, "Stories"),
    ).folder
    val childFantasy = assertIs<FolderCreateResult.Created>(
      library.folders.create(LibraryItemKind.Character, "fantasy", stories.id),
    ).folder
    val childDragons = assertIs<FolderCreateResult.Created>(
      library.folders.create(LibraryItemKind.Character, "Dragons", stories.id),
    ).folder
    assertEquals(ItemFolderResult.Moved, library.folders.moveItem(LibraryItemKind.Character, character.id, stories.id))

    assertEquals(
      mapOf(stories.id to 1),
      library.folders.directItemCounts(LibraryItemKind.Character).first(),
    )

    val preview = library.folders.deletePreview(stories.id)
    assertEquals(
      FolderDeletePreview(
        folder = stories,
        parentName = null,
        directItemCount = 1,
        directFolderCount = 2,
        renames = listOf(FolderRenamePlan(childFantasy.id, "fantasy", "fantasy (3)")),
      ),
      preview,
    )

    assertNotNull(library.folders.delete(stories.id))
    assertEquals("fantasy (3)", library.folders.folder(childFantasy.id).first()?.name)
    assertNull(library.folders.folder(childFantasy.id).first()?.parentId)
    assertEquals("Dragons", library.folders.folder(childDragons.id).first()?.name)
    assertNull(library.folders.folder(childDragons.id).first()?.parentId)
    assertEquals("Fantasy", library.folders.folder(topFantasy.id).first()?.name)
    assertEquals("Fantasy (2)", library.folders.folder(topFantasyTwo.id).first()?.name)
    assertNull(library.folders.folderOf(LibraryItemKind.Character, character.id).first())
  }

  @Test
  fun deletingFolderDoesNotRenameNonCollidingNumberedSibling() = runTest {
    val rootNotes = assertIs<FolderCreateResult.Created>(
      library.folders.create(LibraryItemKind.Character, "Notes"),
    ).folder
    val archive = assertIs<FolderCreateResult.Created>(
      library.folders.create(LibraryItemKind.Character, "Archive"),
    ).folder
    val childNotes = assertIs<FolderCreateResult.Created>(
      library.folders.create(LibraryItemKind.Character, "Notes", archive.id),
    ).folder
    val childNotesTwo = assertIs<FolderCreateResult.Created>(
      library.folders.create(LibraryItemKind.Character, "Notes (2)", archive.id),
    ).folder

    val preview = library.folders.deletePreview(archive.id)
    assertEquals(
      listOf(FolderRenamePlan(childNotes.id, "Notes", "Notes (3)")),
      preview?.renames,
    )

    library.folders.delete(archive.id)
    assertEquals("Notes", library.folders.folder(rootNotes.id).first()?.name)
    assertEquals("Notes (3)", library.folders.folder(childNotes.id).first()?.name)
    assertEquals("Notes (2)", library.folders.folder(childNotesTwo.id).first()?.name)
  }

  @Test
  fun moveTargetsOrdersTreeByLocaleAndMarksDisabledReasons() = runTest {
    val beta = assertIs<FolderCreateResult.Created>(
      library.folders.create(LibraryItemKind.Character, "Beta"),
    ).folder
    val eclair = assertIs<FolderCreateResult.Created>(
      library.folders.create(LibraryItemKind.Character, "Éclair"),
    ).folder
    val alpha = assertIs<FolderCreateResult.Created>(
      library.folders.create(LibraryItemKind.Character, "Alpha"),
    ).folder
    val child = assertIs<FolderCreateResult.Created>(
      library.folders.create(LibraryItemKind.Character, "Beta", alpha.id),
    ).folder
    val grandchild = assertIs<FolderCreateResult.Created>(
      library.folders.create(LibraryItemKind.Character, "Leaf", child.id),
    ).folder
    val character = library.importedCharacter(ImporterCorpus.ccv3Json)
    assertEquals(ItemFolderResult.Moved, library.folders.moveItem(LibraryItemKind.Character, character.id, alpha.id))

    val targets = library.folders.moveTargets(
      kind = LibraryItemKind.Character,
      currentFolderId = child.parentId,
      movingFolderId = child.id,
    ).first()

    assertEquals(
      listOf(null, alpha.id, child.id, grandchild.id, beta.id, eclair.id),
      targets.map { it.folder?.id },
    )
    val byId = targets.associateBy { it.folder?.id }
    assertEquals(MoveTargetDisabled.NameConflict("Beta"), byId[null]?.disabled)
    assertEquals(MoveTargetDisabled.CurrentPlace, byId[alpha.id]?.disabled)
    assertEquals(1, byId[alpha.id]?.directItemCount)
    assertEquals(MoveTargetDisabled.InsideMovedFolder, byId[child.id]?.disabled)
    assertEquals(MoveTargetDisabled.InsideMovedFolder, byId[grandchild.id]?.disabled)
    assertNull(byId[beta.id]?.disabled)
    assertNull(byId[eclair.id]?.disabled)
    assertEquals("Alpha › Beta › Leaf", byId[grandchild.id]?.fullPath)
    assertEquals(2, byId[grandchild.id]?.depth)
  }
}
