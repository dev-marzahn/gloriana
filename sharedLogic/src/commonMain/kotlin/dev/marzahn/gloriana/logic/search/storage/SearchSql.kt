package dev.marzahn.gloriana.logic.search.storage

import androidx.room.RoomRawQuery
import dev.marzahn.gloriana.logic.characters.storage.CHARACTERS_FTS_TABLE
import dev.marzahn.gloriana.logic.characters.storage.CHARACTERS_TABLE
import dev.marzahn.gloriana.logic.chat.storage.CHATS_TABLE
import dev.marzahn.gloriana.logic.chat.storage.CHAT_CHARACTERS_TABLE
import dev.marzahn.gloriana.logic.chat.storage.MESSAGES_TABLE
import dev.marzahn.gloriana.logic.chat.storage.SWIPES_TABLE
import dev.marzahn.gloriana.logic.folders.storage.FOLDERS_TABLE
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.lorebook.storage.LOREBOOKS_FTS_TABLE
import dev.marzahn.gloriana.logic.lorebook.storage.LOREBOOKS_TABLE
import dev.marzahn.gloriana.logic.lorebook.storage.LOREBOOK_ATTACHMENTS_TABLE
import dev.marzahn.gloriana.logic.lorebook.storage.LOREBOOK_ENTRIES_TABLE
import dev.marzahn.gloriana.logic.personas.storage.PERSONAS_TABLE
import dev.marzahn.gloriana.logic.search.CharacterSearchQuery
import dev.marzahn.gloriana.logic.search.CharacterSort
import dev.marzahn.gloriana.logic.search.LorebookSearchQuery
import dev.marzahn.gloriana.logic.search.LorebookSort
import dev.marzahn.gloriana.logic.search.ParsedSearchText
import dev.marzahn.gloriana.logic.search.PersonaSearchQuery
import dev.marzahn.gloriana.logic.search.PersonaSort
import dev.marzahn.gloriana.logic.search.likePattern
import dev.marzahn.gloriana.logic.search.parseSearchText
import dev.marzahn.gloriana.logic.storage.UUID_V7_ID_TIMESTAMP_PREFIX_SQL
import dev.marzahn.gloriana.logic.tags.storage.ITEM_TAGS_TABLE
import kotlin.uuid.Uuid

internal class LibrarySearchPlan(
  private val spec: LibraryKindSql,
  private val filter: LibraryFilterSpec,
  private val useLastChattedJoin: Boolean,
  private val orderBy: String,
) {
  val pageTables: Array<String> = watchedTables(isCount = false)

  val countTables: Array<String> = watchedTables(isCount = true)

  fun pageQuery(limit: Int, offset: Int): RoomRawQuery =
    buildLibraryQuery(spec, filter, useLastChattedJoin, orderBy, limit, offset)

  fun countQuery(): RoomRawQuery =
    buildLibraryQuery(spec, filter, useLastChattedJoin = false, orderBy = null, limit = null, offset = null)

  private fun watchedTables(isCount: Boolean): Array<String> = buildSet {
    add(spec.table)
    if (!isCount) addAll(spec.pageExtraTables)
    if (filter.folderId != null) add(FOLDERS_TABLE)
    if (filter.includeTagIds.isNotEmpty() || filter.excludeTagIds.isNotEmpty()) add(ITEM_TAGS_TABLE)
    if (filter.lorebookTargetKind != null) add(LOREBOOK_ATTACHMENTS_TABLE)
    if (!isCount && useLastChattedJoin) addAll(spec.lastChattedTables)
  }.toTypedArray()
}

internal data class LibraryFilterSpec(
  val text: String,
  val includeTagIds: Set<Uuid>,
  val excludeTagIds: Set<Uuid>,
  val folderId: Uuid?,
  val favouritesOnly: Boolean,
  val lorebookTargetKind: String?,
)

internal data class LibraryKindSql(
  val table: String,
  val ftsTable: String,
  val alias: String,
  val kind: LibraryItemKind,
  val selectColumns: String,
  val searchableColumns: List<String>,
  val lastChattedJoin: String,
  val pageExtraTables: List<String>,
  val lastChattedTables: List<String>,
)

private val characterKindSql = LibraryKindSql(
  table = CHARACTERS_TABLE,
  ftsTable = CHARACTERS_FTS_TABLE,
  alias = "c",
  kind = LibraryItemKind.Character,
  selectColumns = "c.id, c.name, c.avatarHash, c.creator, c.characterVersion",
  searchableColumns = listOf("c.name", "c.creator", "c.tagsText", "c.description", "c.creatorNotes"),
  lastChattedJoin =
    "LEFT JOIN (" +
      "SELECT cc.characterId AS itemId, MAX(s.updatedAt) AS lastChattedAt " +
      "FROM $CHAT_CHARACTERS_TABLE cc " +
      "JOIN $MESSAGES_TABLE m ON m.chatId = cc.chatId AND m.hidden = 0 " +
      "JOIN $SWIPES_TABLE s ON s.messageId = m.id AND s.swipeIndex = m.shownSwipe " +
      "GROUP BY cc.characterId" +
      ") lc ON lc.itemId = c.id",
  pageExtraTables = emptyList(),
  lastChattedTables = listOf(CHAT_CHARACTERS_TABLE, MESSAGES_TABLE, SWIPES_TABLE),
)

internal const val PERSONA_LAST_CHATTED_JOIN_SQL =
  "LEFT JOIN (" +
    "SELECT ch.personaId AS itemId, MAX(s.updatedAt) AS lastChattedAt " +
    "FROM $CHATS_TABLE ch " +
    "JOIN $MESSAGES_TABLE m ON m.chatId = ch.id AND m.hidden = 0 " +
    "JOIN $SWIPES_TABLE s ON s.messageId = m.id AND s.swipeIndex = m.shownSwipe " +
    "GROUP BY ch.personaId" +
    ") lc ON lc.itemId = p.id"

internal const val GLOBAL_LAST_MESSAGE_SQL =
  "(SELECT MAX(s.updatedAt) FROM $MESSAGES_TABLE m " +
    "JOIN $SWIPES_TABLE s ON s.messageId = m.id AND s.swipeIndex = m.shownSwipe WHERE m.hidden = 0)"

internal const val LOREBOOK_LAST_CHATTED_JOIN_SQL =
  "LEFT JOIN (" +
    "SELECT la.lorebookId AS itemId, MAX(ca.lastAt) AS lastChattedAt " +
    "FROM $LOREBOOK_ATTACHMENTS_TABLE la " +
    "JOIN (" +
    "SELECT m.chatId, MAX(s.updatedAt) AS lastAt " +
    "FROM $MESSAGES_TABLE m " +
    "JOIN $SWIPES_TABLE s ON s.messageId = m.id AND s.swipeIndex = m.shownSwipe " +
    "WHERE m.hidden = 0 GROUP BY m.chatId" +
    ") ca ON (" +
    "(la.targetKind = 'chat' AND la.targetId = ca.chatId) OR " +
    "(la.targetKind = 'character' AND EXISTS (" +
    "SELECT 1 FROM $CHAT_CHARACTERS_TABLE cc WHERE cc.chatId = ca.chatId AND cc.characterId = la.targetId" +
    ")) OR " +
    "(la.targetKind = 'persona' AND EXISTS (" +
    "SELECT 1 FROM $CHATS_TABLE ch WHERE ch.id = ca.chatId AND ch.personaId = la.targetId" +
    "))" +
    ") GROUP BY la.lorebookId" +
    ") lc ON lc.itemId = l.id"

internal const val LOREBOOK_LAST_AT_SQL =
  "CASE WHEN l.global = 1 THEN $GLOBAL_LAST_MESSAGE_SQL ELSE lc.lastChattedAt END"

private val personaKindSql = LibraryKindSql(
  table = PERSONAS_TABLE,
  ftsTable = "${PERSONAS_TABLE}_fts",
  alias = "p",
  kind = LibraryItemKind.Persona,
  selectColumns = "p.id",
  searchableColumns = listOf("p.name", "p.description", "p.tagsText"),
  lastChattedJoin = PERSONA_LAST_CHATTED_JOIN_SQL,
  pageExtraTables = emptyList(),
  lastChattedTables = listOf(CHATS_TABLE, MESSAGES_TABLE, SWIPES_TABLE),
)

private val lorebookKindSql = LibraryKindSql(
  table = LOREBOOKS_TABLE,
  ftsTable = LOREBOOKS_FTS_TABLE,
  alias = "l",
  kind = LibraryItemKind.Lorebook,
  selectColumns =
    "l.id, l.name, l.global, " +
      "(SELECT COUNT(*) FROM $LOREBOOK_ENTRIES_TABLE e WHERE e.lorebookId = l.id) AS entryCount",
  searchableColumns = listOf("l.name", "l.tagsText"),
  lastChattedJoin = LOREBOOK_LAST_CHATTED_JOIN_SQL,
  pageExtraTables = listOf(LOREBOOK_ENTRIES_TABLE),
  lastChattedTables = listOf(
    LOREBOOK_ATTACHMENTS_TABLE,
    CHATS_TABLE,
    CHAT_CHARACTERS_TABLE,
    MESSAGES_TABLE,
    SWIPES_TABLE,
  ),
)

internal fun CharacterSearchQuery.toSearchPlan(): LibrarySearchPlan = LibrarySearchPlan(
  spec = characterKindSql,
  filter = LibraryFilterSpec(
    text = text,
    includeTagIds = includeTagIds,
    excludeTagIds = excludeTagIds,
    folderId = folderId,
    favouritesOnly = favouritesOnly,
    lorebookTargetKind = if (hasLorebook) "character" else null,
  ),
  useLastChattedJoin = sort == CharacterSort.LastChatted,
  orderBy = when (sort) {
    CharacterSort.NewestFirst -> "c.importedAt DESC, c.id ASC"
    CharacterSort.Name -> "c.nameSortKey ASC, c.name ASC, c.id ASC"
    CharacterSort.LastChatted ->
      "(lc.lastChattedAt IS NULL) ASC, lc.lastChattedAt DESC, c.nameSortKey ASC, c.name ASC, c.id ASC"
  },
)

internal fun PersonaSearchQuery.toSearchPlan(): LibrarySearchPlan = LibrarySearchPlan(
  spec = personaKindSql,
  filter = LibraryFilterSpec(
    text = text,
    includeTagIds = includeTagIds,
    excludeTagIds = excludeTagIds,
    folderId = folderId,
    favouritesOnly = favouritesOnly,
    lorebookTargetKind = if (hasLorebook) "persona" else null,
  ),
  useLastChattedJoin = sort == PersonaSort.LastChatted,
  orderBy = when (sort) {
    PersonaSort.YourOrder -> "p.position ASC, p.id ASC"
    PersonaSort.NewestFirst -> "$UUID_V7_ID_TIMESTAMP_PREFIX_SQL DESC, p.nameSortKey ASC, p.name ASC, p.id ASC"
    PersonaSort.Name -> "p.nameSortKey ASC, p.name ASC, p.id ASC"
    PersonaSort.LastChatted ->
      "(lc.lastChattedAt IS NULL) ASC, lc.lastChattedAt DESC, p.nameSortKey ASC, p.name ASC, p.id ASC"
  },
)

internal fun LorebookSearchQuery.toSearchPlan(): LibrarySearchPlan = LibrarySearchPlan(
  spec = lorebookKindSql,
  filter = LibraryFilterSpec(
    text = text,
    includeTagIds = includeTagIds,
    excludeTagIds = excludeTagIds,
    folderId = folderId,
    favouritesOnly = favouritesOnly,
    lorebookTargetKind = null,
  ),
  useLastChattedJoin = sort == LorebookSort.LastChatted,
  orderBy = when (sort) {
    LorebookSort.NewestFirst -> "l.createdAt DESC, l.id ASC"
    LorebookSort.Name -> "l.nameSortKey ASC, l.name ASC, l.id ASC"
    LorebookSort.LastChatted ->
      "($LOREBOOK_LAST_AT_SQL IS NULL) ASC, $LOREBOOK_LAST_AT_SQL DESC, l.nameSortKey ASC, l.name ASC, l.id ASC"
  },
)

private fun buildLibraryQuery(
  spec: LibraryKindSql,
  filter: LibraryFilterSpec,
  useLastChattedJoin: Boolean,
  orderBy: String?,
  limit: Int?,
  offset: Int?,
): RoomRawQuery {
  val builder = SqlBuilder()
  val parsed = parseSearchText(filter.text)
  val isCount = limit == null
  if (filter.folderId != null) {
    builder.append(
      "WITH RECURSIVE folder_tree(id) AS (" +
        "SELECT ? UNION ALL " +
        "SELECT f.id FROM $FOLDERS_TABLE f JOIN folder_tree ft ON f.parentId = ft.id" +
        ") ",
    )
    builder.bindUuid(filter.folderId)
  }
  builder.append("SELECT ")
  builder.append(if (isCount) "COUNT(*)" else spec.selectColumns)
  builder.append(" FROM ${spec.table} ${spec.alias}")
  if (parsed is ParsedSearchText.Fts) {
    builder.append(" JOIN ${spec.ftsTable} ON ${spec.ftsTable}.docid = ${spec.alias}.rowid")
  }
  if (!isCount && useLastChattedJoin) {
    builder.append(" ${spec.lastChattedJoin}")
  }
  val conditions = mutableListOf<() -> Unit>()
  appendTextCondition(conditions, builder, spec, parsed)
  appendFilterConditions(conditions, builder, spec, filter)
  if (conditions.isNotEmpty()) {
    builder.append(" WHERE ")
    conditions.forEachIndexed { index, write ->
      if (index > 0) builder.append(" AND ")
      write()
    }
  }
  if (!isCount && orderBy != null) {
    builder.append(" ORDER BY $orderBy LIMIT ? OFFSET ?")
    builder.bindLong(limit.toLong())
    builder.bindLong((offset ?: 0).toLong())
  }
  return builder.build()
}

private fun appendTextCondition(
  conditions: MutableList<() -> Unit>,
  builder: SqlBuilder,
  spec: LibraryKindSql,
  parsed: ParsedSearchText,
) {
  when (parsed) {
    ParsedSearchText.Empty -> Unit
    ParsedSearchText.NoMatch -> conditions.add { builder.append("0") }
    is ParsedSearchText.Fts -> {
      conditions.add {
        builder.append("${spec.ftsTable} MATCH ?")
        builder.bindText(parsed.matchExpression)
      }
    }
    is ParsedSearchText.Substring -> {
      for (term in parsed.terms) {
        val pattern = likePattern(term)
        conditions.add {
          builder.append("(")
          spec.searchableColumns.forEachIndexed { index, column ->
            if (index > 0) builder.append(" OR ")
            builder.append("$column LIKE ? ESCAPE '\\'")
            builder.bindText(pattern)
          }
          builder.append(")")
        }
      }
    }
  }
}

private fun appendFilterConditions(
  conditions: MutableList<() -> Unit>,
  builder: SqlBuilder,
  spec: LibraryKindSql,
  filter: LibraryFilterSpec,
) {
  val alias = spec.alias
  if (filter.folderId != null) {
    conditions.add { builder.append("$alias.folderId IN (SELECT id FROM folder_tree)") }
  }
  if (filter.favouritesOnly) {
    conditions.add { builder.append("$alias.favourite = 1") }
  }
  if (filter.lorebookTargetKind != null) {
    conditions.add {
      builder.append(
        "EXISTS (SELECT 1 FROM $LOREBOOK_ATTACHMENTS_TABLE la " +
          "WHERE la.targetKind = '${filter.lorebookTargetKind}' AND la.targetId = $alias.id)",
      )
    }
  }
  for (tagId in filter.includeTagIds.sortedBy { it.toString() }) {
    conditions.add {
      builder.append(
        "EXISTS (SELECT 1 FROM $ITEM_TAGS_TABLE it " +
          "WHERE it.itemKind = '${spec.kind.stored}' AND it.itemId = $alias.id AND it.tagId = ?)",
      )
      builder.bindUuid(tagId)
    }
  }
  if (filter.excludeTagIds.isNotEmpty()) {
    val sorted = filter.excludeTagIds.sortedBy { it.toString() }
    conditions.add {
      val placeholders = sorted.joinToString(", ") { "?" }
      builder.append(
        "NOT EXISTS (SELECT 1 FROM $ITEM_TAGS_TABLE it " +
          "WHERE it.itemKind = '${spec.kind.stored}' AND it.itemId = $alias.id AND it.tagId IN ($placeholders))",
      )
      sorted.forEach(builder::bindUuid)
    }
  }
}
