package dev.marzahn.gloriana.logic.chat.storage

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

private const val WITH_TOKEN_FACTOR = 9
private const val WITH_CONTINUED_SWIPE = 10

internal object AddContinuedSwipe : Migration(WITH_TOKEN_FACTOR, WITH_CONTINUED_SWIPE) {
  override fun migrate(connection: SQLiteConnection) {
    connection.execSQL("ALTER TABLE `$SWIPE_DRAFTS_TABLE` ADD COLUMN `continuesSwipe` INTEGER")
  }
}
