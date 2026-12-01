package dev.marzahn.gloriana.logic.connection.storage

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

internal const val NEUTRAL_TOKEN_FACTOR = "1.0"

private const val WITH_CONTEXT_SIZE_FROM_HOST = 8
private const val WITH_TOKEN_FACTOR = 9

internal object AddTokenFactor : Migration(WITH_CONTEXT_SIZE_FROM_HOST, WITH_TOKEN_FACTOR) {
  override fun migrate(connection: SQLiteConnection) {
    connection.execSQL(
      "ALTER TABLE `$CONNECTIONS_TABLE` ADD COLUMN `tokenFactor` REAL NOT NULL DEFAULT $NEUTRAL_TOKEN_FACTOR",
    )
  }
}
