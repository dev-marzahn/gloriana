package dev.marzahn.gloriana.logic.contextlog

import android.content.Context
import androidx.room.Room
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import java.nio.file.Path

fun androidContextLogDatabase(
  context: Context,
  library: Path,
  queries: CoroutineDispatcher = Dispatchers.IO,
): ContextLogDatabase =
  Room.databaseBuilder<ContextLogDatabase>(
    context = context,
    name = library.resolve(CONTEXT_LOG_FILE_NAME).toAbsolutePath().toString(),
    factory = ::ContextLogDatabase_Impl,
  ).buildContextLogDatabase(queries)
