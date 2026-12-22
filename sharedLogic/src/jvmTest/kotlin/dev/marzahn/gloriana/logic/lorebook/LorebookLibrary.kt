package dev.marzahn.gloriana.logic.lorebook

import dev.marzahn.gloriana.logic.chat.ChatLibrary
import dev.marzahn.gloriana.logic.chat.ChatLookup
import dev.marzahn.gloriana.logic.lorebook.storage.AttachmentWrites
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookLinkSaves
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookWrites
import dev.marzahn.gloriana.logic.lorebook.storage.TimedStateWrites
import dev.marzahn.gloriana.logic.roles.PromptRole
import dev.marzahn.gloriana.logic.storage.EntityType
import dev.marzahn.gloriana.logic.storage.RowKey
import dev.marzahn.gloriana.logic.storage.TestClock
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.storage.attachmentRows
import dev.marzahn.gloriana.logic.storage.characterLookup
import dev.marzahn.gloriana.logic.storage.tagLinkStore
import dev.marzahn.gloriana.logic.storage.variableRepository
import dev.marzahn.gloriana.logic.storage.writeTransaction
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

class LorebookLibrary(val chats: ChatLibrary) : AutoCloseable {
  constructor(directory: Path) : this(ChatLibrary(directory))

  val database = chats.database
  val clock = TestClock(epochMillis = 1_000)
  private val updatedAt = UpdatedAtClock(clock)
  private val dao = database.lorebookDao()
  private val attachments = database.lorebookAttachmentDao()
  private val timedStateDao = database.lorebookTimedStateDao()
  private val chatLookup = ChatLookup(database.chatDao())
  private val writes =
    LorebookWrites(database, dao, attachments, timedStateDao, updatedAt, chats.faults, database.tagLinkStore(updatedAt))
  private val targets = AttachTargets(database.characterLookup(updatedAt), chats.personas.lookup, chatLookup)
  private val rows = database.attachmentRows(updatedAt)
  private val attachmentWrites = AttachmentWrites(database, rows, targets)
  val repository = LorebookRepository(database, dao, attachments, writes, attachmentWrites, targets)
  private val linkSaves = LorebookLinkSaves(rows)
  val links = LorebookLinks(attachments)
  val cards = CardLorebooks(attachments, attachmentWrites)
  val places = LorebookPlacesReads(database.lorebookPlacesDao())
  val timedStates = LorebookTimedStates(
    timedStateDao,
    TimedStateWrites(database, timedStateDao, chatLookup, UuidV7IdFactory, updatedAt),
  )
  val variables = database.variableRepository(updatedAt)

  suspend fun created(lorebook: Lorebook = lorebook()): Lorebook {
    assertEquals(LorebookSaveResult.Saved(lorebook.id), repository.create(lorebook, folderId = null))
    return lorebook
  }

  suspend fun stored(id: Uuid): Lorebook? = repository.lorebook(id).first()

  suspend fun savedWithCharacter(characterId: Uuid, changes: CharacterLorebookChanges) =
    database.writeTransaction { linkSaves.ofCharacter(changes).inSaveOf(characterId) }

  suspend fun attachedIds(target: AttachTarget): List<Uuid> = repository.attachedTo(target).first().map { it.id }

  suspend fun tombstoneKeys(type: EntityType): List<RowKey> =
    database.tombstoneDao().all().filter { it.entityType == type.name }.map { it.rowKey }

  override fun close() = chats.close()
}

fun lorebook(name: String = "Harbor town", global: Boolean = false) = Lorebook(
  id = UuidV7IdFactory.newId(),
  name = name,
  global = global,
  entries = listOf(
    LorebookEntry(
      UuidV7IdFactory.newId(),
      LorebookEntryFields(
        keys = listOf("harbor", "docks"),
        secondaryKeys = listOf("night"),
        comment = "The harbor",
        content = "Fog rolls over the docks.",
        keyLogic = KeyLogic.NotAny,
        position = EntryPosition.AtDepth,
        role = PromptRole.Assistant,
        alsoScans = setOf(ScanSource.PersonaDescription),
        sticky = 2,
        caseSensitive = true,
        characterFilter = CharacterFilter(listOf(UuidV7IdFactory.newId()), exclude = true),
        extra = buildJsonObject { put("someExtension", JsonPrimitive(7)) },
      ),
    ),
    LorebookEntry(UuidV7IdFactory.newId(), LorebookEntryFields(keys = listOf("lighthouse"), constant = true)),
  ),
  extra = buildJsonObject { put("originalName", JsonPrimitive("harbor.json")) },
)
