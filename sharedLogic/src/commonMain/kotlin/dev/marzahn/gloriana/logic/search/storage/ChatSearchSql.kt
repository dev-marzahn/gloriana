package dev.marzahn.gloriana.logic.search.storage

import androidx.room.RoomRawQuery
import dev.marzahn.gloriana.logic.characters.storage.CHARACTERS_TABLE
import dev.marzahn.gloriana.logic.chat.storage.CHATS_TABLE
import dev.marzahn.gloriana.logic.chat.storage.CHAT_CHARACTERS_TABLE
import dev.marzahn.gloriana.logic.search.ChatSearchQuery
import dev.marzahn.gloriana.logic.search.likePattern
import dev.marzahn.gloriana.logic.search.splitSearchTerms
import dev.marzahn.gloriana.logic.summary.storage.SNIPPETS_TABLE

internal val CHAT_MATCH_TABLES = arrayOf(
  CHATS_TABLE,
  CHAT_CHARACTERS_TABLE,
  CHARACTERS_TABLE,
  SNIPPETS_TABLE,
)

internal fun buildChatSearchQuery(query: ChatSearchQuery): RoomRawQuery {
  val builder = SqlBuilder()
  val patterns = splitSearchTerms(query.text).map(::likePattern)
  builder.append("SELECT c.id, ")
  appendMatchedCharacterSubquery(builder, patterns)
  builder.append(" AS matchedCharacterName, ")
  appendMatchedSummarySubquery(builder, patterns)
  builder.append(" AS matchedSummaryText FROM $CHATS_TABLE c")
  val conditions = mutableListOf<() -> Unit>()
  if (query.characterId != null) {
    conditions.add {
      builder.append(
        "EXISTS (SELECT 1 FROM $CHAT_CHARACTERS_TABLE cc WHERE cc.chatId = c.id AND cc.characterId = ?)",
      )
      builder.bindUuid(query.characterId)
    }
  }
  for (pattern in patterns) {
    conditions.add {
      builder.append(
        """(c.title LIKE ? ESCAPE '\' OR """ +
          "EXISTS (SELECT 1 FROM $CHAT_CHARACTERS_TABLE cc JOIN $CHARACTERS_TABLE ch ON ch.id = cc.characterId " +
          """WHERE cc.chatId = c.id AND ch.name LIKE ? ESCAPE '\') OR """ +
          "EXISTS (SELECT 1 FROM $SNIPPETS_TABLE sn " +
          """WHERE sn.chatId = c.id AND sn.coveredBy IS NULL AND sn.text LIKE ? ESCAPE '\'))""",
      )
      builder.bindText(pattern)
      builder.bindText(pattern)
      builder.bindText(pattern)
    }
  }
  if (conditions.isNotEmpty()) {
    builder.append(" WHERE ")
    conditions.forEachIndexed { index, write ->
      if (index > 0) builder.append(" AND ")
      write()
    }
  }
  return builder.build()
}

private fun appendMatchedCharacterSubquery(builder: SqlBuilder, patterns: List<String>) {
  if (patterns.isEmpty()) {
    builder.append("NULL")
    return
  }
  builder.append(
    "(SELECT ch.name FROM $CHAT_CHARACTERS_TABLE cc JOIN $CHARACTERS_TABLE ch ON ch.id = cc.characterId " +
      "WHERE cc.chatId = c.id AND (",
  )
  patterns.forEachIndexed { index, pattern ->
    if (index > 0) builder.append(" OR ")
    builder.append("ch.name LIKE ? ESCAPE '\\'")
    builder.bindText(pattern)
  }
  builder.append(") ORDER BY cc.position LIMIT 1)")
}

private fun appendMatchedSummarySubquery(builder: SqlBuilder, patterns: List<String>) {
  if (patterns.isEmpty()) {
    builder.append("NULL")
    return
  }
  builder.append("(SELECT sn.text FROM $SNIPPETS_TABLE sn WHERE sn.chatId = c.id AND sn.coveredBy IS NULL AND (")
  patterns.forEachIndexed { index, pattern ->
    if (index > 0) builder.append(" OR ")
    builder.append("sn.text LIKE ? ESCAPE '\\'")
    builder.bindText(pattern)
  }
  builder.append(") ORDER BY sn.layer DESC, sn.position ASC LIMIT 1)")
}
