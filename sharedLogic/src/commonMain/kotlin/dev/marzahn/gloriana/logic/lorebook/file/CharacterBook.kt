package dev.marzahn.gloriana.logic.lorebook.file

import dev.marzahn.gloriana.logic.json.NoFields
import dev.marzahn.gloriana.logic.json.asLiteral
import dev.marzahn.gloriana.logic.json.objectAt
import dev.marzahn.gloriana.logic.json.objects
import dev.marzahn.gloriana.logic.json.orNone
import dev.marzahn.gloriana.logic.json.string
import dev.marzahn.gloriana.logic.lorebook.EntryPosition
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.logic.storage.IdFactory
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

private const val ID_KEY = "id"
private const val USE_REGEX_KEY = "use_regex"
private val USE_REGEX = JsonPrimitive(true)
private const val DISPLAY_INDEX_KEY = "display_index"
private const val BEFORE_CHARACTER = "before_char"
private const val AFTER_CHARACTER = "after_char"

private val ownedTopKeys = ENTRY_FIELDS.mapNotNull { (it.cardKey as? CardKey.Top)?.name }.toSet() +
  CARD_POSITION_KEY + ID_KEY + EXTENSIONS_KEY
private val ownedExtensionKeys =
  ENTRY_FIELDS.mapNotNull { (it.cardKey as? CardKey.InExtensions)?.name }.toSet() + DISPLAY_INDEX_KEY

internal object CharacterBook {
  fun read(book: JsonObject, characterName: String, ids: IdFactory, names: CharacterFileNames): Lorebook =
    ids.lorebookFrom(
      name = nameOf(book, characterName),
      entries = book.objects(ENTRIES_KEY)
        .map { FileEntry(it, it.extensions()[DISPLAY_INDEX_KEY].asLiteral()?.intOrNull) },
      extra = FileExtras.CardBook.keeping(book - NAME_KEY - ENTRIES_KEY),
      fields = { entry -> entryFields(entry, names) },
    )

  fun nameOf(book: JsonObject, characterName: String): String = book.nameOr("$characterName's Lorebook")

  fun write(lorebook: Lorebook, names: CharacterFileNames): JsonObject = JsonObject(
    mapOf(EXTENSIONS_KEY to NoFields) + FileExtras.CardBook.of(lorebook.extra) + mapOf(
      NAME_KEY to JsonPrimitive(lorebook.name),
      ENTRIES_KEY to JsonArray(lorebook.entries.mapIndexed { index, entry -> entryJson(index, entry.fields, names) }),
    ),
  )

  private fun entryFields(entry: JsonObject, names: CharacterFileNames): LorebookEntryFields {
    val extensions = entry.extensions()
    val read = ENTRY_FIELDS.fold(LorebookEntryFields(extra = extra(entry, extensions))) { fields, field ->
      val place = when (field.cardKey) {
        is CardKey.Top -> entry
        is CardKey.InExtensions -> extensions
      }
      field.readCard(fields, place[field.cardKey.name], names)
    }
    return read.copy(
      position = read.position.takeIf { CARD_POSITION_KEY in extensions }
        ?: positionNamed(entry.string(CARD_POSITION_KEY)),
      addMemo = if (ADD_MEMO_KEY in extensions) read.addMemo else read.comment.isNotEmpty(),
    )
  }

  private fun extra(entry: JsonObject, extensions: JsonObject): JsonObject {
    val otherTopKeys = (entry - ownedTopKeys).filterNot { (key, value) -> key == USE_REGEX_KEY && value == USE_REGEX }
    return JsonObject(
      FileExtras.CardBook.keeping(otherTopKeys) + FileExtras.CardExtensions.keeping(extensions - ownedExtensionKeys),
    )
  }

  private fun entryJson(index: Int, fields: LorebookEntryFields, names: CharacterFileNames): JsonObject {
    val (top, inExtensions) = ENTRY_FIELDS.partition { it.cardKey is CardKey.Top }
    val extensions = FileExtras.CardExtensions.of(fields.extra) +
      inExtensions.associate { it.cardKey.name to it.cardValue(fields, names) } +
      (DISPLAY_INDEX_KEY to JsonPrimitive(index))
    return JsonObject(
      mapOf(USE_REGEX_KEY to USE_REGEX) +
        FileExtras.CardBook.of(fields.extra) +
        top.associate { it.cardKey.name to it.cardValue(fields, names) } +
        mapOf<String, JsonElement>(
          ID_KEY to JsonPrimitive(index),
          CARD_POSITION_KEY to JsonPrimitive(positionName(fields.position)),
          EXTENSIONS_KEY to JsonObject(extensions),
        ),
    )
  }

  private fun positionName(position: EntryPosition) =
    if (position == EntryPosition.BeforeCharacter) BEFORE_CHARACTER else AFTER_CHARACTER
}

private fun positionNamed(name: String?): EntryPosition =
  if (name == AFTER_CHARACTER) EntryPosition.AfterCharacter else EntryPosition.BeforeCharacter

private fun JsonObject.extensions(): JsonObject = objectAt(EXTENSIONS_KEY).orNone()
