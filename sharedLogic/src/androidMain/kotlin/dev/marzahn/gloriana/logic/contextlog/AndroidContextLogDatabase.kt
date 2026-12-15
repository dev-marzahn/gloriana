package dev.marzahn.gloriana.logic.contextlog

import android.content.Context
import androidx.room.Room
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import java.nio.file.Path

fun androidContextLogDatabase(context: Context, library: Path): ContextLogDatabase =
  Room.databaseBuilder<ContextLogDatabase>(
    context = context,
    name = library.resolve(CONTEXT_LOG_FILE_NAME).toAbsolutePath().toString(),
    factory = ::ContextLogDatabase_Impl,
  ).buildContextLogDatabase(Dispatchers.IO)
