package dev.marzahn.gloriana.logic.chat.storage

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

private const val WITH_FAILED_LOG = 11
private const val WITH_SUPERSEDED_SWIPES = 12

internal object AddSupersededSwipes : Migration(WITH_FAILED_LOG, WITH_SUPERSEDED_SWIPES) {
  override fun migrate(connection: SQLiteConnection) {
    connection.execSQL("ALTER TABLE `$SWIPES_TABLE` ADD COLUMN `superseded` INTEGER NOT NULL DEFAULT 0")
  }
}
