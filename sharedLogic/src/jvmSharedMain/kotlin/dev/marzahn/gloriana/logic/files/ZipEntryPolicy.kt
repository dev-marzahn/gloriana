package dev.marzahn.gloriana.logic.files

private const val EXPANSION_RATIO = 100
private const val ALWAYS_ALLOWED_EXPANSION_BYTES = 1024L * 1024

internal object ZipLimits {
  const val ENTRIES = 10_000
  const val TAVO_ENTRIES = 100_000
  const val ENTRY_BYTES = 512L * 1024 * 1024
  const val CARD_JSON_BYTES = JSON_FILE_LIMIT_BYTES
  const val REGEX_SCRIPT_BYTES = JSON_FILE_LIMIT_BYTES
  const val TAVO_INFO_BYTES = 64L * 1024
  const val TAVO_DATABASE_BYTES = 512L * 1024 * 1024
  const val TAVO_UNPACKED_BYTES = 2L * 1024 * 1024 * 1024
}

internal class ZipEntryCap(val maxBytes: Long, val limitsExpansion: Boolean = true)

internal sealed interface ZipEntryVerdict {
  val path: String?
  val exceedsCap: Boolean

  sealed interface Contained : ZipEntryVerdict {
    override val path: String
  }

  class Safe(override val path: String) : Contained {
    override val exceedsCap = false
  }

  class TooLarge(override val path: String) : Contained {
    override val exceedsCap = true
  }

  class Unsafe(override val path: String?, override val exceedsCap: Boolean) : ZipEntryVerdict
}

internal class JudgedZipEntry<out Verdict : ZipEntryVerdict>(val entry: ZipEntryInfo, val verdict: Verdict)

internal class ZipEntryPolicy(
  private val maxEntries: Int = ZipLimits.ENTRIES,
  maxEntryBytes: Long = ZipLimits.ENTRY_BYTES,
  private val capsByPath: Map<String, ZipEntryCap> = emptyMap(),
) {
  private val defaultCap = ZipEntryCap(maxEntryBytes)

  fun hasTooManyEntries(count: Int): Boolean = count > maxEntries

  fun judge(entry: ZipEntryInfo): JudgedZipEntry<ZipEntryVerdict> =
    JudgedZipEntry(entry, verdictOn(entry.name, entry.extent.size, entry.extent.compressedSize))

  fun judgeUnlessAnyIsUnsafe(entries: List<ZipEntryInfo>): List<JudgedZipEntry<ZipEntryVerdict.Contained>>? =
    entries.map { entry ->
      when (val verdict = judge(entry).verdict) {
        is ZipEntryVerdict.Contained -> JudgedZipEntry(entry, verdict)
        is ZipEntryVerdict.Unsafe -> return null
      }
    }

  fun verdictOn(name: String, size: Long, compressedSize: Long): ZipEntryVerdict {
    val path = ZipPath.of(name)
    val cap = capFor(path)
    val exceedsCap = size > cap.maxBytes
    return when {
      path == null || (cap.limitsExpansion && expandsTooMuch(size, compressedSize)) ->
        ZipEntryVerdict.Unsafe(path, exceedsCap)
      exceedsCap -> ZipEntryVerdict.TooLarge(path)
      else -> ZipEntryVerdict.Safe(path)
    }
  }

  fun readableBytes(path: String?, declaredSize: Long?): Long {
    val maxBytes = capFor(path).maxBytes
    return if (declaredSize == null) maxBytes else minOf(maxBytes, declaredSize)
  }

  private fun capFor(path: String?): ZipEntryCap = capsByPath[path] ?: defaultCap
}

internal object ZipPath {
  private val DRIVE = Regex("^[A-Za-z]:")

  fun of(name: String): String? {
    val slashed = name.replace('\\', '/')
    val absolute = slashed.startsWith("/") || DRIVE.containsMatchIn(slashed)
    return if (absolute) null else withinRoot(slashed.split('/'))
  }

  private fun withinRoot(segments: List<String>): String? {
    val kept = ArrayDeque<String>()
    var escapes = false
    for (segment in segments) {
      when (segment) {
        "", "." -> Unit
        ".." -> escapes = escapes || kept.removeLastOrNull() == null
        else -> kept.addLast(segment)
      }
    }
    return if (escapes) null else kept.joinToString("/")
  }
}

private fun expandsTooMuch(size: Long, compressedSize: Long): Boolean = when {
  size <= ALWAYS_ALLOWED_EXPANSION_BYTES || compressedSize < 0L -> false
  compressedSize == 0L -> true
  else -> size > compressedSize * EXPANSION_RATIO
}
