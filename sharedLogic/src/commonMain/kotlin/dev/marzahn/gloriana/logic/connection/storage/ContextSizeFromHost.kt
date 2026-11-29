package dev.marzahn.gloriana.logic.connection.storage

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

private const val WITH_USER_ORDER = 7
private const val WITH_CONTEXT_SIZE_FROM_HOST = 8

internal object ContextSizeFromHost : Migration(WITH_USER_ORDER, WITH_CONTEXT_SIZE_FROM_HOST) {
  private val statements = listOf(
    "ALTER TABLE `connections` DROP COLUMN `contextSize`",
    "ALTER TABLE `connections` DROP COLUMN `maxReplyTokens`",
    "ALTER TABLE `connections` ADD COLUMN `hostContextModel` TEXT",
    "ALTER TABLE `connections` ADD COLUMN `hostContextTokens` INTEGER",
  )

  override fun migrate(connection: SQLiteConnection) {
    statements.forEach(connection::execSQL)
  }
}
