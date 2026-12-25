package dev.marzahn.gloriana.logic.chat

import androidx.room.execSQL
import androidx.room.useWriterConnection
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase

internal suspend fun GlorianaDatabase.refuseInsertsInto(table: String) = useWriterConnection { connection ->
  connection.execSQL(
    "CREATE TRIGGER refuse_$table BEFORE INSERT ON $table BEGIN SELECT RAISE(ABORT, 'refused'); END",
  )
}
