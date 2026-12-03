package dev.marzahn.gloriana.logic.storage

import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.SQLiteDriver
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import java.nio.file.Files
import java.nio.file.Path

fun desktopGlorianaDatabase(dataDirectory: Path, queries: CoroutineDispatcher = Dispatchers.IO): GlorianaDatabase =
  desktopBuilder(dataDirectory).buildGlorianaDatabase(queries)

fun desktopGlorianaDatabase(
  dataDirectory: Path,
  driver: SQLiteDriver,
  queries: CoroutineDispatcher = Dispatchers.IO,
): GlorianaDatabase = desktopBuilder(dataDirectory).buildGlorianaDatabase(queries, driver)

private fun desktopBuilder(dataDirectory: Path): RoomDatabase.Builder<GlorianaDatabase> {
  Files.createDirectories(dataDirectory)
  return Room.databaseBuilder<GlorianaDatabase>(
    name = dataDirectory.resolve(DATABASE_FILE_NAME).toString(),
    factory = ::GlorianaDatabase_Impl,
  )
}
