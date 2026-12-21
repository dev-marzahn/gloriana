package dev.marzahn.gloriana.logic.tavo.objectbox

import dev.marzahn.gloriana.logic.tavo.ConversationMessageIds
import dev.marzahn.gloriana.logic.tavo.ConversationVariantIds
import dev.marzahn.gloriana.logic.tavo.TavoCharacterRow
import dev.marzahn.gloriana.logic.tavo.TavoConversationRow
import dev.marzahn.gloriana.logic.tavo.TavoDatabase
import dev.marzahn.gloriana.logic.tavo.TavoLorebookRow
import dev.marzahn.gloriana.logic.tavo.TavoMessageRow
import dev.marzahn.gloriana.logic.tavo.TavoMessageVariantRow
import dev.marzahn.gloriana.logic.tavo.TavoPersonaRow
import dev.marzahn.gloriana.logic.tavo.TavoPresetRow
import dev.marzahn.gloriana.logic.tavo.TavoRegexRow
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.nio.ByteBuffer
import java.nio.ByteOrder

private const val SCHEMA_PREFIX_BYTE: Byte = 0x00
private const val SCHEMA_END_BYTE: Byte = 0x01
private const val SCHEMA_KEY_BYTES = 8
private const val RELATION_PREFIX = 0x08000000L
private const val RELATION_KEY_BYTES = 12
private const val RELATION_SRC_OFFSET = 4
private const val RELATION_DST_OFFSET = 8
private const val ENTITY_PREFIX = 0x18000000L
private const val ENTITY_KEY_BYTES = 8
private const val ENTITY_ID_LO_OFFSET = 4
private const val ENTITY_ID_SHIFT = 2
private const val HIGH_ID_MASK = 0x3L
private const val HIGH_ID_SHIFT = 32
private const val UINT32_MASK = 0xFFFFFFFFL

private const val MODEL_ENTITY_NAME_VOFF = 10
private const val MODEL_ENTITY_PROPS_VOFF = 12
private const val MODEL_ENTITY_RELS_VOFF = 24
private const val MODEL_PROP_NAME_VOFF = 16
private const val MODEL_PROP_VOFF_VOFF = 20
private const val MODEL_REL_ID_VOFF = 4
private const val MODEL_REL_NAME_VOFF = 12

internal class ObjectBoxSchema(val entities: Map<String, EntitySchema>)

internal class EntitySchema(
  val entityId: Int,
  val properties: Map<String, Int>,
  val relations: Map<String, Int>,
) {
  fun voff(name: String): Int? = properties[name]
}

@Suppress("TooManyFunctions")
internal class ObjectBoxDatabase(
  private val lmdb: LmdbReader,
  private val schema: ObjectBoxSchema,
  private val onClose: () -> Unit = {},
) : TavoDatabase {
  override suspend fun skippedEndpointCount(): Int =
    countActiveEntities(lmdb, schema, "Endpoint")

  override suspend fun characters(): List<TavoCharacterRow> =
    readActiveEntities(lmdb, schema, "Character", ::decodeCharacter)

  override suspend fun personas(): List<TavoPersonaRow> =
    readActiveEntities(lmdb, schema, "Persona", ::decodePersona)

  override suspend fun lorebooks(): List<TavoLorebookRow> =
    readActiveEntities(lmdb, schema, "Lorebook", ::decodeLorebook)

  override suspend fun presets(): List<TavoPresetRow> =
    readActiveEntities(lmdb, schema, "Preset", ::decodePreset)

  override suspend fun regexSets(): List<TavoRegexRow> =
    readActiveEntities(lmdb, schema, "Regex") { id, table, entity ->
      if (table.longField(entity, "recycledAt") != 0L) {
        null
      } else {
        TavoRegexRow(id, table.stringField(entity, "name"), table.stringField(entity, "dbEntries"))
      }
    }

  override suspend fun conversations(): List<TavoConversationRow> {
    val entity = schema.entities["Conversation"] ?: return emptyList()
    val charactersByConv = readToMany(lmdb, entity, "characters")
    val lorebooksByConv = readToMany(lmdb, entity, "overrideLorebooks")
    val regexIdsByConv = readRegexIdsByConversation(lmdb, schema)
    return readActiveEntities(lmdb, schema, "Conversation") { id, table, schemaDef ->
      decodeConversation(
        id = id,
        table = table,
        entity = schemaDef,
        characterIds = charactersByConv[id].orEmpty(),
        overrideLorebookIds = lorebooksByConv[id].orEmpty(),
        regexIds = regexIdsByConv[id].orEmpty(),
      )
    }
  }

  override suspend fun messageIdsByConversation(activeConversationIds: Set<Long>): ConversationMessageIds {
    val byConversation = HashMap<Long, MutableList<Long>>()
    scanActiveConversationEntities(lmdb, schema, "Message", activeConversationIds) { conversationId, id, _, _ ->
      byConversation.getOrPut(conversationId) { mutableListOf() }.add(id)
    }
    byConversation.values.forEach { it.sort() }
    return byConversation
  }

  override suspend fun variantIdsByConversation(activeConversationIds: Set<Long>): ConversationVariantIds {
    val byConversation = HashMap<Long, MutableMap<Long, MutableList<Long>>>()
    scanActiveConversationEntities(
      lmdb,
      schema,
      "MessageVariant",
      activeConversationIds,
    ) { conversationId, id, table, entity ->
      val floorMessageId = table.longField(entity, "floorMessageId")
      byConversation
        .getOrPut(conversationId) { HashMap() }
        .getOrPut(floorMessageId) { mutableListOf() }
        .add(id)
    }
    return byConversation
  }

  override fun readMessage(id: Long): TavoMessageRow? =
    schema.entities["Message"]?.let { entity ->
      lmdb.get(entityKey(entity.entityId, id))?.let { decodeMessage(id, FlatBufferTable.root(it), entity) }
    }

  override fun readMessageVariant(id: Long): TavoMessageVariantRow? =
    schema.entities["MessageVariant"]?.let { entity ->
      lmdb.get(entityKey(entity.entityId, id))?.let { decodeVariant(id, FlatBufferTable.root(it), entity) }
    }

  override fun close() {
    try {
      lmdb.close()
    } finally {
      onClose()
    }
  }
}

internal fun readObjectBoxSchema(lmdb: LmdbReader): ObjectBoxSchema {
  val entities = mutableMapOf<String, EntitySchema>()
  lmdb.scanRange(byteArrayOf(SCHEMA_PREFIX_BYTE), byteArrayOf(SCHEMA_END_BYTE), checkCancelled = {}) { key, value ->
    if (key.size != SCHEMA_KEY_BYTES) return@scanRange
    val entityId = key.beI64(0)
    if (entityId <= 0L || entityId > Int.MAX_VALUE) return@scanRange
    val table = FlatBufferTable.root(value)
    val name = table.string(MODEL_ENTITY_NAME_VOFF)
    if (name.isEmpty()) return@scanRange
    val properties = table.tableVector(MODEL_ENTITY_PROPS_VOFF).associate { prop ->
      prop.string(MODEL_PROP_NAME_VOFF) to prop.u16(MODEL_PROP_VOFF_VOFF)
    }
    val relations = table.tableVector(MODEL_ENTITY_RELS_VOFF).associate { rel ->
      rel.string(MODEL_REL_NAME_VOFF) to rel.u32(MODEL_REL_ID_VOFF)
    }
    entities[name] = EntitySchema(entityId.toInt(), properties, relations)
  }
  return ObjectBoxSchema(entities)
}

private suspend fun scanConversationEntities(
  lmdb: LmdbReader,
  entity: EntitySchema,
  onRow: (conversationId: Long, id: Long, table: FlatBufferTable) -> Unit,
) {
  scanEntities(lmdb, entity) { id, table ->
    onRow(table.longField(entity, "conversationId"), id, table)
  }
}

private suspend fun scanActiveConversationEntities(
  lmdb: LmdbReader,
  schema: ObjectBoxSchema,
  entityName: String,
  activeConversationIds: Set<Long>,
  onRow: (conversationId: Long, id: Long, table: FlatBufferTable, entity: EntitySchema) -> Unit,
) {
  val entity = schema.entities[entityName] ?: return
  scanConversationEntities(lmdb, entity) { conversationId, id, table ->
    if (conversationId in activeConversationIds) onRow(conversationId, id, table, entity)
  }
}

private suspend fun readRegexIdsByConversation(lmdb: LmdbReader, schema: ObjectBoxSchema): Map<Long, List<Long>> {
  val entity = schema.entities["RegexConversationRef"] ?: return emptyMap()
  val regexesByRef = readToMany(lmdb, entity, "regexes")
  val byConversation = HashMap<Long, MutableList<Long>>()
  scanConversationEntities(lmdb, entity) { conversationId, id, _ ->
    val linked = regexesByRef[id].orEmpty()
    if (conversationId > 0L && linked.isNotEmpty()) {
      byConversation.getOrPut(conversationId) { mutableListOf() } += linked
    }
  }
  return byConversation.mapValues { (_, ids) -> ids.distinct() }
}

private suspend fun countActiveEntities(lmdb: LmdbReader, schema: ObjectBoxSchema, name: String): Int {
  val entity = schema.entities[name] ?: return 0
  var count = 0
  scanEntities(lmdb, entity) { _, table ->
    if (table.longField(entity, "recycledAt") == 0L) count++
  }
  return count
}

private suspend fun <T> readActiveEntities(
  lmdb: LmdbReader,
  schema: ObjectBoxSchema,
  name: String,
  decode: (id: Long, table: FlatBufferTable, entity: EntitySchema) -> T?,
): List<T> {
  val entity = schema.entities[name] ?: return emptyList()
  val result = mutableListOf<T>()
  scanEntities(lmdb, entity) { id, table ->
    decode(id, table, entity)?.let { result += it }
  }
  return result
}

private suspend fun scanEntities(
  lmdb: LmdbReader,
  entity: EntitySchema,
  onRow: (id: Long, table: FlatBufferTable) -> Unit,
) {
  val start = bigEndianU32(ENTITY_PREFIX or (entity.entityId.toLong() shl ENTITY_ID_SHIFT))
  val end = bigEndianU32(ENTITY_PREFIX or ((entity.entityId.toLong() + 1L) shl ENTITY_ID_SHIFT))
  val context = currentCoroutineContext()
  lmdb.scanRange(start, end, checkCancelled = context::ensureActive) { key, value ->
    if (key.size != ENTITY_KEY_BYTES) return@scanRange
    val p4 = key.beU32(0)
    val idLo = key.beU32(ENTITY_ID_LO_OFFSET)
    val objectId = ((p4 and HIGH_ID_MASK) shl HIGH_ID_SHIFT) or idLo
    onRow(objectId, FlatBufferTable.root(value))
  }
}

private suspend fun readToMany(lmdb: LmdbReader, entity: EntitySchema, relationName: String): Map<Long, List<Long>> {
  val relId = entity.relations[relationName] ?: return emptyMap()
  val p4 = RELATION_PREFIX or (relId.toLong() shl ENTITY_ID_SHIFT)
  val links = HashMap<Long, MutableList<Long>>()
  val context = currentCoroutineContext()
  lmdb.scanRange(bigEndianU32(p4), bigEndianU32(p4 + 1L), checkCancelled = context::ensureActive) { key, _ ->
    if (key.size != RELATION_KEY_BYTES) return@scanRange
    links.getOrPut(key.beU32(RELATION_SRC_OFFSET)) { mutableListOf() }.add(key.beU32(RELATION_DST_OFFSET))
  }
  return links
}

private fun entityKey(entityId: Int, objectId: Long): ByteArray {
  val hi = (objectId ushr HIGH_ID_SHIFT) and HIGH_ID_MASK
  val p4 = ENTITY_PREFIX or (entityId.toLong() shl ENTITY_ID_SHIFT) or hi
  val lo = objectId and UINT32_MASK
  return ByteBuffer.allocate(ENTITY_KEY_BYTES)
    .order(ByteOrder.BIG_ENDIAN)
    .putInt(p4.toInt())
    .putInt(lo.toInt())
    .array()
}
