package dev.marzahn.gloriana.logic.regexscripts.storage

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

private const val WITH_ADVANCED_RENDERING = 17
private const val WITH_REGEX_TARGET_CONSENT = 18

internal object AddRegexTargetConsent : Migration(WITH_ADVANCED_RENDERING, WITH_REGEX_TARGET_CONSENT) {
  override fun migrate(connection: SQLiteConnection) {
    connection.execSQL(
      "CREATE TABLE IF NOT EXISTS `regex_target_consent` (`targetKind` TEXT NOT NULL, " +
        "`targetId` BLOB NOT NULL, `allowed` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
        "PRIMARY KEY(`targetKind`, `targetId`))",
    )
  }
}
