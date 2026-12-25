package dev.marzahn.gloriana.android.smoke

import android.content.res.AssetManager
import dev.marzahn.gloriana.logic.assets.AvatarPick
import dev.marzahn.gloriana.logic.characters.CharacterDraft
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.characters.CharacterSaveResult
import dev.marzahn.gloriana.logic.characters.CharacterSaves
import dev.marzahn.gloriana.logic.characters.StoredCharacter
import kotlinx.coroutines.flow.first
import kotlin.uuid.Uuid

private const val CHARACTER_AVATAR = "mira-vale.png"

internal class InventedAvatar(
  private val assets: AssetManager,
  private val characters: CharacterRepository,
  private val characterSaves: CharacterSaves,
) {
  suspend fun giveTo(characterId: Uuid) {
    val stored = characters.storedCharacter(characterId).first()
    check(stored is StoredCharacter.Readable) { "The invented Character can't be read: $stored" }
    val picked = characterSaves.pickAvatar(assets.pickedFile(CHARACTER_AVATAR))
    check(picked is AvatarPick.Picked) { "The invented avatar wasn't stored: $picked" }
    val loaded = CharacterDraft.of(stored.character)
    val saved = characterSaves.save(characterId, loaded, loaded.copy(avatar = picked.avatar))
    check(saved is CharacterSaveResult.Saved) { "The invented Character wasn't saved: $saved" }
  }
}
