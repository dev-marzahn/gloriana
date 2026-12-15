package dev.marzahn.gloriana.logic.personas

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.assets.AssetHash
import dev.marzahn.gloriana.logic.assets.AvatarPick
import dev.marzahn.gloriana.logic.assets.AvatarPicker
import dev.marzahn.gloriana.logic.assets.isStorageFull
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.lorebook.AttachChanges
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookLinkSaves
import dev.marzahn.gloriana.logic.personas.storage.AvatarAttachResult
import dev.marzahn.gloriana.logic.personas.storage.PersonaDao
import dev.marzahn.gloriana.logic.personas.storage.PersonaWrites
import dev.marzahn.gloriana.logic.storage.IdFactory
import kotlinx.coroutines.flow.first
import kotlin.uuid.Uuid

internal sealed interface PersonaImportResult {
  data class Imported(val id: Uuid) : PersonaImportResult

  data class Updated(val id: Uuid) : PersonaImportResult

  data class AlreadyInLibrary(val id: Uuid) : PersonaImportResult

  data object EmptyName : PersonaImportResult

  data object StorageFull : PersonaImportResult

  data object Failed : PersonaImportResult
}

internal class PersonaImport(
  private val dao: PersonaDao,
  private val writes: PersonaWrites,
  private val lorebookLinks: LorebookLinkSaves,
  private val ids: IdFactory,
  private val avatars: AvatarPicker,
) {
  suspend fun importOrFind(
    name: String,
    description: String,
    avatarFile: PickedFile?,
  ): PersonaImportResult {
    val trimmed = name.trim()
    val existing = if (trimmed.isEmpty()) {
      null
    } else {
      dao.observeAll().first().firstOrNull {
        it.persona.fields.name == trimmed && it.persona.fields.description == description
      }
    }
    return when {
      trimmed.isEmpty() -> PersonaImportResult.EmptyName
      existing != null -> attachMissingAvatar(existing.persona, avatarFile)
      else -> insertPersona(trimmed, description, avatarFile)
    }
  }

  private suspend fun attachMissingAvatar(existing: Persona, avatarFile: PickedFile?): PersonaImportResult {
    if (existing.fields.avatar != null || avatarFile == null) {
      return PersonaImportResult.AlreadyInLibrary(existing.id)
    }
    return when (val pick = avatars.pick(avatarFile)) {
      is AvatarPick.Picked -> saveAttachedAvatar(existing.id, pick.avatar)
      AvatarPick.StorageFull -> PersonaImportResult.StorageFull
      AvatarPick.CantBeOpened, AvatarPick.NotAnImage, AvatarPick.Failed ->
        PersonaImportResult.AlreadyInLibrary(existing.id)
    }
  }

  private suspend fun saveAttachedAvatar(id: Uuid, avatar: AssetHash): PersonaImportResult =
    failingAs(::saveFailure) {
      when (writes.attachAvatarIfMissing(id, avatar)) {
        AvatarAttachResult.Attached -> PersonaImportResult.Updated(id)
        AvatarAttachResult.AlreadyHasAvatar -> PersonaImportResult.AlreadyInLibrary(id)
        AvatarAttachResult.Gone -> PersonaImportResult.Failed
      }
    }

  private suspend fun insertPersona(name: String, description: String, avatarFile: PickedFile?): PersonaImportResult {
    val pick = avatarFile?.let { avatars.pick(it) }
    if (pick == AvatarPick.StorageFull) return PersonaImportResult.StorageFull
    val avatar = (pick as? AvatarPick.Picked)?.avatar
    return saveNewPersona(name, description, avatar)
  }

  private suspend fun saveNewPersona(name: String, description: String, avatar: AssetHash?): PersonaImportResult {
    val fields = PersonaFields(name = name, description = description, avatar = avatar)
    return failingAs(::saveFailure) {
      val saved = writes.insert(ids.newId(), fields, lorebookLinks.ofPersona(AttachChanges.None), folderId = null)
      when (saved) {
        is PersonaSaveResult.Saved -> PersonaImportResult.Imported(saved.id)
        PersonaSaveResult.EmptyName -> PersonaImportResult.EmptyName
        PersonaSaveResult.StorageFull -> PersonaImportResult.StorageFull
        PersonaSaveResult.Gone, PersonaSaveResult.Failed -> PersonaImportResult.Failed
      }
    }
  }

  private fun saveFailure(error: Exception): PersonaImportResult =
    if (error.isStorageFull()) PersonaImportResult.StorageFull else PersonaImportResult.Failed
}
