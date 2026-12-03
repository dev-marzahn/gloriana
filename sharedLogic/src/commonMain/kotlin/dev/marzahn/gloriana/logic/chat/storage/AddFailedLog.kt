package dev.marzahn.gloriana.logic.chat.storage

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

private const val WITH_CONTINUED_SWIPE = 10
private const val WITH_FAILED_LOG = 11

internal object AddFailedLog : Migration(WITH_CONTINUED_SWIPE, WITH_FAILED_LOG) {
  override fun migrate(connection: SQLiteConnection) {
    connection.execSQL("ALTER TABLE `$SWIPES_TABLE` ADD COLUMN `failedLogId` BLOB")
  }
}
