package dev.marzahn.gloriana.logic.characters

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.assets.AssetWriteLock
import dev.marzahn.gloriana.logic.assets.isStorageFull
import dev.marzahn.gloriana.logic.characters.storage.CharacterContent
import dev.marzahn.gloriana.logic.characters.storage.CharacterEdit
import dev.marzahn.gloriana.logic.characters.storage.CharacterWrites
import dev.marzahn.gloriana.logic.characters.storage.SaveKind
import dev.marzahn.gloriana.logic.characters.storage.row
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.json.NoFields
import dev.marzahn.gloriana.logic.lorebook.CharacterLorebookChanges
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookLinkSaves
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid

internal fun interface AvatarFiles {
  fun store(file: PickedFile): AvatarPick
}

class CharacterSaves internal constructor(
  private val writes: CharacterWrites,
  private val avatars: AvatarFiles,
  private val assetLock: AssetWriteLock,
  private val lorebookLinks: LorebookLinkSaves,
) {
  suspend fun save(
    id: Uuid,
    loaded: CharacterDraft,
    edited: CharacterDraft,
    lorebooks: CharacterLorebookChanges = CharacterLorebookChanges(),
  ): CharacterSaveResult = saving(edited) {
    val changes = DraftChanges(loaded, edited)
    val edit = writes.edit(id, lorebookLinks.ofCharacter(lorebooks)) { stored, now ->
      changes.onto(CharacterDraft.of(stored.character))
        .row(SaveKind.Edit, stored.verbatim, now)
    }
    when (edit) {
      CharacterEdit.Edited -> CharacterSaveResult.Saved(id)
      CharacterEdit.Gone -> CharacterSaveResult.Gone
      CharacterEdit.Unreadable -> CharacterSaveResult.Failed
    }
  }

  suspend fun create(
    id: Uuid,
    draft: CharacterDraft,
    lorebooks: CharacterLorebookChanges = CharacterLorebookChanges(),
  ): CharacterSaveResult = saving(draft) {
    val values = SavedValues.of(draft)
    writes.insertNew(id, lorebookLinks.ofCharacter(lorebooks)) { now ->
      CharacterContent(
        values.row(SaveKind.New, NoFields, now),
        assets = emptyList(),
        lorebook = null,
        regexScripts = emptyList(),
      )
    }
    CharacterSaveResult.Saved(id)
  }

  suspend fun pickAvatar(file: PickedFile): AvatarPick =
    failingAs({ if (it.isStorageFull()) AvatarPick.StorageFull else AvatarPick.Failed }) {
      assetLock.whileStoringFile { withContext(Dispatchers.IO) { avatars.store(file) } }
    }

  private suspend fun saving(draft: CharacterDraft, write: suspend () -> CharacterSaveResult): CharacterSaveResult =
    if (draft.nameMissing) {
      CharacterSaveResult.NameMissing
    } else {
      failingAs({ if (it.isStorageFull()) CharacterSaveResult.StorageFull else CharacterSaveResult.Failed }, write)
    }
}
