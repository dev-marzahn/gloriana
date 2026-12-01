package dev.marzahn.gloriana.logic.characters

import dev.marzahn.gloriana.logic.assets.AssetHash
import dev.marzahn.gloriana.logic.characters.card.characterFields

internal data class SavedValues(
  val fields: CharacterFields,
  val pronouns: Pronouns,
  val avatar: AssetHash?,
  val editedTags: List<String>?,
) {
  companion object {
    fun of(draft: CharacterDraft) =
      SavedValues(draft.fields, draft.pronouns.normalised(), draft.avatar, tagsOf(draft.tagsText))
  }
}

internal class DraftChanges(private val loaded: CharacterDraft, private val edited: CharacterDraft) {
  fun onto(stored: CharacterDraft) = SavedValues(
    fields = characterFields(
      text = { field -> field.of.changed(stored.fields) },
      list = { field -> field.of.changed(stored.fields) },
      note = CharacterFields::characterNote.changed(stored.fields),
    ),
    pronouns = changed(loaded.pronouns.normalised(), edited.pronouns.normalised(), stored.pronouns).normalised(),
    avatar = changed(loaded.avatar, edited.avatar, stored.avatar),
    editedTags = edited.tagsText.takeIf { it != loaded.tagsText }?.let(::tagsOf),
  )

  private fun <T> ((CharacterFields) -> T).changed(stored: CharacterFields): T =
    changed(this(loaded.fields), this(edited.fields), this(stored))
}

private fun <T> changed(loaded: T, edited: T, stored: T): T = if (edited == loaded) stored else edited

private fun tagsOf(text: String): List<String> = text.split(TAG_SEPARATOR).map(String::trim).filter(String::isNotEmpty)
