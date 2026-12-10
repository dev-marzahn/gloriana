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
import dev.marzahn.gloriana.logic.personas.storage.PersonaWrites
import dev.marzahn.gloriana.logic.settings.ChatsOnDelete
import dev.marzahn.gloriana.logic.settings.DefaultedDeleteResult
import dev.marzahn.gloriana.logic.settings.LibraryWithShippedDefault
import dev.marzahn.gloriana.logic.settings.MakeDefaultResult
import dev.marzahn.gloriana.logic.storage.Reordering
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

  fun persona(id: Uuid): Flow<Persona?> = dao.observe(id).map { it?.persona }

  override suspend fun idsInListOrder(): List<Uuid> = personas().first().map { it.id }

  override suspend fun chatsOnDelete(id: Uuid): ChatsOnDelete = default.chatsOnDelete(id)

  suspend fun create(
    id: Uuid,
    fields: PersonaFields,
    lorebooks: AttachChanges = AttachChanges.None,
  ): PersonaSaveResult = saving { writes.insert(id, fields, lorebookLinks.ofPersona(lorebooks)) }

  suspend fun update(
    id: Uuid,
    fields: PersonaFields,
    lorebooks: AttachChanges = AttachChanges.None,
  ): PersonaSaveResult = saving { writes.update(id, fields, lorebookLinks.ofPersona(lorebooks)) }

  suspend fun pickAvatar(file: PickedFile): AvatarPick = avatars.pick(file)

  override suspend fun delete(id: Uuid): DefaultedDeleteResult = failingAs(DefaultedDeleteResult.Failed) {
    default.deleteUnlessDefault(id)
  }

  val order: Reordering get() = writes.order

  override suspend fun makeDefault(id: Uuid): MakeDefaultResult =
    failingAs(MakeDefaultResult.Failed) { default.make(id) }

  private suspend fun saving(write: suspend () -> PersonaSaveResult): PersonaSaveResult =
    failingAs({ if (it.isStorageFull()) PersonaSaveResult.StorageFull else PersonaSaveResult.Failed }, write)
}
