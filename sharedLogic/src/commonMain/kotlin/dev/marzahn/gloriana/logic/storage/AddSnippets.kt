package dev.marzahn.gloriana.logic.storage

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

private const val WITH_LOREBOOKS_AND_VARIABLES = 13
private const val WITH_SNIPPETS = 14

internal object AddSnippets : Migration(WITH_LOREBOOKS_AND_VARIABLES, WITH_SNIPPETS) {
  private val statements = listOf(
    "CREATE TABLE IF NOT EXISTS `snippets` (`id` BLOB NOT NULL, `chatId` BLOB NOT NULL, " +
      "`layer` INTEGER NOT NULL, `position` INTEGER NOT NULL, `text` TEXT NOT NULL, " +
      "`stale` INTEGER NOT NULL, `edited` INTEGER NOT NULL, `firstPosition` INTEGER, " +
      "`lastPosition` INTEGER, `coveredBy` BLOB, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
    "CREATE UNIQUE INDEX IF NOT EXISTS `index_snippets_chatId_layer_position` " +
      "ON `snippets` (`chatId`, `layer`, `position`)",
    "CREATE INDEX IF NOT EXISTS `index_snippets_chatId_coveredBy` ON `snippets` (`chatId`, `coveredBy`)",
    "CREATE INDEX IF NOT EXISTS `index_snippets_coveredBy` ON `snippets` (`coveredBy`)",
  )

  override fun migrate(connection: SQLiteConnection) {
    statements.forEach(connection::execSQL)
  }
}
