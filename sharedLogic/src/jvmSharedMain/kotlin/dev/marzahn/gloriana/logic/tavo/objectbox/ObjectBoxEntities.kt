package dev.marzahn.gloriana.logic.tavo.objectbox

import dev.marzahn.gloriana.logic.tavo.TavoCharacterRow
import dev.marzahn.gloriana.logic.tavo.TavoConversationRow
import dev.marzahn.gloriana.logic.tavo.TavoLorebookRow
import dev.marzahn.gloriana.logic.tavo.TavoMessageRow
import dev.marzahn.gloriana.logic.tavo.TavoMessageVariantRow
import dev.marzahn.gloriana.logic.tavo.TavoPersonaRow
import dev.marzahn.gloriana.logic.tavo.TavoPresetRow

internal fun decodeCharacter(id: Long, table: FlatBufferTable, entity: EntitySchema) = TavoCharacterRow(
  id = id,
  name = table.stringField(entity, "name"),
  personality = table.stringField(entity, "personality"),
  scenario = table.stringField(entity, "scenario"),
  firstMessage = table.stringField(entity, "firstMes"),
  exampleMessages = table.stringField(entity, "mesExample"),
  avatar = table.stringField(entity, "avatar"),
  description = table.stringField(entity, "description"),
  creatorNotes = table.stringField(entity, "creatorNotes"),
  systemPrompt = table.stringField(entity, "systemPrompt"),
  postHistoryInstructions = table.stringField(entity, "postHistoryInstructions"),
  alternateGreetings = table.stringVectorField(entity, "alternateGreetings"),
  tags = table.stringVectorField(entity, "tags"),
  creator = table.stringField(entity, "creator"),
  characterVersion = table.stringField(entity, "characterVersion"),
  extensionsJson = table.stringField(entity, "dbExtensions"),
  nickname = table.stringField(entity, "nickname"),
  source = table.stringVectorField(entity, "source"),
  groupOnlyGreetings = table.stringVectorField(entity, "groupOnlyGreetings"),
  creationDate = entity.voff("creationDate")?.let { table.nullableI64(it) }?.takeIf { it > 0L },
  modificationDate = entity.voff("modificationDate")?.let { table.nullableI64(it) }?.takeIf { it > 0L },
  creatorNotesMultilingualJson = table.stringField(entity, "dbCreatorNotesMultilingual"),
)

internal fun decodePersona(id: Long, table: FlatBufferTable, entity: EntitySchema) = TavoPersonaRow(
  id = id,
  name = table.stringField(entity, "name"),
  description = table.stringField(entity, "description"),
  avatar = table.stringField(entity, "avatar"),
)

internal fun decodeLorebook(id: Long, table: FlatBufferTable, entity: EntitySchema) = TavoLorebookRow(
  id = id,
  name = table.stringField(entity, "name"),
  entriesJson = table.entriesJson(entity),
)

internal fun decodePreset(id: Long, table: FlatBufferTable, entity: EntitySchema) = TavoPresetRow(
  id = id,
  name = table.stringField(entity, "name"),
  basicPromptsJson = table.stringField(entity, "dbBasicPrompts"),
  entriesJson = table.entriesJson(entity),
)

internal class ConversationLinks(
  private val characterIds: Map<Long, List<Long>>,
  private val overrideLorebookIds: Map<Long, List<Long>>,
  private val regexIds: Map<Long, List<Long>>,
) {
  fun decodeConversation(id: Long, table: FlatBufferTable, entity: EntitySchema) = TavoConversationRow(
    id = id,
    title = table.stringField(entity, "title"),
    personaId = table.longField(entity, "personaId"),
    overridePresetId = table.longField(entity, "overridePresetId"),
    characterIds = characterIds[id].orEmpty(),
    overrideLorebookIds = overrideLorebookIds[id].orEmpty(),
    regexIds = regexIds[id].orEmpty(),
  )
}

internal fun decodeMessage(id: Long, table: FlatBufferTable, entity: EntitySchema) = TavoMessageRow(
  id = id,
  conversationId = table.longField(entity, "conversationId"),
  characterId = table.longField(entity, "characterId"),
  content = table.stringField(entity, "content"),
  reasoning = table.stringField(entity, "reasoning"),
  hidden = table.boolField(entity, "hidden"),
)

internal fun decodeVariant(id: Long, table: FlatBufferTable, entity: EntitySchema) = TavoMessageVariantRow(
  id = id,
  conversationId = table.longField(entity, "conversationId"),
  floorMessageId = table.longField(entity, "floorMessageId"),
  position = table.longField(entity, "position"),
  selected = table.boolField(entity, "selected"),
  content = table.stringField(entity, "content"),
  reasoning = table.stringField(entity, "reasoning"),
)

internal fun FlatBufferTable.entriesJson(entity: EntitySchema): String = stringField(entity, "dbEntries")

internal fun FlatBufferTable.stringField(entity: EntitySchema, name: String): String =
  entity.voff(name)?.let { string(it) }.orEmpty()

internal fun FlatBufferTable.longField(entity: EntitySchema, name: String): Long =
  entity.voff(name)?.let { i64(it) } ?: 0L

internal fun FlatBufferTable.boolField(entity: EntitySchema, name: String): Boolean =
  entity.voff(name)?.let { bool(it) } ?: false

internal fun FlatBufferTable.stringVectorField(entity: EntitySchema, name: String): List<String> =
  entity.voff(name)?.let { stringVector(it) }.orEmpty()
