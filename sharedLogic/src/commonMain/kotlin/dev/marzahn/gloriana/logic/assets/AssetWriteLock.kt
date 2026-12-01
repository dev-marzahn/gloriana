package dev.marzahn.gloriana.logic.assets

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class AssetWriteLock {
  private val imports = Mutex()
  private val singleFiles = Mutex()

  suspend fun <T> whileImporting(work: suspend () -> T): T = imports.withLock { work() }

  suspend fun <T> whileStoringFile(work: suspend () -> T): T = singleFiles.withLock { work() }

  suspend fun <T> unlessImporting(work: suspend () -> T): T? {
    if (!imports.tryLock()) return null
    return try {
      singleFiles.withLock { work() }
    } finally {
      imports.unlock()
    }
  }
}

fun interface AssetReferences {
  suspend fun referencedHashes(): Set<AssetHash>
}
