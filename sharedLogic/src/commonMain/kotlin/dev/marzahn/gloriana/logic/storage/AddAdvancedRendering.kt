package dev.marzahn.gloriana.logic.storage

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

private const val WITH_SNIPPET_STALE_MARK = 15
private const val WITH_ADVANCED_RENDERING = 16

internal object AddAdvancedRendering : Migration(WITH_SNIPPET_STALE_MARK, WITH_ADVANCED_RENDERING) {
  private val statements = listOf(
    "CREATE TABLE IF NOT EXISTS `regex_scripts` (`id` BLOB NOT NULL, `sourceId` TEXT, `scriptName` TEXT NOT NULL, " +
      "`findRegex` TEXT NOT NULL, `replaceString` TEXT NOT NULL, `trimStrings` TEXT NOT NULL, " +
      "`placement` TEXT NOT NULL, `disabled` INTEGER NOT NULL, `markdownOnly` INTEGER NOT NULL, " +
      "`promptOnly` INTEGER NOT NULL, `runOnEdit` INTEGER NOT NULL, `substituteRegex` INTEGER NOT NULL, " +
      "`minDepth` INTEGER, `maxDepth` INTEGER, `scopes` TEXT NOT NULL, `extra` TEXT NOT NULL, " +
      "`position` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
    "CREATE INDEX IF NOT EXISTS `index_regex_scripts_position` ON `regex_scripts` (`position`)",
    "CREATE TABLE IF NOT EXISTS `regex_script_links` (`scriptId` BLOB NOT NULL, `targetKind` TEXT NOT NULL, " +
      "`targetId` BLOB NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`scriptId`, `targetKind`, `targetId`), " +
      "FOREIGN KEY(`scriptId`) REFERENCES `regex_scripts`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )",
    "CREATE INDEX IF NOT EXISTS `index_regex_script_links_targetId` ON `regex_script_links` (`targetId`)",
    "CREATE TABLE IF NOT EXISTS `message_tier_overrides` (`id` BLOB NOT NULL, `chatId` BLOB NOT NULL, " +
      "`messageId` BLOB NOT NULL, `tier` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
    "CREATE UNIQUE INDEX IF NOT EXISTS `index_message_tier_overrides_messageId` " +
      "ON `message_tier_overrides` (`messageId`)",
    "CREATE INDEX IF NOT EXISTS `index_message_tier_overrides_chatId` ON `message_tier_overrides` (`chatId`)",
    "CREATE TABLE IF NOT EXISTS `chat_tier_overrides` (`id` BLOB NOT NULL, `chatId` BLOB NOT NULL, " +
      "`tier` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
    "CREATE UNIQUE INDEX IF NOT EXISTS `index_chat_tier_overrides_chatId` ON `chat_tier_overrides` (`chatId`)",
    "CREATE TABLE IF NOT EXISTS `chat_scripts_allowed` (`id` BLOB NOT NULL, `chatId` BLOB NOT NULL, " +
      "`allowed` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
    "CREATE UNIQUE INDEX IF NOT EXISTS `index_chat_scripts_allowed_chatId` ON `chat_scripts_allowed` (`chatId`)",
    "CREATE TABLE IF NOT EXISTS `chat_block_states` (`id` BLOB NOT NULL, `chatId` BLOB NOT NULL, " +
      "`kind` TEXT NOT NULL, `summary` TEXT NOT NULL, `open` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
      "PRIMARY KEY(`id`))",
    "CREATE UNIQUE INDEX IF NOT EXISTS `index_chat_block_states_chatId_kind_summary` " +
      "ON `chat_block_states` (`chatId`, `kind`, `summary`)",
  )

  override fun migrate(connection: SQLiteConnection) {
    statements.forEach(connection::execSQL)
  }
}
