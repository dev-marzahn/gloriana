package dev.marzahn.gloriana.logic.tavo

import dev.marzahn.gloriana.logic.tavo.objectbox.compareUnsigned
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.IdentityHashMap

private const val LMDB_MAGIC = 0xBEEFC0DE.toInt()
private const val LMDB_VERSION = 1
private const val PAGE_HEADER_BYTES = 16
private const val NODE_HEADER_BYTES = 8
private const val FLAG_BRANCH = 0x01
private const val FLAG_LEAF = 0x02
private const val FLAG_OVERFLOW = 0x04
private const val FLAG_BIGDATA = 0x01
private const val META_MAGIC_OFFSET = 16
private const val META_VERSION_OFFSET = 20
private const val META_PAGE_SIZE_OFFSET = 40
private const val META_MAIN_ENTRIES_OFFSET = 120
private const val META_MAIN_ROOT_OFFSET = 128
private const val META_LAST_PG_OFFSET = 136
private const val META_TXNID_OFFSET = 144

internal class SyntheticObjectBoxBuilder(
  private val pageSize: Int = 4096,
  private val meta0TxnId: Long = 1L,
  private val meta1TxnId: Long = 2L,
) {
  private val entries = mutableListOf<Pair<ByteArray, ByteArray>>()
  private val schemas = mutableMapOf<String, SchemaDef>()

  init {
    registerDefaultSchema()
  }

  fun addCharacter(row: TavoCharacterRow, recycledAt: Long = 0L) {
    val entity = schemas.getValue("Character")
    val fb = buildFlatBuffer(entity.maxVoff) {
      i64(entity.voff("id"), row.id)
      str(entity.voff("name"), row.name)
      str(entity.voff("personality"), row.personality)
      str(entity.voff("scenario"), row.scenario)
      str(entity.voff("firstMes"), row.firstMessage)
      str(entity.voff("mesExample"), row.exampleMessages)
      str(entity.voff("avatar"), row.avatar)
      str(entity.voff("description"), row.description)
      str(entity.voff("creatorNotes"), row.creatorNotes)
      str(entity.voff("systemPrompt"), row.systemPrompt)
      str(entity.voff("postHistoryInstructions"), row.postHistoryInstructions)
      strVec(entity.voff("alternateGreetings"), row.alternateGreetings)
      strVec(entity.voff("tags"), row.tags)
      str(entity.voff("creator"), row.creator)
      str(entity.voff("characterVersion"), row.characterVersion)
      str(entity.voff("dbExtensions"), row.extensionsJson)
      str(entity.voff("nickname"), row.nickname)
      strVec(entity.voff("source"), row.source)
      strVec(entity.voff("groupOnlyGreetings"), row.groupOnlyGreetings)
      row.creationDate?.let { i64(entity.voff("creationDate"), it) }
      row.modificationDate?.let { i64(entity.voff("modificationDate"), it) }
      str(entity.voff("dbCreatorNotesMultilingual"), row.creatorNotesMultilingualJson)
      i64(entity.voff("recycledAt"), recycledAt)
    }
    entries += entityKey(entity.id, row.id) to fb
  }

  fun addPersona(row: TavoPersonaRow, active: Boolean = false, recycledAt: Long = 0L) {
    val entity = schemas.getValue("Persona")
    val fb = buildFlatBuffer(entity.maxVoff) {
      i64(entity.voff("id"), row.id)
      str(entity.voff("avatar"), row.avatar)
      str(entity.voff("name"), row.name)
      str(entity.voff("description"), row.description)
      bool(entity.voff("active"), active)
      i64(entity.voff("recycledAt"), recycledAt)
    }
    entries += entityKey(entity.id, row.id) to fb
  }

  fun addLorebook(row: TavoLorebookRow, recycledAt: Long = 0L) {
    val entity = schemas.getValue("Lorebook")
    val fb = buildFlatBuffer(entity.maxVoff) {
      i64(entity.voff("id"), row.id)
      str(entity.voff("name"), row.name)
      str(entity.voff("dbEntries"), row.entriesJson)
      i64(entity.voff("recycledAt"), recycledAt)
    }
    entries += entityKey(entity.id, row.id) to fb
  }

  fun addPreset(row: TavoPresetRow, active: Boolean = false, recycledAt: Long = 0L) {
    val entity = schemas.getValue("Preset")
    val fb = buildFlatBuffer(entity.maxVoff) {
      i64(entity.voff("id"), row.id)
      str(entity.voff("name"), row.name)
      bool(entity.voff("active"), active)
      str(entity.voff("dbBasicPrompts"), row.basicPromptsJson)
      str(entity.voff("dbEntries"), row.entriesJson)
      i64(entity.voff("recycledAt"), recycledAt)
    }
    entries += entityKey(entity.id, row.id) to fb
  }

  fun addRegex(id: Long, name: String, entriesJson: String = "", recycledAt: Long = 0L) {
    val entity = schemas.getValue("Regex")
    val fb = buildFlatBuffer(entity.maxVoff) {
      i64(entity.voff("id"), id)
      str(entity.voff("name"), name)
      str(entity.voff("dbEntries"), entriesJson)
      i64(entity.voff("recycledAt"), recycledAt)
    }
    entries += entityKey(entity.id, id) to fb
  }

  fun addRegexConversationRef(
    id: Long,
    conversationId: Long,
    regexIds: List<Long>,
  ) {
    val entity = schemas.getValue("RegexConversationRef")
    val fb = buildFlatBuffer(entity.maxVoff) {
      i64(entity.voff("id"), id)
      i64(entity.voff("conversationId"), conversationId)
      i64(entity.voff("regexId"), 0L)
    }
    entries += entityKey(entity.id, id) to fb
    val relId = entity.relations.getValue("regexes")
    regexIds.forEach { regexId -> entries += relationKey(relId, id, regexId) to ByteArray(0) }
  }

  fun addEndpoint(id: Long, name: String, recycledAt: Long = 0L) {
    val entity = schemas.getValue("Endpoint")
    val fb = buildFlatBuffer(entity.maxVoff) {
      i64(entity.voff("id"), id)
      str(entity.voff("name"), name)
      i64(entity.voff("recycledAt"), recycledAt)
    }
    entries += entityKey(entity.id, id) to fb
  }

  fun addConversation(row: TavoConversationRow, recycledAt: Long = 0L) {
    val entity = schemas.getValue("Conversation")
    val fb = buildFlatBuffer(entity.maxVoff) {
      i64(entity.voff("id"), row.id)
      str(entity.voff("title"), row.title)
      i64(entity.voff("personaId"), row.personaId)
      i64(entity.voff("overridePresetId"), row.overridePresetId)
      i64(entity.voff("recycledAt"), recycledAt)
    }
    entries += entityKey(entity.id, row.id) to fb
    val charRelId = entity.relations.getValue("characters")
    row.characterIds.forEach { charId -> entries += relationKey(charRelId, row.id, charId) to ByteArray(0) }
    val lbRelId = entity.relations.getValue("overrideLorebooks")
    row.overrideLorebookIds.forEach { lbId -> entries += relationKey(lbRelId, row.id, lbId) to ByteArray(0) }
  }

  fun addMessage(row: TavoMessageRow) {
    val entity = schemas.getValue("Message")
    val fb = buildFlatBuffer(entity.maxVoff) {
      i64(entity.voff("id"), row.id)
      i64(entity.voff("characterId"), row.characterId)
      str(entity.voff("content"), row.content)
      i64(entity.voff("conversationId"), row.conversationId)
      str(entity.voff("reasoning"), row.reasoning)
      bool(entity.voff("hidden"), row.hidden)
    }
    entries += entityKey(entity.id, row.id) to fb
  }

  fun addMessageVariant(row: TavoMessageVariantRow) {
    val entity = schemas.getValue("MessageVariant")
    val fb = buildFlatBuffer(entity.maxVoff) {
      i64(entity.voff("id"), row.id)
      i64(entity.voff("conversationId"), row.conversationId)
      i64(entity.voff("floorMessageId"), row.floorMessageId)
      i64(entity.voff("position"), row.position)
      bool(entity.voff("selected"), row.selected)
      str(entity.voff("content"), row.content)
      str(entity.voff("reasoning"), row.reasoning)
    }
    entries += entityKey(entity.id, row.id) to fb
  }

  fun addRawEntity(entityId: Int, objectId: Long, rawValue: ByteArray) {
    entries += entityKey(entityId, objectId) to rawValue
  }

  fun addRawSchema(entityId: Int, rawValue: ByteArray) {
    entries += schemaKey(entityId) to rawValue
  }

  fun addPersonasSharingOneValue(row: TavoPersonaRow, ids: List<Long>) {
    addPersona(row)
    val sharedValue = entries.removeLast().second
    ids.forEach { addRawEntity(schemas.getValue("Persona").id, it, sharedValue) }
  }

  fun build(): ByteArray {
    val allEntries = buildList {
      schemas.values.forEach { schema -> add(schemaKey(schema.id) to schema.encode()) }
      addAll(entries)
    }.sortedWith { a, b -> compareUnsigned(a.first, b.first) }

    val pages = mutableListOf(ByteArray(pageSize), ByteArray(pageSize))
    val overflowPages = IdentityHashMap<ByteArray, Long>()
    val leafRecords = allEntries.map { (key, value) -> prepareLeafNode(key, value, pages, overflowPages) }
    val leafPages = packLeafPages(leafRecords, pages)
    val rootPage = buildTreeRoot(leafPages, pages)
    val lastPage = (pages.size - 1).toLong()
    val count = allEntries.size.toLong()
    pages[0] = encodeMetaPage(0L, if (meta0TxnId >= meta1TxnId) rootPage else -1L, count, lastPage, meta0TxnId)
    pages[1] = encodeMetaPage(1L, if (meta1TxnId >= meta0TxnId) rootPage else -1L, count, lastPage, meta1TxnId)
    return joinPages(pages)
  }

  private fun prepareLeafNode(
    key: ByteArray,
    value: ByteArray,
    pages: MutableList<ByteArray>,
    overflowPages: MutableMap<ByteArray, Long>,
  ): PreparedNode {
    val maxInline = (pageSize - PAGE_HEADER_BYTES - 2 - NODE_HEADER_BYTES - key.size) / 2
    if (value.size <= maxInline) return PreparedNode(key, value.size, overflowPage = null, inlineValue = value)
    val overflowPage = overflowPages.getOrPut(value) { writeOverflowPages(value, pages) }
    return PreparedNode(key, value.size, overflowPage, inlineValue = null)
  }

  private fun writeOverflowPages(value: ByteArray, pages: MutableList<ByteArray>): Long {
    val ovPageNo = pages.size.toLong()
    val neededPages = (PAGE_HEADER_BYTES + value.size + pageSize - 1) / pageSize
    val ovBytes = ByteArray(neededPages * pageSize)
    writePageHeader(ovBytes, ovPageNo, FLAG_OVERFLOW, 0, 0)
    value.copyInto(ovBytes, PAGE_HEADER_BYTES)
    for (i in 0 until neededPages) {
      pages += ovBytes.copyOfRange(i * pageSize, (i + 1) * pageSize)
    }
    return ovPageNo
  }

  private fun packLeafPages(
    leafRecords: List<PreparedNode>,
    pages: MutableList<ByteArray>,
  ): List<Pair<ByteArray, Long>> {
    val leafPages = mutableListOf<Pair<ByteArray, Long>>()
    val currentNodes = mutableListOf<PreparedNode>()
    var usedBytes = PAGE_HEADER_BYTES
    for (node in leafRecords) {
      val nodeBytes = 2 + NODE_HEADER_BYTES + node.key.size + (node.inlineValue?.size ?: 8)
      if (currentNodes.isNotEmpty() && usedBytes + nodeBytes > pageSize) {
        val pgno = pages.size.toLong()
        pages += encodeLeafPage(pgno, currentNodes)
        leafPages += currentNodes.first().key to pgno
        currentNodes.clear()
        usedBytes = PAGE_HEADER_BYTES
      }
      currentNodes += node
      usedBytes += nodeBytes
    }
    if (currentNodes.isNotEmpty()) {
      val pgno = pages.size.toLong()
      pages += encodeLeafPage(pgno, currentNodes)
      leafPages += currentNodes.first().key to pgno
    }
    return leafPages
  }

  private fun buildTreeRoot(
    leafPages: List<Pair<ByteArray, Long>>,
    pages: MutableList<ByteArray>,
  ): Long = when {
    leafPages.isEmpty() -> -1L
    leafPages.size == 1 -> leafPages.first().second
    else -> {
      var level = leafPages
      while (level.size > 1) level = packBranchLevel(level, pages)
      level.first().second
    }
  }

  private fun packBranchLevel(
    level: List<Pair<ByteArray, Long>>,
    pages: MutableList<ByteArray>,
  ): List<Pair<ByteArray, Long>> {
    val nextLevel = mutableListOf<Pair<ByteArray, Long>>()
    val batch = mutableListOf<Pair<ByteArray, Long>>()
    var used = PAGE_HEADER_BYTES
    for (child in level) {
      val sepLen = if (batch.isEmpty()) 0 else child.first.size
      val need = 2 + NODE_HEADER_BYTES + sepLen
      if (batch.size >= 2 && used + need > pageSize) {
        val pgno = pages.size.toLong()
        pages += encodeBranchPage(pgno, batch)
        nextLevel += batch.first().first to pgno
        batch.clear()
        used = PAGE_HEADER_BYTES
      }
      batch += child
      used += 2 + NODE_HEADER_BYTES + if (batch.size == 1) 0 else child.first.size
    }
    val pgno = pages.size.toLong()
    pages += encodeBranchPage(pgno, batch)
    nextLevel += batch.first().first to pgno
    return nextLevel
  }

  private fun encodeMetaPage(
    pgno: Long,
    rootPage: Long,
    entries: Long,
    lastPage: Long,
    txnid: Long,
  ): ByteArray {
    val page = ByteArray(pageSize)
    val buf = ByteBuffer.wrap(page).order(ByteOrder.LITTLE_ENDIAN)
    buf.putLong(0, pgno)
    buf.putInt(META_MAGIC_OFFSET, LMDB_MAGIC)
    buf.putInt(META_VERSION_OFFSET, LMDB_VERSION)
    buf.putInt(META_PAGE_SIZE_OFFSET, pageSize)
    buf.putLong(META_MAIN_ENTRIES_OFFSET, entries)
    buf.putLong(META_MAIN_ROOT_OFFSET, rootPage)
    buf.putLong(META_LAST_PG_OFFSET, lastPage)
    buf.putLong(META_TXNID_OFFSET, txnid)
    return page
  }

  private fun encodeLeafPage(pgno: Long, nodes: List<PreparedNode>): ByteArray {
    val page = ByteArray(pageSize)
    val buf = ByteBuffer.wrap(page).order(ByteOrder.LITTLE_ENDIAN)
    var upper = pageSize
    val offsets = IntArray(nodes.size)
    for (index in nodes.indices) {
      val node = nodes[index]
      val payloadSize = node.inlineValue?.size ?: 8
      val nodeSize = NODE_HEADER_BYTES + node.key.size + payloadSize
      upper -= nodeSize
      offsets[index] = upper
      buf.putShort(upper, (node.valueSize and 0xFFFF).toShort())
      buf.putShort(upper + 2, ((node.valueSize ushr 16) and 0xFFFF).toShort())
      buf.putShort(upper + 4, (if (node.overflowPage != null) FLAG_BIGDATA else 0).toShort())
      buf.putShort(upper + 6, node.key.size.toShort())
      node.key.copyInto(page, upper + NODE_HEADER_BYTES)
      if (node.overflowPage != null) {
        buf.putLong(upper + NODE_HEADER_BYTES + node.key.size, node.overflowPage)
      } else {
        node.inlineValue!!.copyInto(page, upper + NODE_HEADER_BYTES + node.key.size)
      }
    }
    val lower = PAGE_HEADER_BYTES + nodes.size * 2
    writePageHeader(page, pgno, FLAG_LEAF, lower, upper)
    offsets.forEachIndexed { idx, offset -> buf.putShort(PAGE_HEADER_BYTES + idx * 2, offset.toShort()) }
    return page
  }

  private fun encodeBranchPage(pgno: Long, children: List<Pair<ByteArray, Long>>): ByteArray {
    val page = ByteArray(pageSize)
    val buf = ByteBuffer.wrap(page).order(ByteOrder.LITTLE_ENDIAN)
    var upper = pageSize
    val offsets = IntArray(children.size)
    for (index in children.indices) {
      val (sepKey, childPage) = children[index]
      val key = if (index == 0) ByteArray(0) else sepKey
      val nodeSize = NODE_HEADER_BYTES + key.size
      upper -= nodeSize
      offsets[index] = upper
      buf.putShort(upper, (childPage and 0xFFFFL).toShort())
      buf.putShort(upper + 2, ((childPage ushr 16) and 0xFFFFL).toShort())
      buf.putShort(upper + 4, ((childPage ushr 32) and 0xFFFFL).toShort())
      buf.putShort(upper + 6, key.size.toShort())
      key.copyInto(page, upper + NODE_HEADER_BYTES)
    }
    val lower = PAGE_HEADER_BYTES + children.size * 2
    writePageHeader(page, pgno, FLAG_BRANCH, lower, upper)
    offsets.forEachIndexed { idx, offset -> buf.putShort(PAGE_HEADER_BYTES + idx * 2, offset.toShort()) }
    return page
  }

  private fun writePageHeader(page: ByteArray, pgno: Long, flags: Int, lower: Int, upper: Int) {
    val buf = ByteBuffer.wrap(page).order(ByteOrder.LITTLE_ENDIAN)
    buf.putLong(0, pgno)
    buf.putShort(8, 0)
    buf.putShort(10, flags.toShort())
    buf.putShort(12, lower.toShort())
    buf.putShort(14, upper.toShort())
  }

  private fun registerDefaultSchema() {
    registerCharacterSchema()
    registerConversationSchemas()
    registerLibrarySchemas()
  }

  private fun registerCharacterSchema() {
    register(
      SchemaDef(
        id = 1,
        name = "Character",
        properties = mapOf(
          "id" to 4, "name" to 6, "personality" to 10, "scenario" to 12, "firstMes" to 14, "mesExample" to 16,
          "avatar" to 30, "description" to 32, "creatorNotes" to 34, "systemPrompt" to 46,
          "postHistoryInstructions" to 48, "alternateGreetings" to 50, "tags" to 52, "creator" to 54,
          "characterVersion" to 56, "dbExtensions" to 58, "nickname" to 60, "source" to 62,
          "groupOnlyGreetings" to 64, "creationDate" to 66, "modificationDate" to 68,
          "dbCreatorNotesMultilingual" to 70, "recycledAt" to 74,
        ),
        relations = emptyMap(),
      ),
    )
  }

  private fun registerConversationSchemas() {
    register(
      SchemaDef(
        id = 6,
        name = "Conversation",
        properties = mapOf("id" to 6, "title" to 12, "personaId" to 26, "overridePresetId" to 40, "recycledAt" to 60),
        relations = mapOf("characters" to 1, "overrideLorebooks" to 2),
      ),
    )
    register(
      SchemaDef(
        id = 14,
        name = "Message",
        properties = mapOf(
          "id" to 4, "characterId" to 6, "content" to 8, "conversationId" to 10, "reasoning" to 12, "hidden" to 20,
        ),
        relations = emptyMap(),
      ),
    )
    register(
      SchemaDef(
        id = 26,
        name = "RegexConversationRef",
        properties = mapOf("id" to 4, "conversationId" to 6, "regexId" to 8),
        relations = mapOf("regexes" to 3),
      ),
    )
    register(
      SchemaDef(
        id = 73,
        name = "MessageVariant",
        properties = mapOf(
          "id" to 4, "conversationId" to 6, "floorMessageId" to 8, "position" to 10, "selected" to 12,
          "content" to 22, "reasoning" to 24,
        ),
        relations = emptyMap(),
      ),
    )
  }

  private fun registerLibrarySchemas() {
    register(SchemaDef(9, "Endpoint", mapOf("id" to 4, "name" to 6, "recycledAt" to 10), emptyMap()))
    register(
      SchemaDef(
        10,
        "Persona",
        mapOf("id" to 4, "avatar" to 6, "name" to 10, "description" to 12, "active" to 14, "recycledAt" to 18),
        emptyMap(),
      ),
    )
    register(
      SchemaDef(
        18,
        "Preset",
        mapOf(
          "id" to 4, "name" to 6, "active" to 10, "dbBasicPrompts" to 12, "dbEntries" to 14, "recycledAt" to 20,
        ),
        emptyMap(),
      ),
    )
    register(SchemaDef(25, "Regex", mapOf("id" to 4, "name" to 6, "dbEntries" to 12, "recycledAt" to 18), emptyMap()))
    register(
      SchemaDef(32, "Lorebook", mapOf("id" to 4, "name" to 6, "dbEntries" to 12, "recycledAt" to 18), emptyMap()),
    )
  }

  private fun register(def: SchemaDef) {
    schemas[def.name] = def
  }

  private class SchemaDef(
    val id: Int,
    val name: String,
    val properties: Map<String, Int>,
    val relations: Map<String, Int>,
  ) {
    val maxVoff: Int get() = (properties.values.maxOrNull() ?: 4) + 2

    fun voff(name: String): Int = properties.getValue(name)

    fun encode(): ByteArray = encodeModelEntity(
      name,
      properties = properties.map { (propName, voff) -> modelProperty(propName, voff) },
      relations = relations.map { (relName, relId) ->
        TableContent(14) {
          u32(4, relId)
          str(12, relName)
        }
      },
    )
  }

  private class PreparedNode(
    val key: ByteArray,
    val valueSize: Int,
    val overflowPage: Long?,
    val inlineValue: ByteArray?,
  )
}

internal fun joinPages(pages: List<ByteArray>): ByteArray =
  ByteArrayOutputStream().apply { pages.forEach(::write) }.toByteArray()

internal fun schemaRepeatingProperties(propertyName: String, distinctProperties: Int, listings: Int): ByteArray {
  val properties = List(distinctProperties) { index -> modelProperty(propertyName, voff = 4 + index * 2) }
  return encodeModelEntity(
    name = "Repeating",
    properties = List(listings) { properties[it % distinctProperties] },
    relations = emptyList(),
  )
}

private fun modelProperty(name: String, voff: Int) = TableContent(22) {
  str(16, name)
  u16(20, voff)
}

private fun encodeModelEntity(
  name: String,
  properties: List<TableContent>,
  relations: List<TableContent>,
): ByteArray = buildFlatBuffer(26) {
  str(10, name)
  tableVec(12, properties)
  tableVec(24, relations)
}

private fun schemaKey(entityId: Int): ByteArray =
  ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).putLong(entityId.toLong()).array()

private fun entityKey(entityId: Int, objectId: Long): ByteArray {
  val hi = (objectId ushr 32) and 0x3L
  val p4 = 0x18000000L or (entityId.toLong() shl 2) or hi
  return ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).putInt(p4.toInt()).putInt(objectId.toInt()).array()
}

private fun relationKey(relId: Int, srcId: Long, dstId: Long): ByteArray {
  val p4 = 0x08000000L or (relId.toLong() shl 2)
  return ByteBuffer.allocate(12)
    .order(ByteOrder.BIG_ENDIAN)
    .putInt(p4.toInt())
    .putInt(srcId.toInt())
    .putInt(dstId.toInt())
    .array()
}

private fun buildFlatBuffer(vtableSize: Int, block: FlatBufferBuilder.TableScope.() -> Unit): ByteArray {
  val builder = FlatBufferBuilder()
  val root = builder.table(vtableSize, block)
  return builder.finish(root)
}

private class TableContent(val vtableSize: Int, val write: FlatBufferBuilder.TableScope.() -> Unit)

private class FlatBufferBuilder {
  private val out = ByteArrayOutputStream()
  private val patches = mutableListOf<Pair<Int, Int>>()
  private val stringReferences = mutableListOf<Pair<Int, String>>()

  init {
    writeI32(0)
  }

  fun finish(rootPos: Int): ByteArray {
    val stringPositions = IdentityHashMap<String, Int>()
    for ((offsetPos, value) in stringReferences) {
      patches += offsetPos to stringPositions.getOrPut(value) { writeString(value) }
    }
    val bytes = out.toByteArray()
    val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    buf.putInt(0, rootPos)
    for ((offsetPos, targetPos) in patches) {
      buf.putInt(offsetPos, targetPos - offsetPos)
    }
    return bytes
  }

  fun table(vtableSize: Int, block: TableScope.() -> Unit): Int {
    val scope = TableScope()
    scope.block()
    align(4)
    val vtablePos = out.size()
    val fields = scope.fields
    var cursor = 4
    val offsets = mutableMapOf<Int, Int>()
    for (field in fields) {
      val rem = cursor % field.align
      if (rem != 0) cursor += field.align - rem
      offsets[field.voff] = cursor
      cursor += field.size
    }
    val objectSize = cursor
    writeU16(vtableSize)
    writeU16(objectSize)
    var voff = 4
    while (voff < vtableSize) {
      writeU16(offsets[voff] ?: 0)
      voff += 2
    }
    align(4)
    val tablePos = out.size()
    writeI32(tablePos - vtablePos)
    var written = 4
    val deferred = mutableListOf<Pair<Int, () -> Int>>()
    for (field in fields) {
      val target = offsets.getValue(field.voff)
      while (written < target) {
        out.write(0)
        written++
      }
      val fieldPos = tablePos + target
      field.write(this, fieldPos, deferred)
      written += field.size
    }
    for ((offsetPos, writeTarget) in deferred) {
      val targetPos = writeTarget()
      patches += offsetPos to targetPos
    }
    return tablePos
  }

  fun referToString(offsetPos: Int, value: String) {
    stringReferences += offsetPos to value
  }

  private fun writeString(value: String): Int {
    align(4)
    val pos = out.size()
    val utf8 = value.encodeToByteArray()
    writeI32(utf8.size)
    out.write(utf8)
    out.write(0)
    return pos
  }

  fun writeStringVector(values: List<String>): Int {
    align(4)
    val vecPos = out.size()
    writeI32(values.size)
    val elemPositions = IntArray(values.size) {
      val elemPos = out.size()
      writeI32(0)
      elemPos
    }
    values.forEachIndexed { idx, value -> referToString(elemPositions[idx], value) }
    return vecPos
  }

  fun writeTableVector(tables: List<TableContent>): Int {
    align(4)
    val vecPos = out.size()
    writeI32(tables.size)
    val elemPositions = IntArray(tables.size) {
      val elemPos = out.size()
      writeI32(0)
      elemPos
    }
    val tablePositions = IdentityHashMap<TableContent, Int>()
    tables.forEachIndexed { idx, content ->
      patches += elemPositions[idx] to tablePositions.getOrPut(content) { table(content.vtableSize, content.write) }
    }
    return vecPos
  }

  private fun align(boundary: Int) {
    val rem = out.size() % boundary
    if (rem != 0) repeat(boundary - rem) { out.write(0) }
  }

  fun writeByte(v: Int) = out.write(v)

  fun writeU16(v: Int) {
    out.write(v and 0xFF)
    out.write((v ushr 8) and 0xFF)
  }

  fun writeI32(v: Int) {
    val buf = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array()
    out.write(buf)
  }

  fun writeI64(v: Long) {
    val buf = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(v).array()
    out.write(buf)
  }

  class Field(
    val voff: Int,
    val size: Int,
    val align: Int,
    val write: (FlatBufferBuilder, Int, MutableList<Pair<Int, () -> Int>>) -> Unit,
  )

  class TableScope {
    val fields = mutableListOf<Field>()

    fun bool(voff: Int, value: Boolean) {
      fields += Field(voff, 1, 1) { b, _, _ -> b.writeByte(if (value) 1 else 0) }
    }

    fun u16(voff: Int, value: Int) {
      fields += Field(voff, 2, 2) { b, _, _ -> b.writeU16(value) }
    }

    fun u32(voff: Int, value: Int) {
      fields += Field(voff, 4, 4) { b, _, _ -> b.writeI32(value) }
    }

    fun i64(voff: Int, value: Long) {
      fields += Field(voff, 8, 8) { b, _, _ -> b.writeI64(value) }
    }

    fun str(voff: Int, value: String) {
      fields += Field(voff, 4, 4) { b, fieldPos, _ ->
        b.writeI32(0)
        b.referToString(fieldPos, value)
      }
    }

    fun strVec(voff: Int, values: List<String>) {
      fields += Field(voff, 4, 4) { b, fieldPos, deferred ->
        b.writeI32(0)
        deferred += fieldPos to { b.writeStringVector(values) }
      }
    }

    fun tableVec(voff: Int, tables: List<TableContent>) {
      fields += Field(voff, 4, 4) { b, fieldPos, deferred ->
        b.writeI32(0)
        deferred += fieldPos to { b.writeTableVector(tables) }
      }
    }
  }
}
