package dev.marzahn.gloriana.logic.tavo

const val SUPPORTED_TAVO_DATABASE_FORMAT = 2
val SUPPORTED_TAVO_RESTORE_VERSION = TavoVersion(listOf(1, 15, 0))

data class TavoVersion(val segments: List<Int>) : Comparable<TavoVersion> {
  init {
    require(segments.isNotEmpty() && segments.all { it >= 0 }) { "Invalid version segments" }
  }

  override fun compareTo(other: TavoVersion): Int {
    val count = maxOf(segments.size, other.segments.size)
    for (index in 0 until count) {
      val diff = segments.getOrElse(index) { 0 }.compareTo(other.segments.getOrElse(index) { 0 })
      if (diff != 0) return diff
    }
    return 0
  }

  override fun toString(): String = segments.joinToString(".")

  companion object {
    fun parse(text: String): TavoVersion? {
      val trimmed = text.trim()
      val parts = if (trimmed.isEmpty()) emptyList() else trimmed.split('.')
      val parsed = parts.mapNotNull { part ->
        part.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }?.toIntOrNull()
      }
      return if (parts.isNotEmpty() && parsed.size == parts.size) TavoVersion(parsed) else null
    }
  }
}

data class TavoBackupInfo(
  val appVersion: String?,
  val databaseFormat: Int,
  val minimumRestoreVersion: TavoVersion,
) {
  val isNewerThanSupported: Boolean
    get() = databaseFormat > SUPPORTED_TAVO_DATABASE_FORMAT ||
      minimumRestoreVersion > SUPPORTED_TAVO_RESTORE_VERSION
}

fun parseTavoBackupInfo(text: String): TavoBackupInfo? {
  val fields = parseKeyValueLines(text) ?: return null
  val databaseFormat = fields["database_format"]?.toIntOrNull()?.takeIf { it > 0 }
  val minimumRestoreVersion = fields["minimum_restore_version"]?.let(TavoVersion::parse)
  return if (databaseFormat != null && minimumRestoreVersion != null) {
    TavoBackupInfo(
      appVersion = fields["app_version"]?.takeIf { it.isNotEmpty() },
      databaseFormat = databaseFormat,
      minimumRestoreVersion = minimumRestoreVersion,
    )
  } else {
    null
  }
}

private fun parseKeyValueLines(text: String): Map<String, String>? {
  val lines = text.lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
  val pairs = lines.mapNotNull { line ->
    val separator = line.indexOf(':')
    val key = if (separator > 0) line.substring(0, separator).trim() else ""
    if (key.isEmpty()) null else key to line.substring(separator + 1).trim()
  }
  return if (pairs.size == lines.size) pairs.toMap() else null
}
