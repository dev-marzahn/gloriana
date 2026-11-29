package dev.marzahn.gloriana.logic.images

import dev.marzahn.gloriana.logic.settings.LibrarySetting
import dev.marzahn.gloriana.logic.settings.LibrarySettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.serializer

private val LoadImages = LibrarySetting("loadImages", Boolean.serializer())

class ImageLoading(private val settings: LibrarySettings) {
  val allowed: Flow<Boolean> = settings.observe(LoadImages).map { it ?: false }

  suspend fun allow(allowed: Boolean) = settings.write(LoadImages, allowed)
}
