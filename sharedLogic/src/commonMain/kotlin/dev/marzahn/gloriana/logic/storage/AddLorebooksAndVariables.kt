package dev.marzahn.gloriana.logic.storage

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

private const val WITH_SUPERSEDED_SWIPES = 12
private const val WITH_LOREBOOKS_AND_VARIABLES = 13

internal object AddLorebooksAndVariables : Migration(WITH_SUPERSEDED_SWIPES, WITH_LOREBOOKS_AND_VARIABLES) {
  private val statements = listOf(
    "CREATE TABLE IF NOT EXISTS `lorebooks` (`id` BLOB NOT NULL, `name` TEXT NOT NULL, `global` INTEGER NOT NULL, " +
      "`extra` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
    "CREATE INDEX IF NOT EXISTS `index_lorebooks_createdAt` ON `lorebooks` (`createdAt`)",
    "CREATE TABLE IF NOT EXISTS `lorebook_entries` (`id` BLOB NOT NULL, `lorebookId` BLOB NOT NULL, " +
      "`indexInBook` INTEGER NOT NULL, `fields` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`), " +
      "FOREIGN KEY(`lorebookId`) REFERENCES `lorebooks`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )",
    "CREATE INDEX IF NOT EXISTS `index_lorebook_entries_lorebookId` ON `lorebook_entries` (`lorebookId`)",
    "CREATE TABLE IF NOT EXISTS `lorebook_attachments` (`lorebookId` BLOB NOT NULL, `targetKind` TEXT NOT NULL, " +
      "`targetId` BLOB NOT NULL, `broughtByFile` INTEGER NOT NULL, `pickedForCard` INTEGER NOT NULL, " +
      "`attachedAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`lorebookId`, `targetId`), " +
      "FOREIGN KEY(`lorebookId`) REFERENCES `lorebooks`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )",
    "CREATE INDEX IF NOT EXISTS `index_lorebook_attachments_targetId` ON `lorebook_attachments` (`targetId`)",
    "CREATE TABLE IF NOT EXISTS `lorebook_timed_states` (`id` BLOB NOT NULL, `chatId` BLOB NOT NULL, " +
      "`entryId` BLOB NOT NULL, `effect` TEXT NOT NULL, `start` INTEGER NOT NULL, `end` INTEGER NOT NULL, " +
      "`protected` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`), " +
      "FOREIGN KEY(`entryId`) REFERENCES `lorebook_entries`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )",
    "CREATE UNIQUE INDEX IF NOT EXISTS `index_lorebook_timed_states_chatId_entryId_effect` " +
      "ON `lorebook_timed_states` (`chatId`, `entryId`, `effect`)",
    "CREATE INDEX IF NOT EXISTS `index_lorebook_timed_states_entryId` ON `lorebook_timed_states` (`entryId`)",
    "CREATE TABLE IF NOT EXISTS `chat_variables` (`id` BLOB NOT NULL, `chatId` BLOB NOT NULL, " +
      "`name` TEXT NOT NULL, `value` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
    "CREATE UNIQUE INDEX IF NOT EXISTS `index_chat_variables_chatId_name` ON `chat_variables` (`chatId`, `name`)",
    "CREATE TABLE IF NOT EXISTS `global_variables` (`id` BLOB NOT NULL, `name` TEXT NOT NULL, " +
      "`value` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
    "CREATE UNIQUE INDEX IF NOT EXISTS `index_global_variables_name` ON `global_variables` (`name`)",
    "ALTER TABLE `characters` ADD COLUMN `cardLorebookNone` INTEGER NOT NULL DEFAULT 0",
  )

  override fun migrate(connection: SQLiteConnection) {
    statements.forEach(connection::execSQL)
  }
}
