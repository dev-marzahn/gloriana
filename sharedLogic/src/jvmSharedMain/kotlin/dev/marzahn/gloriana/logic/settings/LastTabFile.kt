package dev.marzahn.gloriana.logic.settings

import dev.marzahn.gloriana.logic.assets.LibraryDirectory
import dev.marzahn.gloriana.logic.json.decodedOrNull
import dev.marzahn.gloriana.logic.storage.StoredJson
import dev.marzahn.gloriana.logic.storage.createDirectoriesDurably
import dev.marzahn.gloriana.logic.storage.writeAtomically
import org.koin.core.module.Module
import org.koin.dsl.module
import java.nio.file.Files
import java.nio.file.Path

private const val DEVICE_DIRECTORY = "device"
private const val LAST_TAB_FILE = "last-tab"

internal class LastTabFile(private val library: LibraryDirectory) : LastTabStore {
  private val file: Path get() = library.path().resolve(DEVICE_DIRECTORY).resolve(LAST_TAB_FILE)

  override fun read(): Tab? =
    file.takeIf(Files::isRegularFile)?.let {
      StoredJson.decodedOrNull(Tab.serializer(), Files.readAllBytes(it).decodeToString())
    }

  override fun record(tab: Tab) {
    file.parent.createDirectoriesDurably()
    file.writeAtomically { it.write(StoredJson.encodeToString(Tab.serializer(), tab).encodeToByteArray()) }
  }
}

internal actual val lastTabModule: Module = module {
  single<LastTabStore> { LastTabFile(get()) }
}
