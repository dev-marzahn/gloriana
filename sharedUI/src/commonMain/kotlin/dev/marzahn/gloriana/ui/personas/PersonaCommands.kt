package dev.marzahn.gloriana.ui.personas

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.assets.AvatarPick
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.lorebook.AttachChanges
import dev.marzahn.gloriana.logic.personas.PersonaRepository
import dev.marzahn.gloriana.logic.personas.PersonaSaveResult
import dev.marzahn.gloriana.logic.tags.TagChange
import dev.marzahn.gloriana.ui.components.toAvatarError
import dev.marzahn.gloriana.ui.lists.DefaultAndDelete
import dev.marzahn.gloriana.ui.lists.LastDeleted
import dev.marzahn.gloriana.ui.lists.ShippedDefaultLibrary
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.snack_made_default_persona
import dev.marzahn.gloriana.ui.resources.snack_saved
import dev.marzahn.gloriana.ui.state.SaveFailure
import dev.marzahn.gloriana.ui.state.SaveStart
import dev.marzahn.gloriana.ui.state.UnsavedCopy
import dev.marzahn.gloriana.ui.state.UnsavedSaves
import dev.marzahn.gloriana.ui.state.refusalOrWrite
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString

enum class PersonaSaveRefusal { NoName }

class PersonaCommands(
  private val repository: PersonaRepository,
  private val sessions: PersonaSessions,
  private val scope: ApplicationScope,
  private val messages: AppMessages,
) {
  val deletions = LastDeleted()

  val onStored = DefaultAndDelete(
    ShippedDefaultLibrary(repository),
    sessions.storedWork,
    deletions,
    scope,
    messages,
    Res.string.snack_made_default_persona,
  )

  fun pickAvatar(edited: EditedPersona, latestStored: PersonaCopy?, file: PickedFile) {
    val token = sessions.beginAvatarPick(edited) ?: return
    scope.launch {
      when (val pick = repository.pickAvatar(file)) {
        is AvatarPick.Picked ->
          sessions.finishAvatarPick(edited, token, latestStored, PersonaIntent.SetAvatar(pick.avatar), null)
        is AvatarPick.Failure ->
          sessions.finishAvatarPick(edited, token, latestStored, null, pick.toAvatarError(file.name))
      }
    }
  }

  fun save(edited: EditedPersona): PersonaSaveRefusal? {
    val saves = sessions.saves(edited)
    return saves.startPrepared(
      ready = { session, _ -> session.canSave(edited) },
      prepare = ::writeOrRefused,
      refused = { session, _ -> session.copy(nameMissing = true) },
      started = { it.copy(notSaved = null, nameMissing = false) },
    ).refusalOrWrite { startWriting(edited, saves, it) }
  }

  private fun writeOrRefused(unsaved: UnsavedCopy<PersonaCopy>): SaveStart<PersonaWrite, PersonaSaveRefusal> =
    if (unsaved.draft.fields.name.isBlank()) {
      SaveStart.Refused(PersonaSaveRefusal.NoName)
    } else {
      SaveStart.Started(
        PersonaWrite(unsaved.draft, AttachChanges.between(unsaved.baseline.lorebooks, unsaved.draft.lorebooks)),
      )
    }

  private fun startWriting(
    edited: EditedPersona,
    saves: UnsavedSaves<PersonaSession, PersonaCopy>,
    write: PersonaWrite,
  ) {
    scope.launch {
      when (write(edited, write)) {
        is PersonaSaveResult.Saved -> {
          saves.saved(write.copy) { it.copy(unsaved = null, saved = edited is EditedPersona.New) }
          messages.show(AppMessage(getString(Res.string.snack_saved, write.copy.fields.name.trim())))
        }
        PersonaSaveResult.StorageFull -> saves.notSaved { it.copy(notSaved = SaveFailure.Storage) }
        PersonaSaveResult.EmptyName, PersonaSaveResult.Gone, PersonaSaveResult.Failed ->
          saves.notSaved { it.copy(notSaved = SaveFailure.Other) }
      }
    }
  }

  private suspend fun write(edited: EditedPersona, write: PersonaWrite): PersonaSaveResult {
    return when (edited) {
      is EditedPersona.New -> repository.create(
        id = edited.opening.id,
        fields = write.copy.fields,
        folderId = edited.targetFolderId,
        lorebooks = write.links,
        tags = write.copy.tags,
      )
      is EditedPersona.Stored -> repository.update(
        id = edited.id,
        fields = write.copy.fields,
        lorebooks = write.links,
        tags = TagChange.Replace(write.copy.tags),
      )
    }
  }
}

class PersonaWrite(val copy: PersonaCopy, val links: AttachChanges)
