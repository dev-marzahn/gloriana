package dev.marzahn.gloriana.logic.assets

import java.nio.file.Path

fun interface CacheDirectory {
  fun path(): Path
}
