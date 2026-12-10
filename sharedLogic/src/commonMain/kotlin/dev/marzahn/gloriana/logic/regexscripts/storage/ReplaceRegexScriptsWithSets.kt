package dev.marzahn.gloriana.logic.regexscripts.storage

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

private const val WITH_REGEX_TARGET_CONSENT = 18
private const val WITH_REGEX_SETS = 19

internal object ReplaceRegexScriptsWithSets : Migration(WITH_REGEX_TARGET_CONSENT, WITH_REGEX_SETS) {
  private val statements = listOf(
    "DROP TABLE IF EXISTS `regex_target_consent`",
    "DROP TABLE IF EXISTS `regex_script_links`",
    "DROP TABLE IF EXISTS `regex_scripts`",
    "CREATE TABLE IF NOT EXISTS `$REGEX_SETS_TABLE` (`id` BLOB NOT NULL, `name` TEXT NOT NULL, " +
      "`position` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
    "CREATE INDEX IF NOT EXISTS `index_regex_sets_position` ON `$REGEX_SETS_TABLE` (`position`)",
    "CREATE TABLE IF NOT EXISTS `$REGEX_SET_SCRIPTS_TABLE` (`id` BLOB NOT NULL, `sourceId` TEXT, " +
      "`scriptName` TEXT NOT NULL, `findRegex` TEXT NOT NULL, `replaceString` TEXT NOT NULL, " +
      "`trimStrings` TEXT NOT NULL, `placement` TEXT NOT NULL, `disabled` INTEGER NOT NULL, " +
      "`markdownOnly` INTEGER NOT NULL, `promptOnly` INTEGER NOT NULL, `runOnEdit` INTEGER NOT NULL, " +
      "`substituteRegex` INTEGER NOT NULL, `minDepth` INTEGER, `maxDepth` INTEGER, " +
      "`summarisationOnly` INTEGER NOT NULL, `extra` TEXT NOT NULL, `setId` BLOB NOT NULL, " +
      "`position` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`), " +
      "FOREIGN KEY(`setId`) REFERENCES `$REGEX_SETS_TABLE`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )",
    "CREATE INDEX IF NOT EXISTS `index_regex_set_scripts_setId` ON `$REGEX_SET_SCRIPTS_TABLE` (`setId`)",
    "CREATE TABLE IF NOT EXISTS `$CHAT_REGEX_SETS_TABLE` (`chatId` BLOB NOT NULL, `setId` BLOB NOT NULL, " +
      "`attachedAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`chatId`, `setId`), " +
      "FOREIGN KEY(`setId`) REFERENCES `$REGEX_SETS_TABLE`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )",
    "CREATE INDEX IF NOT EXISTS `index_chat_regex_sets_setId` ON `$CHAT_REGEX_SETS_TABLE` (`setId`)",
    "CREATE INDEX IF NOT EXISTS `index_chat_regex_sets_chatId_attachedAt` " +
      "ON `$CHAT_REGEX_SETS_TABLE` (`chatId`, `attachedAt`)",
  )

  override fun migrate(connection: SQLiteConnection) {
    statements.forEach(connection::execSQL)
  }
}
