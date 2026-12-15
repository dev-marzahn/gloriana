package dev.marzahn.gloriana.ui.characters

import dev.marzahn.gloriana.logic.characters.Character
import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.KeptCardFields
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.characters.StoredKeptFields
import dev.marzahn.gloriana.logic.lorebook.CharacterLorebooks
import dev.marzahn.gloriana.ui.files.ExportState
import dev.marzahn.gloriana.ui.navigation.Opening
import kotlin.uuid.Uuid

val CharacterIds = List(10) { Uuid.random() }

fun character(
  fields: CharacterFields = CharacterFields(name = "Tamsin"),
  pronouns: Pronouns = Pronouns.None,
  kept: KeptCardFields = KeptCardFields(),
  tags: List<String> = emptyList(),
  id: Uuid = CharacterIds[0],
) = Character(
  id = id,
  importedAt = 1L,
  fields = fields,
  avatar = null,
  assets = emptyList(),
  pronouns = pronouns,
  keptFields = StoredKeptFields.Readable(kept),
  tags = tags,
)

fun shownPage(
  character: Character,
  export: ExportState? = null,
  delete: DeleteState = DeleteState(),
  avatarPath: String? = null,
) = CharacterPageState.Shown(
  edited = EditedCharacter.Stored(character.id),
  stored = StoredPage(character, CharacterLorebooks.None, export, delete),
  session = CharacterSession(),
  copy = copyOf(character, CharacterLorebooks.None),
  avatarPath = avatarPath,
  lorebooks = emptyList(),
)

fun newPage(copy: CharacterCopy = CharacterCopy.New) = CharacterPageState.Shown(
  edited = EditedCharacter.New(Opening(CharacterIds[9])),
  stored = null,
  session = CharacterSession(unsaved = unsavedCopyOf(copy)),
  copy = copy,
  avatarPath = null,
  lorebooks = emptyList(),
)
