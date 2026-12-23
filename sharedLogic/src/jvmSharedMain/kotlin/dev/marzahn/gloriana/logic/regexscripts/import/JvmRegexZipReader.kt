package dev.marzahn.gloriana.logic.regexscripts.import

import dev.marzahn.gloriana.logic.assets.isStorageFull
import dev.marzahn.gloriana.logic.characters.files.CardLimits
import dev.marzahn.gloriana.logic.characters.files.DamagedFile
import dev.marzahn.gloriana.logic.characters.files.SourceReadException
import dev.marzahn.gloriana.logic.characters.files.asSourceStream
import dev.marzahn.gloriana.logic.files.EntryLargerThanDeclared
import dev.marzahn.gloriana.logic.files.JSON_FILE_LIMIT_BYTES
import dev.marzahn.gloriana.logic.files.LimitedRead
import dev.marzahn.gloriana.logic.files.OpenedFile
import dev.marzahn.gloriana.logic.files.OpenedSeekableFile
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.files.SeekableByteSource
import dev.marzahn.gloriana.logic.files.SeekablePickedFile
import dev.marzahn.gloriana.logic.files.ZipArchive
import dev.marzahn.gloriana.logic.files.ZipEntryInfo
import dev.marzahn.gloriana.logic.files.ZipPath
import dev.marzahn.gloriana.logic.files.deleteQuietly
import dev.marzahn.gloriana.logic.files.expandsTooMuch
import dev.marzahn.gloriana.logic.files.readWithin
import dev.marzahn.gloriana.logic.files.utf8Text
import org.koin.core.module.Module
import org.koin.dsl.bind
import org.koin.dsl.module
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

internal actual val regexSetImportModule: Module = module {
  single { JvmRegexZipReader() } bind RegexZipReader::class
}

internal class JvmRegexZipReader : RegexZipReader {
  override fun read(file: PickedFile): RegexZipReadResult =
    if (file is SeekablePickedFile) {
      when (val seekable = file.openSeekable()) {
        OpenedSeekableFile.Unavailable -> RegexZipReadResult.Failed(RegexSetZipImportFailure.CantBeOpened)
        is OpenedSeekableFile.Opened -> readSeekable(seekable.source)
        OpenedSeekableFile.Unsupported -> readCopied(file)
      }
    } else {
      readCopied(file)
    }

  private fun readSeekable(source: SeekableByteSource): RegexZipReadResult = try {
    source.use { readArchive(ZipArchive(it)) }
  } catch (_: DamagedFile) {
    RegexZipReadResult.Failed(RegexSetZipImportFailure.Damaged)
  } catch (_: SourceReadException) {
    RegexZipReadResult.Failed(RegexSetZipImportFailure.CantBeOpened)
  } catch (_: IOException) {
    RegexZipReadResult.Failed(RegexSetZipImportFailure.Damaged)
  }

  private fun readCopied(file: PickedFile): RegexZipReadResult {
    val opened = try {
      file.open()
    } catch (_: IOException) {
      OpenedFile.Unavailable
    }
    return when (opened) {
      OpenedFile.Unavailable -> RegexZipReadResult.Failed(RegexSetZipImportFailure.CantBeOpened)
      is OpenedFile.Opened -> readFromStreamCopy(opened)
    }
  }

  private fun readFromStreamCopy(opened: OpenedFile.Opened): RegexZipReadResult {
    var tempFile: Path? = null
    return try {
      val fileCopy = opened.source.asSourceStream().use { input ->
        Files.createTempFile("gloriana-regex-zip-", ".zip").also { created ->
          tempFile = created
          Files.newOutputStream(created).use { output -> input.copyTo(output) }
        }
      }
      ZipArchive.open(fileCopy).use(::readArchive)
    } catch (_: DamagedFile) {
      RegexZipReadResult.Failed(RegexSetZipImportFailure.Damaged)
    } catch (_: SourceReadException) {
      RegexZipReadResult.Failed(RegexSetZipImportFailure.CantBeOpened)
    } catch (error: IOException) {
      val reason = if (error.isStorageFull()) {
        RegexSetZipImportFailure.StorageFull
      } else {
        RegexSetZipImportFailure.CantBeOpened
      }
      RegexZipReadResult.Failed(reason)
    } finally {
      tempFile?.let(::deleteQuietly)
    }
  }

  private fun readArchive(zip: ZipArchive): RegexZipReadResult {
    if (zip.entries.size > CardLimits.ZIP_ENTRIES) {
      return RegexZipReadResult.Failed(RegexSetZipImportFailure.Unsafe)
    }
    val entries = zip.entries.mapNotNull { entry ->
      if (entry.isDirectory) null else readEntry(zip, entry)
    }
    return RegexZipReadResult.Read(entries)
  }

  private fun readEntry(zip: ZipArchive, entry: ZipEntryInfo): RegexZipEntry {
    val safePath = ZipPath.of(entry.name)
    return when {
      safePath == null || expandsTooMuch(entry.size, entry.compressedSize) ->
        RegexZipEntry.Skipped(entry.name, RegexZipSkipReason.Unsafe)
      entry.size > JSON_FILE_LIMIT_BYTES ->
        RegexZipEntry.Skipped(safePath, RegexZipSkipReason.TooLarge)
      else -> readEntryText(zip, entry, safePath)
    }
  }

  private fun readEntryText(zip: ZipArchive, entry: ZipEntryInfo, path: String): RegexZipEntry = try {
    zip.declaredContent(entry).use { stream ->
      when (val read = readWithin(JSON_FILE_LIMIT_BYTES, stream::read)) {
        LimitedRead.TooLarge -> RegexZipEntry.Skipped(path, RegexZipSkipReason.TooLarge)
        is LimitedRead.Read -> {
          val text = utf8Text(read.bytes)
          if (text == null) {
            RegexZipEntry.Skipped(path, RegexZipSkipReason.NotARegexScript)
          } else {
            RegexZipEntry.Text(path, text)
          }
        }
      }
    }
  } catch (_: EntryLargerThanDeclared) {
    RegexZipEntry.Skipped(path, RegexZipSkipReason.Unsafe)
  } catch (_: DamagedFile) {
    RegexZipEntry.Skipped(path, RegexZipSkipReason.Damaged)
  } catch (_: IOException) {
    RegexZipEntry.Skipped(path, RegexZipSkipReason.Damaged)
  }
}
