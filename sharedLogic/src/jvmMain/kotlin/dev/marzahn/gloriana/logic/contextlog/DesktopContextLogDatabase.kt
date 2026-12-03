package dev.marzahn.gloriana.logic.contextlog

import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.SQLiteDriver
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import java.nio.file.Files
import java.nio.file.Path

fun desktopContextLogDatabase(dataDirectory: Path, queries: CoroutineDispatcher = Dispatchers.IO): ContextLogDatabase =
  desktopBuilder(dataDirectory).buildContextLogDatabase(queries)

fun desktopContextLogDatabase(
  dataDirectory: Path,
  driver: SQLiteDriver,
  queries: CoroutineDispatcher = Dispatchers.IO,
): ContextLogDatabase = desktopBuilder(dataDirectory).buildContextLogDatabase(queries, driver)

private fun desktopBuilder(dataDirectory: Path): RoomDatabase.Builder<ContextLogDatabase> {
  Files.createDirectories(dataDirectory)
  return Room.databaseBuilder<ContextLogDatabase>(
    name = dataDirectory.resolve(CONTEXT_LOG_FILE_NAME).toString(),
    factory = ::ContextLogDatabase_Impl,
  )
}
