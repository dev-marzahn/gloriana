package dev.marzahn.gloriana.logic.bulkimport

import dev.marzahn.gloriana.logic.assets.StorageFullException
import dev.marzahn.gloriana.logic.assets.StoreIoException
import dev.marzahn.gloriana.logic.assets.storeIo
import dev.marzahn.gloriana.logic.characters.files.CardLimits
import dev.marzahn.gloriana.logic.characters.files.DamagedFile
import dev.marzahn.gloriana.logic.characters.files.asByteSource
import dev.marzahn.gloriana.logic.characters.files.asSourceStream
import dev.marzahn.gloriana.logic.files.ByteSource
import dev.marzahn.gloriana.logic.files.EntryLargerThanDeclared
import dev.marzahn.gloriana.logic.files.OpenedFile
import dev.marzahn.gloriana.logic.files.OpenedSeekableFile
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.files.SeekableByteSource
import dev.marzahn.gloriana.logic.files.SeekablePickedFile
import dev.marzahn.gloriana.logic.files.ZipArchive
import dev.marzahn.gloriana.logic.files.ZipEntryInfo
import dev.marzahn.gloriana.logic.files.ZipPath
import dev.marzahn.gloriana.logic.files.expandsTooMuch
import org.koin.dsl.module
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

private const val MAX_WORKERS = 4

internal actual val bulkImportPlatformModule = module {
  single<BulkZipOpener> { JvmBulkZipOpener() }
}

internal actual fun bulkImportWorkerCount(): Int =
  Runtime.getRuntime().availableProcessors().coerceIn(1, MAX_WORKERS)

internal class JvmBulkZipOpener : BulkZipOpener {
  override fun open(file: PickedFile): BulkZipOpenResult = openArchive(file)

  private fun openArchive(file: PickedFile): BulkZipOpenResult = when (file) {
    is SeekablePickedFile -> when (val seekable = file.openSeekable()) {
      is OpenedSeekableFile.Opened -> openFromSeekable(seekable.source)
      OpenedSeekableFile.Unavailable -> BulkZipOpenResult.Failed(BulkImportProblem.CantBeOpened)
      OpenedSeekableFile.Unsupported -> openViaTemporaryCopy(file)
    }
    else -> openViaTemporaryCopy(file)
  }

  private fun openFromSeekable(source: SeekableByteSource): BulkZipOpenResult = try {
    validateAndWrap(ZipArchive(source), tempFile = null)
  } catch (_: DamagedFile) {
    runCatching { source.close() }
    BulkZipOpenResult.Failed(BulkImportProblem.Damaged)
  } catch (_: StorageFullException) {
    runCatching { source.close() }
    BulkZipOpenResult.Failed(BulkImportProblem.StorageFull)
  } catch (_: StoreIoException) {
    runCatching { source.close() }
    BulkZipOpenResult.Failed(BulkImportProblem.CantBeOpened)
  } catch (_: IOException) {
    runCatching { source.close() }
    BulkZipOpenResult.Failed(BulkImportProblem.CantBeOpened)
  }

  private fun openViaTemporaryCopy(file: PickedFile): BulkZipOpenResult {
    val opened = file.open()
    return if (opened !is OpenedFile.Opened) {
      BulkZipOpenResult.Failed(BulkImportProblem.CantBeOpened)
    } else {
      copyAndOpen(opened.source)
    }
  }

  private fun copyAndOpen(source: ByteSource): BulkZipOpenResult {
    var tempFile: Path? = null
    return try {
      val created = createTempZip(source).also { tempFile = it }
      validateAndWrap(ZipArchive.open(created), created)
    } catch (_: DamagedFile) {
      tempFile?.let { runCatching { Files.deleteIfExists(it) } }
      BulkZipOpenResult.Failed(BulkImportProblem.Damaged)
    } catch (_: StorageFullException) {
      tempFile?.let { runCatching { Files.deleteIfExists(it) } }
      BulkZipOpenResult.Failed(BulkImportProblem.StorageFull)
    } catch (_: StoreIoException) {
      tempFile?.let { runCatching { Files.deleteIfExists(it) } }
      BulkZipOpenResult.Failed(BulkImportProblem.CantBeOpened)
    } catch (_: IOException) {
      tempFile?.let { runCatching { Files.deleteIfExists(it) } }
      BulkZipOpenResult.Failed(BulkImportProblem.CantBeOpened)
    }
  }

  private fun createTempZip(source: ByteSource): Path {
    val path = storeIo { Files.createTempFile("bulk-import-", ".zip") }
    var completed = false
    try {
      source.asSourceStream().use { input ->
        storeIo { Files.newOutputStream(path).use { input.copyTo(it) } }
      }
      completed = true
      return path
    } finally {
      if (!completed) runCatching { Files.deleteIfExists(path) }
    }
  }

  private fun validateAndWrap(archive: ZipArchive, tempFile: Path?): BulkZipOpenResult {
    val problem = checkCentralDirectory(archive.entries)
    val fileEntries = if (problem == null) buildEntries(archive) else emptyList()
    val resolvedProblem = problem ?: if (fileEntries.isEmpty()) BulkImportProblem.Empty else null
    return if (resolvedProblem != null) {
      closeArchive(archive, tempFile)
      BulkZipOpenResult.Failed(resolvedProblem)
    } else {
      BulkZipOpenResult.Opened(OpenedZipEntries(archive, tempFile, fileEntries))
    }
  }

  private fun buildEntries(archive: ZipArchive): List<BulkSourceEntry> = archive.entries
    .filter { !it.isDirectory }
    .map { entry ->
      val safePath = ZipPath.of(entry.name) ?: entry.name
      val displayName = safePath.substringAfterLast('/')
      BulkSourceEntry(
        relativePath = safePath,
        file = ZipEntryPickedFile(displayName, entry, archive),
        oversizedEntry = entry.size > CardLimits.ZIP_ENTRY_BYTES,
      )
    }
    .sortedBy { it.relativePath }

  private fun checkCentralDirectory(entries: List<ZipEntryInfo>): BulkImportProblem? = when {
    entries.any { ZipPath.of(it.name) == null } -> BulkImportProblem.Unsafe
    entries.any { !it.isDirectory && expandsTooMuch(it.size, it.compressedSize) } -> BulkImportProblem.Unsafe
    entries.size > CardLimits.ZIP_ENTRIES -> BulkImportProblem.TooManyEntries
    else -> null
  }
}

private fun closeArchive(archive: ZipArchive, tempFile: Path?) {
  runCatching { archive.close() }
  tempFile?.let { runCatching { Files.deleteIfExists(it) } }
}

private class OpenedZipEntries(
  private val archive: ZipArchive,
  private val tempFile: Path?,
  override val entries: List<BulkSourceEntry>,
) : BulkSourceEntries {
  override fun close() = closeArchive(archive, tempFile)
}

private class ZipEntryPickedFile(
  override val name: String,
  private val entry: ZipEntryInfo,
  private val archive: ZipArchive,
) : PickedFile {
  override fun open(): OpenedFile {
    val stream = try {
      archive.declaredContent(entry)
    } catch (error: EntryLargerThanDeclared) {
      throw BulkZipEntryUnsafeException(error)
    } catch (error: DamagedFile) {
      throw BulkZipEntryDamagedException(error)
    } catch (_: IOException) {
      return OpenedFile.Unavailable
    }
    return OpenedFile.Opened(VerifiedZipByteSource(stream.asByteSource()))
  }
}

private class VerifiedZipByteSource(private val delegate: ByteSource) : ByteSource {
  override fun read(into: ByteArray, offset: Int, length: Int): Int = try {
    delegate.read(into, offset, length)
  } catch (error: EntryLargerThanDeclared) {
    throw BulkZipEntryUnsafeException(error)
  } catch (error: DamagedFile) {
    throw BulkZipEntryDamagedException(error)
  }

  override fun close() = delegate.close()
}
