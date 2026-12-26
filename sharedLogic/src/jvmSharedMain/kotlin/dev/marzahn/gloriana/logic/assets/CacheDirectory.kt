package dev.marzahn.gloriana.logic.assets

import java.nio.file.Files
import java.nio.file.Path

fun interface CacheDirectory {
  fun path(): Path

  fun allocatableBytes(directory: Path): Long = Files.getFileStore(directory).usableSpace

  fun reclaimClearableCache(directory: Path, neededBytes: Long) = Unit
}
