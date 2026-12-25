package dev.marzahn.gloriana.logic.tavo

private const val AVATAR_PREFIX = "charaCard/"
private const val CARDS_PREFIX = "CharacterCards/"

internal class TavoAvatars(private val archive: TavoBackupArchive) {
  private val entriesByPath: Map<String, TavoArchiveEntry> = archive.entries
    .filter { !it.isDirectory && !it.unsafe && !it.duplicate }
    .mapNotNull { entry -> entry.path?.let { path -> path to entry } }
    .toMap()

  fun file(avatar: String, fallbackName: String): ArchivePickedFile? = entryOf(avatar)?.let { entry ->
    ArchivePickedFile(entry.characterCardName ?: fallbackName, entry, archive)
  }

  private fun entryOf(avatar: String): TavoArchiveEntry? {
    val relative = avatar.takeIf { it.isNotBlank() }?.removePrefix(AVATAR_PREFIX)?.takeIf { it.isNotEmpty() }
    return relative?.let { entriesByPath["$CARDS_PREFIX$it"] }
  }
}
