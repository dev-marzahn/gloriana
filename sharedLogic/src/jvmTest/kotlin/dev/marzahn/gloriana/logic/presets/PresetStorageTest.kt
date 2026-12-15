package dev.marzahn.gloriana.logic.presets

import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.connection.api.SectionRole
import dev.marzahn.gloriana.logic.debug.FaultInjected
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.files.MemoryDestination
import dev.marzahn.gloriana.logic.folders.FolderCreateResult
import dev.marzahn.gloriana.logic.folders.FolderRepository
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.lorebook.ChatCast
import dev.marzahn.gloriana.logic.personas.PersonaInPrompt
import dev.marzahn.gloriana.logic.presets.storage.PresetEntriesEntityType
import dev.marzahn.gloriana.logic.presets.storage.PresetGroupsEntityType
import dev.marzahn.gloriana.logic.presets.storage.PresetsEntityType
import dev.marzahn.gloriana.logic.prompt.PromptAsk
import dev.marzahn.gloriana.logic.prompt.PromptAssembly
import dev.marzahn.gloriana.logic.prompt.PromptSource
import dev.marzahn.gloriana.logic.prompt.PromptSummary
import dev.marzahn.gloriana.logic.prompt.lengthCounter
import dev.marzahn.gloriana.logic.prompt.macros.fixedMoment
import dev.marzahn.gloriana.logic.prompt.target
import dev.marzahn.gloriana.logic.settings.DefaultedDeleteResult
import dev.marzahn.gloriana.logic.storage.RowKey
import dev.marzahn.gloriana.logic.storage.Tombstones
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.storage.libraryItemTables
import dev.marzahn.gloriana.logic.template.ejs.ejsInTests
import dev.marzahn.gloriana.logic.testing.guardedGlorianaDatabase
import dev.marzahn.gloriana.logic.variables.Variables
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class PresetStorageTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun aSaveWritesTheWholePresetAndReadsBackTheSame() = runTest {
    PresetLibrary(directory).use { library ->
      val preset = library.stored(library.imported("gloriana-groups.json").id)
      val edited = preset.copy(
        name = "  Night shift ",
        content = preset.content.copy(
          rows = preset.content.rows.reversed() + library.repository.newGroup("Late"),
          wrappers = preset.content.wrappers.with(WrapperPrompt.Impersonation, "[As {{user}}.]"),
        ),
      )

      assertEquals(PresetSaveResult.Saved, library.repository.save(edited))

      assertEquals(edited.copy(name = "Night shift"), library.stored(preset.id))
    }
  }

  @Test
  fun aSaveWithAnEmptyNameOrANegativeDepthIsRefusedWhole() = runTest {
    PresetLibrary(directory).use { library ->
      val preset = library.stored(library.imported("minimal.json").id)
      val main = preset.content.entries.first()
      val edited = preset.copy(
        name = " ",
        content = preset.content.copy(
          rows = preset.content.rows.map { if (it == main) main.copy(placement = EntryPlacement.InChat(-1)) else it },
        ),
      )

      assertEquals(
        PresetSaveResult.Refused(setOf(PresetProblem.EmptyName, PresetProblem.NegativeDepth(main.id))),
        library.repository.save(edited),
      )
      assertEquals(preset, library.stored(preset.id))
    }
  }

  @Test
  fun aSaveOfADeletedPresetIsGone() = runTest {
    PresetLibrary(directory).use { library ->
      val preset = library.stored(library.imported("minimal.json").id)
      library.repository.delete(preset.id)

      assertEquals(PresetSaveResult.Gone, library.repository.save(preset))
    }
  }

  @Test
  fun aSaveThatFailsPartWayLeavesThePresetAsItWas() = runTest {
    val database = guardedGlorianaDatabase(directory)
    PresetLibrary(directory, database, failingAt(PresetWritePoint.SaveRowWritten)).use { library ->
      val preset = library.stored(library.imported("gloriana-groups.json").id)
      val edited = preset.copy(
        name = "Changed",
        content = preset.content.copy(rows = preset.content.entries.map { it.copy(enabled = !it.enabled) }),
      )

      assertEquals(PresetSaveResult.Failed, library.repository.save(edited))

      assertEquals(preset, library.stored(preset.id))
    }
  }

  @Test
  fun anImportThatFailsPartWayAddsNoPreset() = runTest {
    val database = guardedGlorianaDatabase(directory)
    PresetLibrary(directory, database, failingAt(PresetWritePoint.InsertRowWritten)).use { library ->
      assertEquals(
        PresetImportResult.Failed(PresetImportFailure.CouldNotSave),
        library.import.import(PresetCorpus.file("minimal.json")),
      )
      assertEquals(emptyList(), library.repository.presets().first())
    }
  }

  @Test
  fun aDeleteRemovesEveryRowAndLeavesATombstoneForEach() = runTest {
    val database = guardedGlorianaDatabase(directory)
    PresetLibrary(directory, database).use { library ->
      val preset = library.stored(library.imported("gloriana-groups.json").id)

      assertEquals(DefaultedDeleteResult.Deleted, library.repository.delete(preset.id))

      assertNull(library.repository.preset(preset.id).first())
      val tombstones = database.tombstoneDao().all().map { it.entityType to it.rowKey }.toSet()
      val expected = setOf(PresetsEntityType.name to RowKey.Row(preset.id)) +
        preset.content.entries.map { PresetEntriesEntityType.name to RowKey.Row(it.id) } +
        preset.content.rows.filterIsInstance<PresetGroup>().map { PresetGroupsEntityType.name to RowKey.Row(it.id) }
      assertEquals(expected, tombstones)
      assertEquals(DefaultedDeleteResult.Gone, library.repository.delete(preset.id))
    }
  }

  @Test
  fun aSaveThatDropsAGroupLeavesItsTombstoneAndKeepsTheEntries() = runTest {
    val database = guardedGlorianaDatabase(directory)
    PresetLibrary(directory, database).use { library ->
      val preset = library.stored(library.imported("gloriana-groups.json").id)
      val dropped = preset.content.rows.filterIsInstance<PresetGroup>().first()

      library.repository.save(preset.copy(content = preset.content.copy(rows = preset.content.rows - dropped)))

      assertEquals(preset.content.entries, library.stored(preset.id).content.entries)
      assertEquals(
        listOf(PresetGroupsEntityType.name to RowKey.Row(dropped.id)),
        database.tombstoneDao().all().map { it.entityType to it.rowKey },
      )
    }
  }

  @Test
  fun aDeleteThatFailsAtEitherFaultPointLeavesThePresetWhole() = runTest {
    listOf(PresetWritePoint.DeleteChildrenRemoved, PresetWritePoint.DeleteRowRemoved).forEach { point ->
      val database = guardedGlorianaDatabase(directory.resolve(point.name))
      PresetLibrary(directory.resolve(point.name), database, failingAt(point)).use { library ->
        val preset = library.stored(library.imported("gloriana-groups.json").id)

        assertEquals(DefaultedDeleteResult.Failed, library.repository.delete(preset.id), point.name)

        assertEquals(preset, library.stored(preset.id), point.name)
        assertEquals(emptyList(), database.tombstoneDao().all(), point.name)
      }
    }
  }

  @Test
  fun aSaveNamesEveryProblemAtOnce() = runTest {
    PresetLibrary(directory).use { library ->
      val preset = library.stored(library.imported("gloriana-groups.json").id)
      val other = library.stored(library.imported("minimal.json").id)
      val otherEntry = other.content.entries.first()
      val repeatedGroup = preset.content.rows.filterIsInstance<PresetGroup>().first()
      val entryAsGroup = PresetGroup(preset.content.entries.first().id, "Not a group")
      val deep = preset.content.entries[1]
      val edited = preset.copy(
        name = "  ",
        content = preset.content.copy(
          rows = preset.content.rows.map { if (it == deep) deep.copy(placement = EntryPlacement.InChat(-2)) else it } -
            preset.content.entries.first() + repeatedGroup + otherEntry + entryAsGroup +
            PresetGroup(other.content.entries.last().id, "Theirs"),
        ),
      )

      assertEquals(
        PresetSaveResult.Refused(
          setOf(
            PresetProblem.EmptyName,
            PresetProblem.NegativeDepth(deep.id),
            PresetProblem.RepeatedRow(repeatedGroup.id),
            PresetProblem.ForeignRow(otherEntry.id),
            PresetProblem.ForeignRow(entryAsGroup.id),
            PresetProblem.ForeignRow(other.content.entries.last().id),
          ),
        ),
        library.repository.save(edited),
      )
      assertEquals(preset, library.stored(preset.id))
      assertEquals(other, library.stored(other.id))
    }
  }

  @Test
  fun aRowThisVersionCantReadMakesThePresetUnreadable() = runTest {
    val database = guardedGlorianaDatabase(directory)
    PresetLibrary(directory, database).use { library ->
      val id = library.imported("minimal.json").id
      val rows = checkNotNull(database.presetDao().rows(id))
      database.presetDao().upsertEntries(listOf(rows.entries.first().copy(role = "narrator")))

      assertEquals(StoredPreset.Unreadable, library.repository.preset(id).first())
      assertEquals(PresetExportResult.Unreadable, library.repository.export(id, MemoryDestination()))
      database.presetDao().update(rows.preset.copy(wrappers = """{"a_newer_wrapper":"x"}"""))
      database.presetDao().upsertEntries(rows.entries)
      assertEquals(StoredPreset.Unreadable, library.repository.preset(id).first())
      database.presetDao().update(rows.preset.copy(sourceJson = "{not json"))
      assertEquals(StoredPreset.Unreadable, library.repository.preset(id).first())
      assertEquals(PresetExportResult.Unreadable, library.repository.export(id, MemoryDestination()))
    }
  }

  @Test
  fun aDeleteOfAPresetNeverStoredIsGone() = runTest {
    PresetLibrary(directory).use { library ->
      assertEquals(DefaultedDeleteResult.Gone, library.repository.delete(Uuid.random()))
    }
  }

  @Test
  fun anAddedEntrySavesReloadsAndSendsAtItsPlaceInTheAssembledPrompt() = runTest {
    PresetLibrary(directory).use { library ->
      val preset = library.stored(library.imported("minimal.json").id)
      val blank = library.repository.newEntry()
      assertEquals("", blank.name)
      assertEquals("", blank.text)
      assertFalse(blank.filledByApp)
      assertTrue(blank.enabled)
      assertEquals(EntryRole.System, blank.role)
      assertEquals(EntryPlacement.Relative, blank.placement)

      val added = blank.copy(name = "Closing note", text = "End each scene on a quiet beat.")
      val edited = preset.copy(content = preset.content.copy(rows = preset.content.rows + added))

      assertEquals(PresetSaveResult.Saved, library.repository.save(edited))

      val reloaded = library.stored(preset.id)
      assertEquals(added, reloaded.content.entries.last())

      val assembled = PromptAssembly(lengthCounter(), ejsInTests).assemble(
        PromptSource(
          CharacterFields(name = "Ada"),
          Pronouns.None,
          PersonaInPrompt("Sam", "", Pronouns.None),
          reloaded.content,
          lorebooks = emptyList(),
          cast = ChatCast.Empty,
          summary = PromptSummary.None,
        ),
        messages = emptyList(),
        ask = PromptAsk.NextReply,
        moment = fixedMoment,
        chatId = Uuid.random(),
        target = target(contextTokens = Int.MAX_VALUE),
        variables = Variables.None,
      )
      val sent = assembled.promptSections.map { it.role to it.text }
      assertEquals(
        listOf(
          SectionRole.System to "Be Ada.",
          SectionRole.System to "[Start]",
          SectionRole.System to "End each scene on a quiet beat.",
        ),
        sent,
      )
    }
  }

  @Test
  fun aSaveThatDeletesAnEntryLeavesItsTombstoneAndRefusesAnEntryOnAGroupId() = runTest {
    val database = guardedGlorianaDatabase(directory)
    PresetLibrary(directory, database).use { library ->
      val preset = library.stored(library.imported("gloriana-groups.json").id)
      val group = preset.content.rows.filterIsInstance<PresetGroup>().first()
      val entryOnGroup = library.repository.newEntry().copy(id = group.id, name = "Collision")
      assertEquals(
        PresetSaveResult.Refused(setOf(PresetProblem.ForeignRow(group.id))),
        library.repository.save(
          preset.copy(content = preset.content.copy(rows = preset.content.rows - group + entryOnGroup)),
        ),
      )

      val removed = preset.content.entries.first { !it.filledByApp }
      assertEquals(
        PresetSaveResult.Saved,
        library.repository.save(
          preset.copy(content = preset.content.copy(rows = preset.content.rows.withoutEntry(removed.id))),
        ),
      )
      assertFalse(library.stored(preset.id).content.entries.any { it.id == removed.id })
      assertEquals(
        listOf(PresetEntriesEntityType.name to RowKey.Row(removed.id)),
        database.tombstoneDao().all().map { it.entityType to it.rowKey },
      )
    }
  }

  @Test
  fun createFromDefaultsJoinsTheEndAsNonDefaultReloadsAndKeepsSecondNewPresetSeparate() = runTest {
    PresetLibrary(directory).use { library ->
      library.default.shipped.ensureShipped()
      val shippedId = checkNotNull(library.lookup.default().first())
      val shipped = library.stored(shippedId)
      val defaults = library.repository.defaultContent()

      assertEquals("{{persona}}", defaults.wrappers[WrapperPrompt.PersonaDescription])
      assertEquals(WrapperPrompts.Defaults, defaults.wrappers)
      assertEquals(
        shipped.content.entries.map { it.identifier to it.text },
        defaults.entries.map { it.identifier to it.text },
      )
      assertTrue(defaults.entries.map { it.id }.intersect(shipped.content.entries.map { it.id }.toSet()).isEmpty())

      val firstId = Uuid.random()
      val firstEdited = defaults.copy(
        wrappers = defaults.wrappers.with(WrapperPrompt.Impersonation, "Write as {{user}}."),
      )
      assertEquals(PresetSaveResult.Saved, library.repository.create(Preset(firstId, "New Preset", firstEdited)))

      val secondId = Uuid.random()
      val secondDefaults = library.repository.defaultContent()
      assertEquals(PresetSaveResult.Saved, library.repository.create(Preset(secondId, "New Preset", secondDefaults)))

      assertEquals(listOf(shippedId, firstId, secondId), library.repository.idsInListOrder())
      assertEquals(shippedId, library.lookup.default().first())
      assertEquals(Preset(firstId, "New Preset", firstEdited), library.stored(firstId))
      assertEquals(Preset(secondId, "New Preset", secondDefaults), library.stored(secondId))
    }
  }

  @Test
  fun aCrashMidCreateLeavesNoPresetBehind() = runTest {
    val database = guardedGlorianaDatabase(directory)
    PresetLibrary(directory, database, faults = failingAt(PresetWritePoint.InsertRowWritten)).use { library ->
      val id = Uuid.random()
      val content = library.repository.defaultContent()
      assertEquals(PresetSaveResult.Failed, library.repository.create(Preset(id, "New Preset", content)))
      assertTrue(library.repository.presets().first().isEmpty())
    }
  }

  @Test
  fun createAndImportWithMissingOrWrongKindFolderLandAtTopLevel() = runTest {
    val database = guardedGlorianaDatabase(directory)
    PresetLibrary(directory, database).use { library ->
      val updatedAt = UpdatedAtClock(library.connections.clock)
      val folders = FolderRepository(
        database,
        database.folderDao(),
        database.libraryItemTables(),
        UuidV7IdFactory,
        updatedAt,
        Tombstones(database, updatedAt),
      )
      val presetFolder = assertIs<FolderCreateResult.Created>(
        folders.create(LibraryItemKind.Preset, "Story"),
      ).folder
      val characterFolder = assertIs<FolderCreateResult.Created>(
        folders.create(LibraryItemKind.Character, "Heroes"),
      ).folder
      folders.delete(presetFolder.id)

      val createdId = Uuid.random()
      val content = library.repository.defaultContent()
      assertEquals(
        PresetSaveResult.Saved,
        library.repository.create(Preset(createdId, "After Delete", content), folderId = presetFolder.id),
      )
      val imported = assertIs<PresetImportResult.Imported>(
        library.import.import(PresetCorpus.file("minimal.json"), folderId = characterFolder.id),
      )

      val topLevelIds = library.repository.presetsInFolder(null).first().map { it.id }
      assertEquals(listOf(createdId, imported.id), topLevelIds)
      assertNull(folders.folderOf(LibraryItemKind.Preset, createdId).first())
      assertNull(folders.folderOf(LibraryItemKind.Preset, imported.id).first())
    }
  }

  @Test
  fun savePersistsPresetTagsIncludingClearingThem() = runTest {
    PresetLibrary(directory).use { library ->
      val id = Uuid.random()
      val content = library.repository.defaultContent()
      val created = Preset(id, "Tagged", content, tags = listOf("Fantasy", "Roleplay"))
      assertEquals(PresetSaveResult.Saved, library.repository.create(created))
      assertEquals(listOf("Fantasy", "Roleplay"), library.stored(id).tags)

      assertEquals(PresetSaveResult.Saved, library.repository.save(created.copy(tags = listOf("Sci-Fi"))))
      assertEquals(listOf("Sci-Fi"), library.stored(id).tags)

      assertEquals(PresetSaveResult.Saved, library.repository.save(created.copy(tags = emptyList())))
      assertEquals(emptyList(), library.stored(id).tags)
    }
  }

  private fun failingAt(failing: PresetWritePoint) = Faults { point ->
    if (point == failing) throw FaultInjected(point)
  }
}
