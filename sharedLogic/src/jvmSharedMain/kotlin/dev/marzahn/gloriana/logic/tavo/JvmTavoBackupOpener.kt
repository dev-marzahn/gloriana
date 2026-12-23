package dev.marzahn.gloriana.logic.tavo

import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.characters.files.DamagedFile
import dev.marzahn.gloriana.logic.characters.files.SourceReadException
import dev.marzahn.gloriana.logic.characters.files.asByteSource
import dev.marzahn.gloriana.logic.characters.files.asSourceStream
import dev.marzahn.gloriana.logic.files.ByteSource
import dev.marzahn.gloriana.logic.files.EntryLargerThanDeclared
import dev.marzahn.gloriana.logic.files.JudgedZipEntry
import dev.marzahn.gloriana.logic.files.LimitedRead
import dev.marzahn.gloriana.logic.files.OpenedFile
import dev.marzahn.gloriana.logic.files.OpenedSeekableFile
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.files.SeekableByteSource
import dev.marzahn.gloriana.logic.files.SeekablePickedFile
import dev.marzahn.gloriana.logic.files.ZipArchive
import dev.marzahn.gloriana.logic.files.ZipEntryCap
import dev.marzahn.gloriana.logic.files.ZipEntryPolicy
import dev.marzahn.gloriana.logic.files.ZipEntryVerdict
import dev.marzahn.gloriana.logic.files.ZipLimits
import dev.marzahn.gloriana.logic.files.ZipPath
import dev.marzahn.gloriana.logic.files.readWithin
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream

private const val BACKUP_INFO_ENTRY = "backup_info.txt"
internal const val OBJECTBOX_DATA_ENTRY = "objectbox/data.mdb"
private const val CHARACTER_CARDS_PREFIX = "CharacterCards/"
private const val DRAIN_BUFFER_BYTES = 64 * 1024

internal data class TavoArchiveLimits(
  val maxEntryBytes: Long = ZipLimits.ENTRY_BYTES,
  val maxDatabaseBytes: Long = ZipLimits.TAVO_DATABASE_BYTES,
  val maxArchiveBytes: Long = ZipLimits.TAVO_UNPACKED_BYTES,
)

internal class JvmTavoBackupOpener(
  private val limits: TavoArchiveLimits = TavoArchiveLimits(),
) : TavoBackupOpener {
  private val policy = ZipEntryPolicy(
    maxEntries = ZipLimits.TAVO_ENTRIES,
    maxEntryBytes = limits.maxEntryBytes,
    capsByPath = mapOf(
      BACKUP_INFO_ENTRY to ZipEntryCap(ZipLimits.TAVO_INFO_BYTES),
      OBJECTBOX_DATA_ENTRY to ZipEntryCap(limits.maxDatabaseBytes, limitsExpansion = false),
    ),
  )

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
      if (!keepOpen) fallingBackTo(Unit, source::close)
    }
  }

  private fun openFromSeekable(zip: ZipArchive): TavoBackupOpenResult {
    val judged = zip.entries.map(policy::judge)
    val entries = classifyEntries(judged)
    val infoEntry = entries.firstOrNull { !it.isDirectory && it.path == BACKUP_INFO_ENTRY }
    return when {
      policy.hasTooManyEntries(judged.size) || judged.any { it.verdict.exceedsCap } ->
        TavoBackupOpenResult.Failed(TavoBackupProblem.Unsafe)
      infoEntry == null -> TavoBackupOpenResult.Failed(TavoBackupProblem.NotATavoBackup)
      infoEntry.unsafe -> TavoBackupOpenResult.Failed(TavoBackupProblem.Unsafe)
      else -> validateInfo(
        zip.declaredContent(zip.entries[infoEntry.index]).use { it.readBytes().decodeToString() },
        entries,
        SeekableTavoEntries(zip),
      )
    }
  }

  private fun classifyEntries(judged: List<JudgedZipEntry<ZipEntryVerdict>>): List<TavoArchiveEntry> {
    val seen = mutableSetOf<String>()
    return judged.mapIndexed { index, judgedEntry ->
      val entry = judgedEntry.entry
      buildArchiveEntry(index, entry.name, judgedEntry.verdict, entry.size, entry.isDirectory, seen)
    }
  }

  private fun openSequential(file: PickedFile, onEntriesScanned: (Int) -> Unit): TavoBackupOpenResult =
    when (val opened = file.open()) {
      OpenedFile.Unavailable -> TavoBackupOpenResult.Failed(TavoBackupProblem.CantBeOpened)
      is OpenedFile.Opened -> when (val scan = scanSequential(opened.source, onEntriesScanned)) {
        is SequentialScan.Failed -> TavoBackupOpenResult.Failed(scan.problem)
        is SequentialScan.Scanned ->
          validateInfo(scan.infoText, scan.entries, SequentialTavoEntries(file, scan.entries))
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
    val drainBuffer = ByteArray(DRAIN_BUFFER_BYTES)
    var infoText: String? = null
    var infoProblem: TavoBackupProblem? = null
    var totalBytes = 0L
    var entry = zip.nextEntry
    while (entry != null && !policy.hasTooManyEntries(entries.size + 1)) {
      val path = ZipPath.of(entry.name)
      val isInfo = path == BACKUP_INFO_ENTRY && !entry.isDirectory && infoText == null && infoProblem == null
      val declaredSize = entry.size.takeIf { it >= 0L }
      val allowedBytes = minOf(policy.readableBytes(path, declaredSize), limits.maxArchiveBytes - totalBytes)
      val payload = readSequentialPayload(zip, isInfo, allowedBytes, drainBuffer)
        ?: return SequentialScan.Failed(TavoBackupProblem.Unsafe)
      if (isInfo) infoText = payload.infoText
      totalBytes += payload.inflatedBytes
      zip.closeEntry()
      val classified = buildArchiveEntry(
        entries.size,
        entry.name,
        policy.verdictOn(entry.name, payload.inflatedBytes, entry.compressedSize),
        payload.inflatedBytes,
        entry.isDirectory,
        seen,
      )
      if (isInfo && classified.unsafe) infoProblem = TavoBackupProblem.Unsafe
      entries += classified
      onEntriesScanned(entries.size)
      entry = zip.nextEntry
    }
    val readWholeArchive = entry == null
    return if (readWholeArchive) {
      sequentialScanResult(entries, infoText, infoProblem)
    } else {
      SequentialScan.Failed(TavoBackupProblem.Unsafe)
    }
  }

  private fun buildArchiveEntry(
    index: Int,
    rawName: String,
    verdict: ZipEntryVerdict,
    size: Long,
    isDirectory: Boolean,
    seen: MutableSet<String>,
  ): TavoArchiveEntry {
    val path = verdict.path
    return TavoArchiveEntry(
      index = index,
      path = path,
      characterCardName = characterCardName(rawName, path, isDirectory),
      size = size,
      isDirectory = isDirectory,
      unsafe = verdict is ZipEntryVerdict.Unsafe,
      duplicate = path != null && !isDirectory && !seen.add(path),
    )
  }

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
    text: String,
    entries: List<TavoArchiveEntry>,
    content: TavoEntryContent,
  ): TavoBackupOpenResult {
    val info = parseTavoBackupInfo(text)
    return when {
      info == null -> TavoBackupOpenResult.Failed(TavoBackupProblem.Damaged)
      info.isNewerThanSupported -> TavoBackupOpenResult.Failed(
        TavoBackupProblem.NewerFormat(info.databaseFormat, info.minimumRestoreVersion),
      )
      else -> TavoBackupOpenResult.Opened(OpenedTavoArchive(info, entries, limits.maxDatabaseBytes, content))
    }
  }
}

private sealed interface SequentialScan {
  class Scanned(val entries: List<TavoArchiveEntry>, val infoText: String) : SequentialScan

  class Failed(val problem: TavoBackupProblem) : SequentialScan
}

private fun characterCardName(rawName: String, normalized: String?, isDirectory: Boolean): String? {
  if (isDirectory) return null
  val candidate = normalized ?: rawName.replace('\\', '/')
  return candidate
    .takeIf { it.startsWith(CHARACTER_CARDS_PREFIX) }
    ?.removePrefix(CHARACTER_CARDS_PREFIX)
    ?.takeIf { it.isNotEmpty() }
}

private class SequentialPayload(val inflatedBytes: Long, val infoText: String? = null)

private fun readSequentialPayload(
  zip: ZipInputStream,
  isInfo: Boolean,
  allowedBytes: Long,
  drainBuffer: ByteArray,
): SequentialPayload? = if (isInfo) {
  when (val read = readWithin(allowedBytes, zip::read)) {
    LimitedRead.TooLarge -> null
    is LimitedRead.Read -> SequentialPayload(read.bytes.size.toLong(), read.bytes.decodeToString())
  }
} else {
  drainWithin(zip, allowedBytes, drainBuffer)?.let(::SequentialPayload)
}

private fun drainWithin(input: InputStream, maxBytes: Long, buffer: ByteArray): Long? {
  var total = 0L
  while (true) {
    val toRead = cappedReadLength(buffer.size, maxBytes - total)
    val read = input.read(buffer, 0, toRead)
    if (read == -1) return total
    total += read
    if (total > maxBytes) return null
  }
}

private fun cappedReadLength(requested: Int, remaining: Long): Int {
  val maxStep = remaining.coerceAtMost(requested.toLong()) + 1L
  return minOf(requested.toLong(), maxStep).toInt()
}

private interface TavoEntryContent : AutoCloseable {
  fun openEntry(entry: TavoArchiveEntry): OpenedFile
}

private class OpenedTavoArchive(
  override val info: TavoBackupInfo,
  override val entries: List<TavoArchiveEntry>,
  override val maxDatabaseBytes: Long,
  private val content: TavoEntryContent,
) : TavoBackupArchive {
  override fun openEntry(entry: TavoArchiveEntry): OpenedFile = content.openEntry(entry)

  override fun close() = content.close()
}

private class SeekableTavoEntries(private val zip: ZipArchive) : TavoEntryContent {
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

private class SequentialTavoEntries(
  private val file: PickedFile,
  private val entries: List<TavoArchiveEntry>,
) : TavoEntryContent {
  private var stream: ZipInputStream? = null
  private var nextIndex = 0

  override fun openEntry(entry: TavoArchiveEntry): OpenedFile {
    if (entry.index < nextIndex) resetStream()
    val zip = ensureStream() ?: return OpenedFile.Unavailable
    return if (advanceTo(zip, entry.index)) {
      OpenedFile.Opened(entrySource(zip, maxBytes = entry.size))
    } else {
      OpenedFile.Unavailable
    }
  }

  override fun close() = resetStream()

  private fun advanceTo(zip: ZipInputStream, targetIndex: Int): Boolean = try {
    val drainBuffer = ByteArray(DRAIN_BUFFER_BYTES)
    var reached = false
    while (nextIndex <= targetIndex) {
      if (zip.nextEntry == null) break
      val currentIndex = nextIndex
      val atTarget = currentIndex == targetIndex
      nextIndex++
      if (atTarget) {
        reached = true
      } else {
        if (drainWithin(zip, entries[currentIndex].size, drainBuffer) == null) {
          resetStream()
          return false
        }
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
    stream?.let { fallingBackTo(Unit, it::close) }
    stream = null
    nextIndex = 0
  }

  private fun entrySource(zip: ZipInputStream, maxBytes: Long): ByteSource = object : ByteSource {
    private var closed = false
    private var bytesRead = 0L

    override fun read(into: ByteArray, offset: Int, length: Int): Int = when {
      closed -> -1
      length == 0 -> 0
      else -> {
        val toRead = cappedReadLength(length, maxBytes - bytesRead)
        val count = zip.read(into, offset, toRead)
        if (count > 0) {
          bytesRead += count
          if (bytesRead > maxBytes) {
            closed = true
            resetStream()
            throw EntryLargerThanDeclared()
          }
        }
        count
      }
    }

    override fun close() {
      if (closed) return
      closed = true
      try {
        val remaining = (maxBytes - bytesRead).coerceAtLeast(0L)
        if (drainWithin(zip, remaining, ByteArray(DRAIN_BUFFER_BYTES)) != null) {
          zip.closeEntry()
        } else {
          resetStream()
        }
      } catch (_: IOException) {
        resetStream()
      }
    }
  }
}
