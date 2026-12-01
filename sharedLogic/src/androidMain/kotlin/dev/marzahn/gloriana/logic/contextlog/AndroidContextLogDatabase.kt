package dev.marzahn.gloriana.logic.contextlog

import android.content.Context
import androidx.room.Room
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO

fun androidContextLogDatabase(context: Context): ContextLogDatabase =
  Room.databaseBuilder<ContextLogDatabase>(
    context = context,
    name = context.filesDir.resolve(CONTEXT_LOG_FILE_NAME).absolutePath,
    factory = ::ContextLogDatabase_Impl,
  ).buildContextLogDatabase(Dispatchers.IO)
