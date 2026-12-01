package dev.marzahn.gloriana.logic.characters

import dev.marzahn.gloriana.logic.assets.AssetHash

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
      CharacterFields(name = "", characterNote = CharacterNote("", NEW_NOTE_DEPTH, NoteRole.System)),
    )

    fun of(character: Character) = CharacterDraft(
      fields = character.fields,
      pronouns = character.pronouns,
      tagsText = tagsText(character.keptFields),
      avatar = character.avatar,
    )
  }
}

private fun tagsText(kept: StoredKeptFields): String = when (kept) {
  is StoredKeptFields.Readable -> kept.fields.tags.joinToString("$TAG_SEPARATOR ")
  StoredKeptFields.Unreadable -> ""
}
