package dev.marzahn.gloriana.logic.storage

import android.content.Context
import androidx.room.Room
import java.nio.file.Path

fun androidGlorianaDatabase(context: Context, library: Path): GlorianaDatabase =
  Room.databaseBuilder<GlorianaDatabase>(
    context = context,
    name = library.resolve(DATABASE_FILE_NAME).toAbsolutePath().toString(),
    factory = ::GlorianaDatabase_Impl,
  ).buildGlorianaDatabase()
