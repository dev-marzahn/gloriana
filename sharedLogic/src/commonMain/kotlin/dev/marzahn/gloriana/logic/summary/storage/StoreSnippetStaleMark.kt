package dev.marzahn.gloriana.logic.summary.storage

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import dev.marzahn.gloriana.logic.summary.StaleCause

private const val WITH_SNIPPETS = 14
private const val WITH_SNIPPET_STALE_MARK = 15

internal object StoreSnippetStaleMark : Migration(WITH_SNIPPETS, WITH_SNIPPET_STALE_MARK) {
  override fun migrate(connection: SQLiteConnection) {
    connection.execSQL("ALTER TABLE `$SNIPPETS_TABLE` ADD COLUMN `staleCause` TEXT")
    connection.execSQL("ALTER TABLE `$SNIPPETS_TABLE` ADD COLUMN `staleMarkedAt` INTEGER")
    connection.execSQL(
      "UPDATE `$SNIPPETS_TABLE` SET `staleCause` = '${StaleCause.Changed.name}', `staleMarkedAt` = `updatedAt` " +
        "WHERE `stale` = 1",
    )
    connection.execSQL("ALTER TABLE `$SNIPPETS_TABLE` DROP COLUMN `stale`")
  }
}
