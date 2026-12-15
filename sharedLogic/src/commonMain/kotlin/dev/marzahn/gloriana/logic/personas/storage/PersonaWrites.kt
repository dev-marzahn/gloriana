package dev.marzahn.gloriana.logic.personas.storage

import dev.marzahn.gloriana.logic.assets.AssetHash
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.folders.storage.hasFolder
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.personas.PersonaFields
import dev.marzahn.gloriana.logic.personas.PersonaSaveResult
import dev.marzahn.gloriana.logic.personas.PersonaWritePoint
import dev.marzahn.gloriana.logic.settings.ShippedRows
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.logic.storage.LorebookLinkRemoval
import dev.marzahn.gloriana.logic.storage.OrderColumn
import dev.marzahn.gloriana.logic.storage.Reordering
import dev.marzahn.gloriana.logic.storage.RowKey
import dev.marzahn.gloriana.logic.storage.SaveStep
import dev.marzahn.gloriana.logic.storage.TagLinkStore
import dev.marzahn.gloriana.logic.storage.Tombstones
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.UserOrder
import dev.marzahn.gloriana.logic.storage.writeTransaction
import dev.marzahn.gloriana.logic.tags.TagChange
import kotlin.uuid.Uuid

internal enum class AvatarAttachResult { Attached, AlreadyHasAvatar, Gone }

internal class PersonaWrites(
  private val database: GlorianaDatabase,
  private val dao: PersonaDao,
  private val ids: IdFactory,
  private val clock: UpdatedAtClock,
  private val tombstones: Tombstones,
  private val lorebooks: LorebookLinkRemoval,
  private val faults: Faults,
  private val tags: TagLinkStore,
) : ShippedRows {
  val order =
    UserOrder(database, clock, faults, OrderColumn(dao::placedRows, dao::place, PersonaWritePoint.MoveRowsWritten))

  fun orderInFolder(folderId: Uuid?): Reordering = UserOrder(
    database,
    clock,
    faults,
    OrderColumn({ dao.placedRowsInFolder(folderId) }, dao::place, PersonaWritePoint.MoveRowsWritten),
  )

  suspend fun insert(
    id: Uuid,
    fields: PersonaFields,
    links: SaveStep,
    folderId: Uuid?,
    tagNames: List<String> = emptyList(),
  ): PersonaSaveResult =
    refusedOr(fields) { PersonaSaveResult.Saved(inserted(id, it, links, folderId, tagNames)) }

  override suspend fun insertShipped(): Uuid = inserted(ids.newId(), ShippedPersona, SaveStep.None, folderId = null)

  private suspend fun inserted(
    id: Uuid,
    fields: PersonaFields,
    links: SaveStep,
    folderId: Uuid?,
    tagNames: List<String> = emptyList(),
  ): Uuid =
    database.writeTransaction {
      val resolvedFolder = folderId?.takeIf { database.folderDao().hasFolder(LibraryItemKind.Persona, it) }
      dao.insert(fields.toEntity(id, dao.nextPosition(), clock.updatedAt(previous = null), folderId = resolvedFolder))
      faults.reached(PersonaWritePoint.InsertRowWritten)
      links.inSaveOf(id)
      if (tagNames.isNotEmpty()) tags.replaceForItem(LibraryItemKind.Persona, id, tagNames)
      id
    }

  suspend fun update(
    id: Uuid,
    fields: PersonaFields,
    links: SaveStep,
    tagChange: TagChange = TagChange.Keep,
  ): PersonaSaveResult =
    refusedOr(fields) { named ->
      database.writeTransaction {
        val previous = dao.find(id) ?: return@writeTransaction PersonaSaveResult.Gone
        dao.update(
          named.toEntity(
            id = id,
            position = previous.position,
            updatedAt = clock.updatedAt(previous.updatedAt),
            folderId = previous.folderId,
            favourite = previous.favourite,
            tagsText = previous.tagsText,
          ),
        )
        faults.reached(PersonaWritePoint.UpdateRowWritten)
        links.inSaveOf(id)
        if (tagChange is TagChange.Replace) tags.replaceForItem(LibraryItemKind.Persona, id, tagChange.names)
        PersonaSaveResult.Saved(id)
      }
    }

  suspend fun attachAvatarIfMissing(id: Uuid, avatar: AssetHash): AvatarAttachResult =
    database.writeTransaction {
      val previous = dao.find(id)
      when {
        previous == null -> AvatarAttachResult.Gone
        previous.avatarHash != null -> AvatarAttachResult.AlreadyHasAvatar
        else -> {
          dao.update(previous.copy(avatarHash = avatar.hex, updatedAt = clock.updatedAt(previous.updatedAt)))
          faults.reached(PersonaWritePoint.UpdateRowWritten)
          AvatarAttachResult.Attached
        }
      }
    }

  override suspend fun removeAfterChatsMoved(id: Uuid) {
    lorebooks.inDeleteOfPersona(id)
    tags.inDeleteOfItem(LibraryItemKind.Persona, id)
    dao.delete(id)
    faults.reached(PersonaWritePoint.DeleteRowRemoved)
    tombstones.record(PersonasEntityType, RowKey.Row(id))
  }

  private suspend fun refusedOr(
    fields: PersonaFields,
    write: suspend (PersonaFields) -> PersonaSaveResult,
  ): PersonaSaveResult {
    val normalised = fields.normalised()
    return if (normalised.name.isEmpty()) PersonaSaveResult.EmptyName else write(normalised)
  }
}
