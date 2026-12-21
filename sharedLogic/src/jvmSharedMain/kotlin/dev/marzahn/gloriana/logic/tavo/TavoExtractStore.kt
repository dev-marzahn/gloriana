package dev.marzahn.gloriana.logic.tavo

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.assets.CacheDirectory
import dev.marzahn.gloriana.logic.assets.isStorageFull
import dev.marzahn.gloriana.logic.characters.files.SourceReadException
import dev.marzahn.gloriana.logic.characters.files.asSourceStream
import dev.marzahn.gloriana.logic.files.EntryLargerThanDeclared
import dev.marzahn.gloriana.logic.files.OpenedFile
import dev.marzahn.gloriana.logic.tavo.objectbox.LmdbOpenResult
import dev.marzahn.gloriana.logic.tavo.objectbox.LmdbReader
import dev.marzahn.gloriana.logic.tavo.objectbox.ObjectBoxDatabase
import dev.marzahn.gloriana.logic.tavo.objectbox.readObjectBoxSchema
import kotlinx.coroutines.launch
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.listDirectoryEntries

private const val EXTRACT_SUBDIR = "tavo-import"
private const val EXTRACT_PREFIX = "data-"
private const val EXTRACT_SUFFIX = ".mdb"
private const val HEADROOM_DIVISOR = 5L
private const val MIN_HEADROOM_BYTES = 16L * 1024L * 1024L
private const val COPY_BUFFER_BYTES = 64 * 1024

internal class TavoExtractStore(private val cache: CacheDirectory) {
  val directory: Path get() = cache.path().resolve(EXTRACT_SUBDIR)

  fun allocatableBytes(): Long = cache.allocatableBytes(directory)

  fun reclaimClearableCache(neededBytes: Long) = cache.reclaimClearableCache(directory, neededBytes)

  fun createTempFile(): Path {
    val dir = directory
    Files.createDirectories(dir)
    return Files.createTempFile(dir, EXTRACT_PREFIX, EXTRACT_SUFFIX)
  }

  fun deleteQuietly(file: Path) {
    runCatching { Files.deleteIfExists(file) }
  }

  fun sweepStale() {
    val dir = directory
    if (!Files.isDirectory(dir)) return
    dir.listDirectoryEntries().forEach { entry ->
      runCatching { Files.deleteIfExists(entry) }
    }
  }
}

internal class TavoExtractsSweptAtStart(extracts: TavoExtractStore, scope: ApplicationScope) {
  init {
    scope.launch { runCatching { extracts.sweepStale() } }
  }
}

internal sealed interface UsableSpace {
  data class Known(val bytes: Long) : UsableSpace

  data object Unknown : UsableSpace
}

internal fun usableSpaceFrom(readBytes: () -> Long): () -> UsableSpace = {
  val bytes = runCatching { readBytes() }.getOrNull()
  if (bytes != null && bytes >= 0L) UsableSpace.Known(bytes) else UsableSpace.Unknown
}

internal class JvmTavoDatabaseOpener(
  private val extracts: TavoExtractStore,
  private val usableSpace: () -> UsableSpace = usableSpaceFrom(extracts::allocatableBytes),
) : TavoDatabaseOpener {
  override fun open(archive: TavoBackupArchive): TavoDatabaseOpenResult {
    val entry = archive.entries.firstOrNull {
      !it.isDirectory && it.path == OBJECTBOX_DATA_ENTRY && !it.duplicate
    }
    return when {
      entry == null -> TavoDatabaseOpenResult.Absent
      entry.unsafe -> TavoDatabaseOpenResult.Failed(TavoBackupProblem.Unsafe)
      else -> openEntry(archive, entry)
    }
  }

  private fun openEntry(archive: TavoBackupArchive, entry: TavoArchiveEntry): TavoDatabaseOpenResult {
    extracts.sweepStale()
    val expectedBytes = expectedDatabaseBytes(entry.size, archive.maxDatabaseBytes)
    val needed = requiredBytes(expectedBytes)
    val createProblem = ensureExtractDirectory(needed)
    if (createProblem != null) return TavoDatabaseOpenResult.Failed(createProblem)
    val spaceProblem = reserveSpace(needed)
    return if (spaceProblem != null) {
      TavoDatabaseOpenResult.Failed(spaceProblem)
    } else {
      extractAndOpen(archive, entry, needed)
    }
  }

  private fun reserveSpace(neededBytes: Long): TavoBackupProblem? {
    val available = usableSpace()
    return when {
      available !is UsableSpace.Known -> null
      available.bytes < neededBytes -> TavoBackupProblem.NotEnoughStorage(neededBytes)
      else -> try {
        extracts.reclaimClearableCache(neededBytes)
        null
      } catch (_: IOException) {
        TavoBackupProblem.NotEnoughStorage(neededBytes)
      }
    }
  }

  private fun ensureExtractDirectory(neededBytes: Long): TavoBackupProblem? = try {
    Files.createDirectories(extracts.directory)
    null
  } catch (error: IOException) {
    if (error.isStorageFull()) TavoBackupProblem.NotEnoughStorage(neededBytes) else TavoBackupProblem.Damaged
  }

  private fun extractAndOpen(
    archive: TavoBackupArchive,
    entry: TavoArchiveEntry,
    neededBytes: Long,
  ): TavoDatabaseOpenResult {
    val extracted = try {
      extracts.createTempFile()
    } catch (error: IOException) {
      val problem = if (error.isStorageFull()) {
        TavoBackupProblem.NotEnoughStorage(neededBytes)
      } else {
        TavoBackupProblem.Damaged
      }
      return TavoDatabaseOpenResult.Failed(problem)
    }
    var keepFile = false
    return try {
      val copyProblem = copyEntry(archive, entry, extracted, neededBytes)
      val opened = if (copyProblem != null) TavoDatabaseOpenResult.Failed(copyProblem) else openObjectBox(extracted)
      if (opened is TavoDatabaseOpenResult.Opened) keepFile = true
      opened
    } finally {
      if (!keepFile) extracts.deleteQuietly(extracted)
    }
  }

  private fun copyEntry(
    archive: TavoBackupArchive,
    entry: TavoArchiveEntry,
    target: Path,
    neededBytes: Long,
  ): TavoBackupProblem? = when (val opened = archive.openEntry(entry)) {
    OpenedFile.Unavailable -> TavoBackupProblem.Damaged
    is OpenedFile.Opened -> copyStream(opened.source.asSourceStream(), target, neededBytes)
  }

  private fun copyStream(input: InputStream, target: Path, neededBytes: Long): TavoBackupProblem? = try {
    input.use { source ->
      Files.newOutputStream(target).use { output ->
        source.copyTo(output, COPY_BUFFER_BYTES)
      }
    }
    null
  } catch (_: EntryLargerThanDeclared) {
    TavoBackupProblem.Unsafe
  } catch (_: SourceReadException) {
    TavoBackupProblem.CantBeOpened
  } catch (error: IOException) {
    if (error.isStorageFull()) TavoBackupProblem.NotEnoughStorage(neededBytes) else TavoBackupProblem.Damaged
  }

  private fun openObjectBox(file: Path): TavoDatabaseOpenResult = when (val lmdb = LmdbReader.open(file)) {
    is LmdbOpenResult.UnsupportedPageSize ->
      TavoDatabaseOpenResult.Failed(TavoBackupProblem.UnsupportedPageSize(lmdb.pageSize))
    LmdbOpenResult.Unreadable -> TavoDatabaseOpenResult.Failed(TavoBackupProblem.Damaged)
    is LmdbOpenResult.Opened -> readSchemaOrClose(lmdb.reader, file)
  }

  private fun readSchemaOrClose(lmdb: LmdbReader, file: Path): TavoDatabaseOpenResult = try {
    val schema = readObjectBoxSchema(lmdb)
    TavoDatabaseOpenResult.Opened(ObjectBoxDatabase(lmdb, schema) { extracts.deleteQuietly(file) })
  } catch (_: CorruptObjectBoxException) {
    runCatching { lmdb.close() }
    TavoDatabaseOpenResult.Failed(TavoBackupProblem.Damaged)
  } catch (_: IOException) {
    runCatching { lmdb.close() }
    TavoDatabaseOpenResult.Failed(TavoBackupProblem.Damaged)
  }
}

internal fun expectedDatabaseBytes(entrySize: Long, maxDatabaseBytes: Long): Long =
  if (entrySize < 0L) maxDatabaseBytes else entrySize

internal fun requiredBytes(uncompressedSize: Long): Long {
  val size = uncompressedSize.coerceAtLeast(0L)
  val headroom = maxOf(size / HEADROOM_DIVISOR, MIN_HEADROOM_BYTES)
  return size + headroom
}
