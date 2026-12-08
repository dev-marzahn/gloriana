package dev.marzahn.gloriana.logic.tavo

import dev.marzahn.gloriana.logic.characters.files.DamagedFile
import dev.marzahn.gloriana.logic.characters.files.SourceReadException
import dev.marzahn.gloriana.logic.characters.files.asByteSource
import dev.marzahn.gloriana.logic.characters.files.asSourceStream
import dev.marzahn.gloriana.logic.files.ByteSource
import dev.marzahn.gloriana.logic.files.EntryLargerThanDeclared
import dev.marzahn.gloriana.logic.files.LimitedRead
import dev.marzahn.gloriana.logic.files.OpenedFile
import dev.marzahn.gloriana.logic.files.OpenedSeekableFile
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.files.SeekableByteSource
import dev.marzahn.gloriana.logic.files.SeekablePickedFile
import dev.marzahn.gloriana.logic.files.ZipArchive
import dev.marzahn.gloriana.logic.files.ZipEntryInfo
import dev.marzahn.gloriana.logic.files.ZipPath
import dev.marzahn.gloriana.logic.files.expandsTooMuch
import dev.marzahn.gloriana.logic.files.readWithin
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

private const val BACKUP_INFO_ENTRY = "backup_info.txt"
internal const val OBJECTBOX_DATA_ENTRY = "objectbox/data.mdb"
private const val CHARACTER_CARDS_PREFIX = "CharacterCards/"
private const val BACKUP_INFO_LIMIT_BYTES = 64L * 1024L

internal class JvmTavoBackupOpener : TavoBackupOpener {
  override fun open(file: PickedFile, onEntriesScanned: (Int) -> Unit): TavoBackupOpenResult =
    if (file is SeekablePickedFile) {
      when (val seekable = file.openSeekable()) {
        OpenedSeekableFile.Unavailable -> TavoBackupOpenResult.Failed(TavoBackupProblem.CantBeOpened)
        is OpenedSeekableFile.Opened -> openSeekable(seekable.source)
        OpenedSeekableFile.Unsupported -> openSequential(file, onEntriesScanned)
      }
    } else {
      openSequential(file, onEntriesScanned)
    }

  private fun openSeekable(source: SeekableByteSource): TavoBackupOpenResult {
    var keepOpen = false
    return try {
      val zip = ZipArchive(source)
      val opened = openFromSeekable(zip)
      if (opened is TavoBackupOpenResult.Opened) keepOpen = true
      opened
    } catch (_: EntryLargerThanDeclared) {
      TavoBackupOpenResult.Failed(TavoBackupProblem.Unsafe)
    } catch (_: DamagedFile) {
      TavoBackupOpenResult.Failed(TavoBackupProblem.Damaged)
    } catch (_: SourceReadException) {
      TavoBackupOpenResult.Failed(TavoBackupProblem.CantBeOpened)
    } catch (_: IOException) {
      TavoBackupOpenResult.Failed(TavoBackupProblem.Damaged)
    } finally {
      if (!keepOpen) runCatching { source.close() }
    }
  }

  private fun openFromSeekable(zip: ZipArchive): TavoBackupOpenResult {
    val entries = classifyEntries(zip.entries)
    val infoEntry = entries.firstOrNull { !it.isDirectory && it.path == BACKUP_INFO_ENTRY }
    return when {
      infoEntry == null -> TavoBackupOpenResult.Failed(TavoBackupProblem.NotATavoBackup)
      infoEntry.unsafe -> TavoBackupOpenResult.Failed(TavoBackupProblem.Unsafe)
      else -> validateInfo(zip.declaredContent(zip.entries[infoEntry.index]).use(::readBackupInfoText)) { info ->
        SeekableTavoArchive(zip, info, entries)
      }
    }
  }

  private fun classifyEntries(rawEntries: List<ZipEntryInfo>): List<TavoArchiveEntry> {
    val seen = mutableSetOf<String>()
    return rawEntries.mapIndexed { index, entry ->
      val normalized = ZipPath.of(entry.name)
      val duplicate = normalized != null && !entry.isDirectory && !seen.add(normalized)
      TavoArchiveEntry(
        index = index,
        path = normalized,
        characterCardName = characterCardName(entry.name, normalized, entry.isDirectory),
        size = entry.size,
        isDirectory = entry.isDirectory,
        unsafe = isUnsafeEntry(normalized, entry.size, entry.compressedSize),
        duplicate = duplicate,
      )
    }
  }

  private fun openSequential(file: PickedFile, onEntriesScanned: (Int) -> Unit): TavoBackupOpenResult =
    when (val opened = file.open()) {
      OpenedFile.Unavailable -> TavoBackupOpenResult.Failed(TavoBackupProblem.CantBeOpened)
      is OpenedFile.Opened -> when (val scan = scanSequential(opened.source, onEntriesScanned)) {
        is SequentialScan.Failed -> TavoBackupOpenResult.Failed(scan.problem)
        is SequentialScan.Scanned -> validateInfo(scan.infoText) { info ->
          SequentialTavoArchive(file, info, scan.entries)
        }
      }
    }

  private fun scanSequential(source: ByteSource, onEntriesScanned: (Int) -> Unit): SequentialScan = try {
    ZipInputStream(source.asSourceStream().buffered()).use { zip -> readSequentialEntries(zip, onEntriesScanned) }
  } catch (_: SourceReadException) {
    SequentialScan.Failed(TavoBackupProblem.CantBeOpened)
  } catch (_: IOException) {
    SequentialScan.Failed(TavoBackupProblem.Damaged)
  }

  private fun readSequentialEntries(zip: ZipInputStream, onEntriesScanned: (Int) -> Unit): SequentialScan {
    val entries = mutableListOf<TavoArchiveEntry>()
    val seen = mutableSetOf<String>()
    var infoText: String? = null
    var infoProblem: TavoBackupProblem? = null
    var entry = zip.nextEntry
    while (entry != null) {
      val normalized = ZipPath.of(entry.name)
      val isInfo = normalized == BACKUP_INFO_ENTRY && !entry.isDirectory && infoText == null && infoProblem == null
      if (isInfo) {
        infoText = readBackupInfoText(zip)
        if (infoText == null) infoProblem = TavoBackupProblem.Damaged
      }
      zip.closeEntry()
      val classified = classifySequentialEntry(entries.size, entry, normalized, seen)
      if (isInfo && classified.unsafe) infoProblem = TavoBackupProblem.Unsafe
      entries += classified
      onEntriesScanned(entries.size)
      entry = zip.nextEntry
    }
    return sequentialScanResult(entries, infoText, infoProblem)
  }

  private fun classifySequentialEntry(
    index: Int,
    entry: ZipEntry,
    normalized: String?,
    seen: MutableSet<String>,
  ) = TavoArchiveEntry(
    index = index,
    path = normalized,
    characterCardName = characterCardName(entry.name, normalized, entry.isDirectory),
    size = entry.size.coerceAtLeast(0L),
    isDirectory = entry.isDirectory,
    unsafe = isUnsafeEntry(normalized, entry.size, entry.compressedSize),
    duplicate = normalized != null && !entry.isDirectory && !seen.add(normalized),
  )

  private fun sequentialScanResult(
    entries: List<TavoArchiveEntry>,
    infoText: String?,
    infoProblem: TavoBackupProblem?,
  ): SequentialScan = when {
    entries.isEmpty() -> SequentialScan.Failed(TavoBackupProblem.Damaged)
    infoProblem != null -> SequentialScan.Failed(infoProblem)
    infoText == null -> SequentialScan.Failed(TavoBackupProblem.NotATavoBackup)
    else -> SequentialScan.Scanned(entries, infoText)
  }

  private fun validateInfo(
    text: String?,
    create: (TavoBackupInfo) -> TavoBackupArchive,
  ): TavoBackupOpenResult {
    val info = text?.let(::parseTavoBackupInfo)
    return when {
      info == null -> TavoBackupOpenResult.Failed(TavoBackupProblem.Damaged)
      info.isNewerThanSupported -> TavoBackupOpenResult.Failed(
        TavoBackupProblem.NewerFormat(info.databaseFormat, info.minimumRestoreVersion),
      )
      else -> TavoBackupOpenResult.Opened(create(info))
    }
  }
}

private sealed interface SequentialScan {
  class Scanned(val entries: List<TavoArchiveEntry>, val infoText: String) : SequentialScan

  class Failed(val problem: TavoBackupProblem) : SequentialScan
}

private fun isUnsafeEntry(normalized: String?, size: Long, compressedSize: Long): Boolean = when {
  normalized == null -> true
  normalized == OBJECTBOX_DATA_ENTRY -> false
  else -> expandsTooMuch(size, compressedSize)
}

private fun characterCardName(rawName: String, normalized: String?, isDirectory: Boolean): String? {
  if (isDirectory) return null
  val candidate = normalized ?: rawName.replace('\\', '/')
  return candidate
    .takeIf { it.startsWith(CHARACTER_CARDS_PREFIX) }
    ?.removePrefix(CHARACTER_CARDS_PREFIX)
    ?.takeIf { it.isNotEmpty() }
}

private fun readBackupInfoText(input: InputStream): String? =
  when (val read = readWithin(BACKUP_INFO_LIMIT_BYTES, input::read)) {
    LimitedRead.TooLarge -> null
    is LimitedRead.Read -> read.bytes.decodeToString()
  }

private class SeekableTavoArchive(
  private val zip: ZipArchive,
  override val info: TavoBackupInfo,
  override val entries: List<TavoArchiveEntry>,
) : TavoBackupArchive {
  override fun openEntry(entry: TavoArchiveEntry): OpenedFile {
    val raw = zip.entries.getOrNull(entry.index) ?: return OpenedFile.Unavailable
    return try {
      OpenedFile.Opened(zip.declaredContent(raw).asByteSource())
    } catch (_: DamagedFile) {
      OpenedFile.Unavailable
    } catch (_: IOException) {
      OpenedFile.Unavailable
    }
  }

  override fun close() = zip.close()
}

private class SequentialTavoArchive(
  private val file: PickedFile,
  override val info: TavoBackupInfo,
  override val entries: List<TavoArchiveEntry>,
) : TavoBackupArchive {
  private var stream: ZipInputStream? = null
  private var nextIndex = 0

  override fun openEntry(entry: TavoArchiveEntry): OpenedFile {
    if (entry.index < nextIndex) resetStream()
    val zip = ensureStream() ?: return OpenedFile.Unavailable
    return if (advanceTo(zip, entry.index)) {
      OpenedFile.Opened(entrySource(zip))
    } else {
      OpenedFile.Unavailable
    }
  }

  override fun close() = resetStream()

  private fun advanceTo(zip: ZipInputStream, targetIndex: Int): Boolean = try {
    var reached = false
    while (nextIndex <= targetIndex) {
      if (zip.nextEntry == null) break
      val atTarget = nextIndex == targetIndex
      nextIndex++
      if (atTarget) {
        reached = true
      } else {
        zip.closeEntry()
      }
    }
    reached
  } catch (_: IOException) {
    resetStream()
    false
  }

  private fun ensureStream(): ZipInputStream? = stream ?: (file.open() as? OpenedFile.Opened)?.let { opened ->
    nextIndex = 0
    ZipInputStream(opened.source.asSourceStream().buffered()).also { stream = it }
  }

  private fun resetStream() {
    runCatching { stream?.close() }
    stream = null
    nextIndex = 0
  }

  private fun entrySource(zip: ZipInputStream): ByteSource = object : ByteSource {
    private var closed = false

    override fun read(into: ByteArray, offset: Int, length: Int): Int =
      if (closed) -1 else zip.read(into, offset, length)

    override fun close() {
      if (closed) return
      closed = true
      runCatching { zip.closeEntry() }
    }
  }
}
