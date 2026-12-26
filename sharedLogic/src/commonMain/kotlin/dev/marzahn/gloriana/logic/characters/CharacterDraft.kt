package dev.marzahn.gloriana.logic.characters

import dev.marzahn.gloriana.logic.assets.AssetHash
import dev.marzahn.gloriana.logic.roles.PromptRole

private const val NEW_NOTE_DEPTH = 4
internal const val TAG_SEPARATOR = ","

data class CharacterDraft(
  val fields: CharacterFields,
  val pronouns: Pronouns = Pronouns.None,
  val tagsText: String = "",
  val avatar: AssetHash? = null,
) {
  val nameMissing: Boolean get() = fields.name.isBlank()

  companion object {
    val New = CharacterDraft(
      CharacterFields(name = "", characterNote = CharacterNote("", NEW_NOTE_DEPTH, PromptRole.System)),
    )

    fun of(character: Character) = CharacterDraft(
      fields = character.fields,
      pronouns = character.pronouns,
      tagsText = character.tags.joinToString("$TAG_SEPARATOR "),
      avatar = character.avatar,
    )
  }
}
