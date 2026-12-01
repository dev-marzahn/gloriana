package dev.marzahn.gloriana.ui.characters

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.characters.AvatarPick
import dev.marzahn.gloriana.logic.characters.CharacterDraft
import dev.marzahn.gloriana.logic.characters.CharacterSaveResult
import dev.marzahn.gloriana.logic.characters.CharacterSaves
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.lorebook.CharacterLorebookChanges
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.snack_saved
import dev.marzahn.gloriana.ui.state.SaveStart
import dev.marzahn.gloriana.ui.state.UnsavedCopy
import dev.marzahn.gloriana.ui.state.UnsavedSaves
import dev.marzahn.gloriana.ui.state.refusalOrWrite
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString

enum class CharacterSaveRefusal { NoName, BadDepth }

private class Ready(
  val edited: CharacterDraft,
  val loaded: CharacterDraft,
  val links: CharacterLorebookChanges,
  val written: CharacterCopy,
)

class CharacterEditing(
  private val saves: CharacterSaves,
  private val sessions: CharacterSessions,
  private val scope: ApplicationScope,
  private val messages: AppMessages,
) {
  fun save(edited: EditedCharacter, partial: Boolean): CharacterSaveRefusal? {
    val copySaves = sessions.saves(edited)
    return copySaves.startPrepared(
      ready = { session, _ -> session.canSave(edited, partial) },
      prepare = ::readyOrRefused,
      refused = { session, refusal ->
        session.copy(
          nameMissing = refusal == CharacterSaveRefusal.NoName,
          depthInvalid = refusal == CharacterSaveRefusal.BadDepth,
        )
      },
      started = { it.copy(notSaved = null, nameMissing = false, depthInvalid = false) },
    ).refusalOrWrite { startWriting(edited, copySaves, it) }
  }

  fun pickAvatar(edited: EditedCharacter, latestStored: CharacterCopy?, file: PickedFile) {
    scope.launch {
      when (val pick = saves.pickAvatar(file)) {
        is AvatarPick.Picked -> sessions.edit(edited, latestStored, CharacterEdit.SetAvatar(pick.avatar))
        AvatarPick.CantBeOpened, AvatarPick.Failed -> avatarNotPicked(edited, file, AvatarProblem.CantBeOpened)
        AvatarPick.NotAnImage -> avatarNotPicked(edited, file, AvatarProblem.NotAnImage)
        AvatarPick.StorageFull -> avatarNotPicked(edited, file, AvatarProblem.Storage)
      }
    }
  }

  private fun avatarNotPicked(edited: EditedCharacter, file: PickedFile, problem: AvatarProblem) =
    sessions.update(edited) { it.copy(avatarError = AvatarError(file.name, problem)) }

  private fun readyOrRefused(unsaved: UnsavedCopy<CharacterCopy>): SaveStart<Ready, CharacterSaveRefusal> {
    val copy = unsaved.draft
    val saved = copy.toSaved()
    return when {
      copy.nameMissing -> SaveStart.Refused(CharacterSaveRefusal.NoName)
      saved == null -> SaveStart.Refused(CharacterSaveRefusal.BadDepth)
      else -> SaveStart.Started(
        Ready(
          edited = saved,
          loaded = unsaved.baseline.basis,
          links = copy.lorebooks.changesSince(unsaved.baseline.lorebooks),
          written = copy.withSaved(saved),
        ),
      )
    }
  }

  private fun startWriting(
    edited: EditedCharacter,
    copySaves: UnsavedSaves<CharacterSession, CharacterCopy>,
    ready: Ready,
  ) {
    scope.launch {
      when (val result = write(edited, ready)) {
        is CharacterSaveResult.Saved -> {
          copySaves.saved(ready.written) { session ->
            if (edited is EditedCharacter.New) session.copy(unsaved = null, created = result.id) else session
          }
          messages.show(AppMessage(getString(Res.string.snack_saved, ready.edited.fields.name.trim())))
        }
        CharacterSaveResult.NameMissing -> copySaves.notSaved { it.copy(nameMissing = true) }
        CharacterSaveResult.StorageFull -> copySaves.notSaved { it.copy(notSaved = CharacterSaveFailure.Storage) }
        CharacterSaveResult.Gone -> copySaves.notSaved { it.copy(notSaved = CharacterSaveFailure.Gone) }
        CharacterSaveResult.Failed -> copySaves.notSaved { it.copy(notSaved = CharacterSaveFailure.Other) }
      }
    }
  }

  private suspend fun write(edited: EditedCharacter, ready: Ready): CharacterSaveResult {
    return when (edited) {
      is EditedCharacter.New -> saves.create(edited.opening.id, ready.edited, ready.links)
      is EditedCharacter.Stored -> saves.save(edited.id, ready.loaded, ready.edited, ready.links)
    }
  }
}
