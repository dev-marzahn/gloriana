package dev.marzahn.gloriana.logic.personas.storage

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

private const val WITH_SNIPPET_STALE_MARK = 15
private const val WITH_PERSONA_AVATAR = 16

internal object AddPersonaAvatar : Migration(WITH_SNIPPET_STALE_MARK, WITH_PERSONA_AVATAR) {
  override fun migrate(connection: SQLiteConnection) {
    connection.execSQL("ALTER TABLE `$PERSONAS_TABLE` ADD COLUMN `avatarHash` TEXT")
  }
}
