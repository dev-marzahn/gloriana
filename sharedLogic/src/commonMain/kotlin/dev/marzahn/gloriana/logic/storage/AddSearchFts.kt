package dev.marzahn.gloriana.logic.storage

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import dev.marzahn.gloriana.logic.characters.storage.CHARACTERS_FTS_TABLE
import dev.marzahn.gloriana.logic.characters.storage.CHARACTERS_TABLE
import dev.marzahn.gloriana.logic.lorebook.storage.LOREBOOKS_FTS_TABLE
import dev.marzahn.gloriana.logic.lorebook.storage.LOREBOOKS_TABLE
import dev.marzahn.gloriana.logic.personas.storage.PERSONAS_TABLE

private data class FtsTableSpec(
  val ftsTable: String,
  val contentTable: String,
  val columns: List<String>,
)

private val ftsSpecs = listOf(
  FtsTableSpec(
    ftsTable = CHARACTERS_FTS_TABLE,
    contentTable = CHARACTERS_TABLE,
    columns = listOf("name", "creator", "tagsText", "description", "creatorNotes"),
  ),
  FtsTableSpec(
    ftsTable = "${PERSONAS_TABLE}_fts",
    contentTable = PERSONAS_TABLE,
    columns = listOf("name", "description", "tagsText"),
  ),
  FtsTableSpec(
    ftsTable = LOREBOOKS_FTS_TABLE,
    contentTable = LOREBOOKS_TABLE,
    columns = listOf("name", "tagsText"),
  ),
)

private val nameSortKeyTables = listOf(CHARACTERS_TABLE, PERSONAS_TABLE, LOREBOOKS_TABLE)

private val sortIndexStatements = listOf(
  "CREATE INDEX IF NOT EXISTS `index_${CHARACTERS_TABLE}_nameSortKey_name_id` " +
    "ON `$CHARACTERS_TABLE` (`nameSortKey`, `name`, `id`)",
  "CREATE INDEX IF NOT EXISTS `index_${PERSONAS_TABLE}_nameSortKey_name_id` " +
    "ON `$PERSONAS_TABLE` (`nameSortKey`, `name`, `id`)",
  "CREATE INDEX IF NOT EXISTS `index_${PERSONAS_TABLE}_position` ON `$PERSONAS_TABLE` (`position`)",
  "CREATE INDEX IF NOT EXISTS `index_${LOREBOOKS_TABLE}_nameSortKey_name_id` " +
    "ON `$LOREBOOKS_TABLE` (`nameSortKey`, `name`, `id`)",
)

private fun backfillNameSortKeys(connection: SQLiteConnection, table: String) {
  connection.execSQL("ALTER TABLE `$table` ADD COLUMN `nameSortKey` TEXT NOT NULL DEFAULT ''")
  val rows = mutableListOf<Pair<Long, String>>()
  connection.prepare("SELECT rowid, name FROM `$table`").use { statement ->
    while (statement.step()) {
      rows.add(statement.getLong(0) to statement.getText(1))
    }
  }
  connection.prepare("UPDATE `$table` SET `nameSortKey` = ? WHERE rowid = ?").use { update ->
    for ((rowId, name) in rows) {
      update.reset()
      update.bindText(1, nameSortKey(name))
      update.bindLong(2, rowId)
      update.step()
    }
  }
}

private fun FtsTableSpec.migrationStatements(): List<String> {
  val columnDefs = columns.joinToString(", ") { "`$it` TEXT NOT NULL" }
  val insertCols = (listOf("docid") + columns).joinToString(", ") { "`$it`" }
  val insertVals = (listOf("NEW.`rowid`") + columns.map { "NEW.`$it`" }).joinToString(", ")
  return listOf(
    "CREATE VIRTUAL TABLE IF NOT EXISTS `$ftsTable` USING FTS4(" +
      "$columnDefs, tokenize=unicode61 `remove_diacritics=1`, content=`$contentTable`)",
    "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_${ftsTable}_BEFORE_UPDATE " +
      "BEFORE UPDATE ON `$contentTable` BEGIN DELETE FROM `$ftsTable` WHERE `docid`=OLD.`rowid`; END",
    "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_${ftsTable}_BEFORE_DELETE " +
      "BEFORE DELETE ON `$contentTable` BEGIN DELETE FROM `$ftsTable` WHERE `docid`=OLD.`rowid`; END",
    "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_${ftsTable}_AFTER_UPDATE " +
      "AFTER UPDATE ON `$contentTable` BEGIN INSERT INTO `$ftsTable`($insertCols) VALUES ($insertVals); END",
    "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_${ftsTable}_AFTER_INSERT " +
      "AFTER INSERT ON `$contentTable` BEGIN INSERT INTO `$ftsTable`($insertCols) VALUES ($insertVals); END",
    "INSERT INTO `$ftsTable`(`$ftsTable`) VALUES('rebuild')",
  )
}

internal val AddSearchFts = object : Migration(20, 21) {
  override fun migrate(connection: SQLiteConnection) {
    nameSortKeyTables.forEach { backfillNameSortKeys(connection, it) }
    sortIndexStatements.forEach(connection::execSQL)
    ftsSpecs.forEach { spec ->
      spec.migrationStatements().forEach(connection::execSQL)
    }
  }
}
