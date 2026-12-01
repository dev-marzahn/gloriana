package dev.marzahn.gloriana.logic.contextlog

import androidx.room.Room
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import java.nio.file.Files
import java.nio.file.Path

fun desktopContextLogDatabase(dataDirectory: Path, queries: CoroutineDispatcher = Dispatchers.IO): ContextLogDatabase {
  Files.createDirectories(dataDirectory)
  return Room.databaseBuilder<ContextLogDatabase>(
    name = dataDirectory.resolve(CONTEXT_LOG_FILE_NAME).toString(),
    factory = ::ContextLogDatabase_Impl,
  ).buildContextLogDatabase(queries)
}
