package dev.marzahn.gloriana.logic.tavo

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.app.FallbackLog
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.assets.CacheDirectory
import dev.marzahn.gloriana.logic.assets.isStorageFull
import dev.marzahn.gloriana.logic.characters.files.DamagedFile
import dev.marzahn.gloriana.logic.characters.files.SourceReadException
import dev.marzahn.gloriana.logic.characters.files.asSourceStream
import dev.marzahn.gloriana.logic.files.EntryLargerThanDeclared
import dev.marzahn.gloriana.logic.files.OpenedFile
import dev.marzahn.gloriana.logic.files.deleteQuietly
import dev.marzahn.gloriana.logic.tavo.objectbox.LmdbOpenResult
import dev.marzahn.gloriana.logic.tavo.objectbox.LmdbReader
import dev.marzahn.gloriana.logic.tavo.objectbox.ObjectBoxDatabase
import dev.marzahn.gloriana.logic.tavo.objectbox.readObjectBoxSchema
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipException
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

  fun sweepStale() {
    val dir = directory
    if (!Files.isDirectory(dir)) return
    dir.listDirectoryEntries().forEach(::deleteQuietly)
  }
}

internal class TavoExtractsSweptAtStart(extracts: TavoExtractStore, scope: ApplicationScope) {
  init {
    scope.launch { failingAs(Unit) { extracts.sweepStale() } }
  }
}

internal sealed interface UsableSpace {
  data class Known(val bytes: Long) : UsableSpace

  data object Unknown : UsableSpace
}

internal fun usableSpaceFrom(readBytes: () -> Long): () -> UsableSpace = {
  val bytes = fallingBackTo(null, readBytes)
  if (bytes != null && bytes >= 0L) UsableSpace.Known(bytes) else UsableSpace.Unknown
}

internal class JvmTavoDatabaseOpener(
  private val extracts: TavoExtractStore,
  private val usableSpace: () -> UsableSpace = usableSpaceFrom(extracts::allocatableBytes),
) : TavoDatabaseOpener {
  override suspend fun open(archive: TavoBackupArchive): TavoDatabaseOpenResult {
    val entry = archive.entries.firstOrNull {
      !it.isDirectory && it.path == OBJECTBOX_DATA_ENTRY && !it.duplicate
    }
    return when {
      entry == null -> TavoDatabaseOpenResult.Absent
      entry.unsafe -> TavoDatabaseOpenResult.Failed(TavoBackupProblem.Unsafe)
      else -> openEntry(archive, entry)
    }
  }

  private suspend fun openEntry(archive: TavoBackupArchive, entry: TavoArchiveEntry): TavoDatabaseOpenResult {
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
      } catch (error: IOException) {
        FallbackLog.record(error)
        TavoBackupProblem.NotEnoughStorage(neededBytes)
      }
    }
  }

  private fun ensureExtractDirectory(neededBytes: Long): TavoBackupProblem? = extractProblem(neededBytes) {
    Files.createDirectories(extracts.directory)
  }

  private suspend fun extractAndOpen(
    archive: TavoBackupArchive,
    entry: TavoArchiveEntry,
    neededBytes: Long,
  ): TavoDatabaseOpenResult {
    val extracted = try {
      extracts.createTempFile()
    } catch (error: IOException) {
      return TavoDatabaseOpenResult.Failed(recordedExtractProblem(error, neededBytes))
    }
    var keepFile = false
    return try {
      val copyProblem = copyEntry(archive, entry, extracted, neededBytes)
      val opened = if (copyProblem != null) TavoDatabaseOpenResult.Failed(copyProblem) else openObjectBox(extracted)
      if (opened is TavoDatabaseOpenResult.Opened) keepFile = true
      opened
    } finally {
      if (!keepFile) deleteQuietly(extracted)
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
    extractProblem(neededBytes) {
      input.use { source ->
        Files.newOutputStream(target).use { output ->
          source.copyTo(output, COPY_BUFFER_BYTES)
        }
      }
    }
  } catch (_: EntryLargerThanDeclared) {
    TavoBackupProblem.Unsafe
  } catch (error: SourceReadException) {
    recordUnlessDamagedZip(error.cause)
    TavoBackupProblem.CantBeOpened
  } catch (damaged: DamagedFile) {
    recordUnlessDamagedZip(damaged.cause)
    TavoBackupProblem.Damaged
  }

  private suspend fun openObjectBox(file: Path): TavoDatabaseOpenResult = when (val lmdb = LmdbReader.open(file)) {
    is LmdbOpenResult.UnsupportedPageSize ->
      TavoDatabaseOpenResult.Failed(TavoBackupProblem.UnsupportedPageSize(lmdb.pageSize))
    LmdbOpenResult.Unreadable -> TavoDatabaseOpenResult.Failed(TavoBackupProblem.Damaged)
    is LmdbOpenResult.Opened -> readSchemaOrClose(lmdb.reader, file)
  }

  private suspend fun readSchemaOrClose(lmdb: LmdbReader, file: Path): TavoDatabaseOpenResult = try {
    val schema = readObjectBoxSchema(lmdb)
    TavoDatabaseOpenResult.Opened(ObjectBoxDatabase(lmdb, schema) { deleteQuietly(file) })
  } catch (cancelled: CancellationException) {
    fallingBackTo(Unit, lmdb::close)
    throw cancelled
  } catch (corrupt: CorruptObjectBoxException) {
    corrupt.cause?.let(FallbackLog::record)
    closedAsDamaged(lmdb)
  } catch (error: IOException) {
    FallbackLog.record(error)
    closedAsDamaged(lmdb)
  }

  private fun closedAsDamaged(lmdb: LmdbReader): TavoDatabaseOpenResult {
    fallingBackTo(Unit, lmdb::close)
    return TavoDatabaseOpenResult.Failed(TavoBackupProblem.Damaged)
  }
}

private fun extractProblem(neededBytes: Long, write: () -> Unit): TavoBackupProblem? = try {
  write()
  null
} catch (error: IOException) {
  recordedExtractProblem(error, neededBytes)
}

private fun recordedExtractProblem(error: IOException, neededBytes: Long): TavoBackupProblem {
  FallbackLog.record(error)
  return if (error.isStorageFull()) TavoBackupProblem.NotEnoughStorage(neededBytes) else TavoBackupProblem.Damaged
}

private fun recordUnlessDamagedZip(cause: Throwable?) {
  val damagedZip = cause == null || cause is ZipException || cause is EOFException
  if (!damagedZip) FallbackLog.record(cause)
}

internal fun expectedDatabaseBytes(entrySize: Long, maxDatabaseBytes: Long): Long =
  if (entrySize < 0L) maxDatabaseBytes else entrySize

internal fun requiredBytes(uncompressedSize: Long): Long {
  val size = uncompressedSize.coerceAtLeast(0L)
  val headroom = maxOf(size / HEADROOM_DIVISOR, MIN_HEADROOM_BYTES)
  return size + headroom
}
