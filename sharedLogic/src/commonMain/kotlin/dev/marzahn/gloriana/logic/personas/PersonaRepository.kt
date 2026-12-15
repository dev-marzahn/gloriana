package dev.marzahn.gloriana.logic.personas

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.assets.AvatarPick
import dev.marzahn.gloriana.logic.assets.AvatarPicker
import dev.marzahn.gloriana.logic.assets.isStorageFull
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.lorebook.AttachChanges
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookLinkSaves
import dev.marzahn.gloriana.logic.personas.storage.DefaultPersona
import dev.marzahn.gloriana.logic.personas.storage.PersonaDao
import dev.marzahn.gloriana.logic.personas.storage.PersonaLastChattedRow
import dev.marzahn.gloriana.logic.personas.storage.PersonaWrites
import dev.marzahn.gloriana.logic.search.PersonaSort
import dev.marzahn.gloriana.logic.settings.ChatsOnDelete
import dev.marzahn.gloriana.logic.settings.DefaultedDeleteResult
import dev.marzahn.gloriana.logic.settings.LibraryWithShippedDefault
import dev.marzahn.gloriana.logic.settings.MakeDefaultResult
import dev.marzahn.gloriana.logic.storage.Reordering
import dev.marzahn.gloriana.logic.storage.nameThenIdComparator
import dev.marzahn.gloriana.logic.tags.TagChange
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlin.uuid.Uuid

class PersonaRepository internal constructor(
  private val dao: PersonaDao,
  private val writes: PersonaWrites,
  persona: DefaultPersona,
  private val lorebookLinks: LorebookLinkSaves,
  private val avatars: AvatarPicker,
) : LibraryWithShippedDefault {
  private val default = persona.shipped

  fun personas(): Flow<List<Persona>> = dao.observeAll().map { rows -> rows.map { it.persona } }

  val personaCount: Flow<Int> get() = dao.observeCount()

  fun personasInFolder(folderId: Uuid?, sort: PersonaSort): Flow<List<Persona>> = when (sort) {
    PersonaSort.YourOrder -> dao.observeInFolderByOrder(folderId).map { rows -> rows.map { it.persona } }
    PersonaSort.NewestFirst -> dao.observeInFolderNewest(folderId).map { rows -> rows.map { it.persona } }
    PersonaSort.Name -> dao.observeInFolder(folderId).map { rows ->
      rows.map { it.persona }.sortedWith(nameThenIdComparator({ it.fields.name }, Persona::id))
    }
    PersonaSort.LastChatted -> dao.observeInFolderWithLastChatted(folderId).map { rows ->
      val byName = nameThenIdComparator<PersonaLastChattedRow>({ it.persona.name }, { it.persona.id })
      rows.sortedWith(
        compareBy<PersonaLastChattedRow> { it.lastChattedAt == null }
          .thenByDescending { it.lastChattedAt }
          .then(byName),
      ).map { it.persona.persona }
    }
  }

  fun persona(id: Uuid): Flow<Persona?> = dao.observe(id).map { it?.persona }

  override suspend fun idsInListOrder(): List<Uuid> = personas().first().map { it.id }

  override suspend fun chatsOnDelete(id: Uuid): ChatsOnDelete = default.chatsOnDelete(id)

  suspend fun create(
    id: Uuid,
    fields: PersonaFields,
    folderId: Uuid?,
    lorebooks: AttachChanges = AttachChanges.None,
    tags: List<String> = emptyList(),
  ): PersonaSaveResult = saving { writes.insert(id, fields, lorebookLinks.ofPersona(lorebooks), folderId, tags) }

  suspend fun update(
    id: Uuid,
    fields: PersonaFields,
    lorebooks: AttachChanges = AttachChanges.None,
    tags: TagChange = TagChange.Keep,
  ): PersonaSaveResult = saving { writes.update(id, fields, lorebookLinks.ofPersona(lorebooks), tags) }

  suspend fun pickAvatar(file: PickedFile): AvatarPick = avatars.pick(file)

  override suspend fun delete(id: Uuid): DefaultedDeleteResult = failingAs(DefaultedDeleteResult.Failed) {
    default.deleteUnlessDefault(id)
  }

  val order: Reordering get() = writes.order

  fun orderInFolder(folderId: Uuid?): Reordering = writes.orderInFolder(folderId)

  override suspend fun makeDefault(id: Uuid): MakeDefaultResult =
    failingAs(MakeDefaultResult.Failed) { default.make(id) }
}

private suspend fun saving(write: suspend () -> PersonaSaveResult): PersonaSaveResult =
  failingAs({ if (it.isStorageFull()) PersonaSaveResult.StorageFull else PersonaSaveResult.Failed }, write)
