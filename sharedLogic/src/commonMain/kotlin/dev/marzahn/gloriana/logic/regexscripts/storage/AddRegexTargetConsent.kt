package dev.marzahn.gloriana.logic.regexscripts.storage

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

private const val WITH_ADVANCED_RENDERING = 16
private const val WITH_REGEX_TARGET_CONSENT = 17

internal object AddRegexTargetConsent : Migration(WITH_ADVANCED_RENDERING, WITH_REGEX_TARGET_CONSENT) {
  override fun migrate(connection: SQLiteConnection) {
    connection.execSQL(
      "CREATE TABLE IF NOT EXISTS `$REGEX_TARGET_CONSENT_TABLE` (`targetKind` TEXT NOT NULL, " +
        "`targetId` BLOB NOT NULL, `allowed` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
        "PRIMARY KEY(`targetKind`, `targetId`))",
    )
  }
}
