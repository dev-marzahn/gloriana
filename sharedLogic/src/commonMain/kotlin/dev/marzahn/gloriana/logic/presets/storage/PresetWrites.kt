package dev.marzahn.gloriana.logic.presets.storage

import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.folders.storage.hasFolder
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.presets.Preset
import dev.marzahn.gloriana.logic.presets.PresetContent
import dev.marzahn.gloriana.logic.presets.PresetEntry
import dev.marzahn.gloriana.logic.presets.PresetGroup
import dev.marzahn.gloriana.logic.presets.PresetProblem
import dev.marzahn.gloriana.logic.presets.PresetSaveResult
import dev.marzahn.gloriana.logic.presets.PresetWritePoint
import dev.marzahn.gloriana.logic.settings.ShippedRows
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.logic.storage.OrderColumn
import dev.marzahn.gloriana.logic.storage.RowKey
import dev.marzahn.gloriana.logic.storage.StoredJson
import dev.marzahn.gloriana.logic.storage.TagLinkStore
import dev.marzahn.gloriana.logic.storage.Tombstones
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.UserOrder
import dev.marzahn.gloriana.logic.storage.writeTransaction
import kotlinx.serialization.json.JsonObject
import kotlin.uuid.Uuid

internal class PresetWrites(
  private val database: GlorianaDatabase,
  private val dao: PresetDao,
  private val ids: IdFactory,
  private val clock: UpdatedAtClock,
  private val tombstones: Tombstones,
  private val faults: Faults,
  private val tags: TagLinkStore,
) : ShippedRows {
  val order =
    UserOrder(database, clock, faults, OrderColumn(dao::placedRows, dao::place, PresetWritePoint.MoveRowsWritten))

  fun observeTagNames(id: Uuid) = tags.observeTagNamesOf(LibraryItemKind.Preset, id)

  suspend fun insert(name: String, content: PresetContent, source: JsonObject, folderId: Uuid? = null): Uuid =
    database.writeTransaction {
      val id = ids.newId()
      insertRows(id, name, content, StoredJson.encodeToString(source), folderId)
      id
    }

  suspend fun create(
    edited: Preset,
    folderId: Uuid? = null,
  ): PresetSaveResult = database.writeTransaction {
    saveValidated(edited, previous = null) { preset ->
      val source = storedSource(shippedPresetSourceJson, preset.content)
      insertRows(preset.id, preset.name, preset.content, source, folderId)
      tags.replaceForItem(LibraryItemKind.Preset, preset.id, preset.tags)
    }
  }

  suspend fun save(edited: Preset): PresetSaveResult = database.writeTransaction {
    val previous = dao.rows(edited.id) ?: return@writeTransaction PresetSaveResult.Gone
    saveValidated(edited, previous) { preset ->
      val now = clock.now()
      dao.update(
        previous.preset.copy(
          name = preset.name,
          wrappers = storedWrappers(preset.content.wrappers),
          sourceJson = storedSource(previous.preset.sourceJson, preset.content),
          updatedAt = clock.updatedAt(previous.preset.updatedAt, now),
        ),
      )
      faults.reached(PresetWritePoint.SaveRowWritten)
      syncChildren(preset.id, preset.content, previous.children, now)
      tags.replaceForItem(LibraryItemKind.Preset, preset.id, preset.tags)
    }
  }

  private suspend fun saveValidated(
    edited: Preset,
    previous: PresetRows?,
    write: suspend (Preset) -> Unit,
  ): PresetSaveResult {
    val preset = edited.copy(name = edited.name.trim())
    val problems = problems(preset, previous)
    if (problems.isNotEmpty()) return PresetSaveResult.Refused(problems)
    write(preset)
    return PresetSaveResult.Saved
  }

  override suspend fun insertShipped(): Uuid {
    val shipped = readShippedPreset(ids)
    return insert(SHIPPED_PRESET_NAME, shipped.content, shipped.source)
  }

  override suspend fun removeAfterChatsMoved(id: Uuid) {
    tags.inDeleteOfItem(LibraryItemKind.Preset, id)
    remove(checkNotNull(dao.rows(id)) { "Preset $id was removed before its chats moved" }.children)
    faults.reached(PresetWritePoint.DeleteChildrenRemoved)
    dao.delete(id)
    faults.reached(PresetWritePoint.DeleteRowRemoved)
    tombstones.record(PresetsEntityType, RowKey.Row(id))
  }

  private suspend fun insertRows(
    id: Uuid,
    name: String,
    content: PresetContent,
    sourceJson: String,
    folderId: Uuid? = null,
  ) {
    val now = clock.now()
    val validFolderId = folderId?.takeIf { database.folderDao().hasFolder(LibraryItemKind.Preset, it) }
    dao.insert(
      PresetEntity(
        id = id,
        name = name,
        wrappers = storedWrappers(content.wrappers),
        sourceJson = sourceJson,
        position = dao.nextPosition(),
        updatedAt = now,
        folderId = validFolderId,
      ),
    )
    faults.reached(PresetWritePoint.InsertRowWritten)
    syncChildren(id, content, kept = emptyList(), now)
  }

  private suspend fun problems(preset: Preset, previous: PresetRows?): Set<PresetProblem> {
    val rows = preset.content.rows
    val rowIds = rows.map { it.id }
    val storedEntries = previous?.entries.orEmpty().map { it.id }.toSet()
    val storedGroups = previous?.groups.orEmpty().map { it.id }.toSet()
    val repeated = rowIds.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
    val groupsOnEntries = rows.filter { it is PresetGroup && it.id in storedEntries }.map { it.id }
    val entriesOnGroups = rows.filter { it is PresetEntry && it.id in storedGroups }.map { it.id }
    val foreign = groupsOnEntries + entriesOnGroups + dao.idsOfOtherPresets(preset.id, rowIds)
    val negativeDepths = preset.content.entries.filter { it.placement.hasNegativeDepth }.map { it.id }
    return setOfNotNull(PresetProblem.EmptyName.takeIf { preset.name.isEmpty() }) +
      repeated.map(PresetProblem::RepeatedRow) +
      foreign.map(PresetProblem::ForeignRow) +
      negativeDepths.map(PresetProblem::NegativeDepth)
  }

  private suspend fun syncChildren(presetId: Uuid, content: PresetContent, kept: List<PresetChildEntity>, now: Long) {
    val keptById = kept.associateBy { it.id }
    val wanted = content.rows.mapIndexed { position, row ->
      val previous = keptById[row.id]
      val asKept = row.toEntity(presetId, position, updatedAt = previous?.updatedAt ?: now)
      if (asKept == previous) null else asKept.stamped(clock.updatedAt(previous?.updatedAt, now))
    }
    val rowIds = content.rows.map { it.id }.toSet()
    remove(kept.filter { it.id !in rowIds })
    dao.upsertEntries(wanted.filterIsInstance<PresetEntryEntity>())
    dao.upsertGroups(wanted.filterIsInstance<PresetGroupEntity>())
  }

  private suspend fun remove(children: List<PresetChildEntity>) {
    val entries = children.filterIsInstance<PresetEntryEntity>().map { it.id }
    val groups = children.filterIsInstance<PresetGroupEntity>().map { it.id }
    dao.deleteEntries(entries)
    dao.deleteGroups(groups)
    tombstones.record(PresetEntriesEntityType, *entries.map(RowKey::Row).toTypedArray())
    tombstones.record(PresetGroupsEntityType, *groups.map(RowKey::Row).toTypedArray())
  }
}
