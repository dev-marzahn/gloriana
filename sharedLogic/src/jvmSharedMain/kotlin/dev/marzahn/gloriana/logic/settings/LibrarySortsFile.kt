package dev.marzahn.gloriana.logic.settings

import dev.marzahn.gloriana.logic.assets.LibraryDirectory
import dev.marzahn.gloriana.logic.storage.StoredJson
import dev.marzahn.gloriana.logic.storage.createDirectoriesDurably
import dev.marzahn.gloriana.logic.storage.writeAtomically
import kotlinx.serialization.serializer
import org.koin.core.module.Module
import org.koin.dsl.module
import java.nio.file.Files
import java.nio.file.Path

private const val DEVICE_DIRECTORY = "device"
private const val LIBRARY_SORTS_FILE = "library-sorts"

internal class LibrarySortsFile(private val library: LibraryDirectory) : LibrarySortStore {
  private val file: Path get() = library.path().resolve(DEVICE_DIRECTORY).resolve(LIBRARY_SORTS_FILE)

  override fun read(): SavedLibrarySorts? =
    file.takeIf(Files::isRegularFile)?.let {
      StoredJson.decodeFromString(serializer<SavedLibrarySorts>(), Files.readAllBytes(it).decodeToString())
    }

  override fun record(sorts: SavedLibrarySorts) {
    file.parent.createDirectoriesDurably()
    file.writeAtomically {
      it.write(StoredJson.encodeToString(sorts).encodeToByteArray())
    }
  }
}

internal actual val librarySortsModule: Module = module {
  single<LibrarySortStore> { LibrarySortsFile(get()) }
}
