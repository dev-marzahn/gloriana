package dev.marzahn.gloriana.logic.sillytavern

import dev.marzahn.gloriana.logic.bulkimport.BulkSourceEntry
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.files.stripFileExtension

private const val SETTINGS_FILE = "settings.json"
private const val SECRETS_FILE = "secrets.json"
private const val CHARACTERS_DIR = "characters"
private const val WORLDS_DIR = "worlds"
private const val PRESETS_DIR = "OpenAI Settings"
private const val USER_AVATARS_DIR = "User Avatars"
private const val CHATS_DIR = "chats"
private const val GROUP_CHATS_DIR = "group chats"
private const val GROUPS_DIR = "groups"
private const val THEMES_DIR = "themes"
private const val BACKGROUNDS_DIR = "backgrounds"

private val MARKER_DIRS = setOf(
  CHARACTERS_DIR,
  WORLDS_DIR,
  PRESETS_DIR,
  USER_AVATARS_DIR,
  CHATS_DIR,
  GROUP_CHATS_DIR,
  GROUPS_DIR,
  THEMES_DIR,
  BACKGROUNDS_DIR,
)

private val PRIMARY_MARKERS = setOf(SETTINGS_FILE, CHARACTERS_DIR)

private const val MIN_SILLYTAVERN_MARKERS = 2

internal data class SillyTavernChatEntry(
  val characterFolderName: String,
  val entry: BulkSourceEntry,
) {
  val path: String get() = entry.relativePath
  val title: String get() = stripFileExtension(path.substringAfterLast('/'))
}

internal data class SillyTavernLayout(
  val settingsFile: BulkSourceEntry?,
  val secretsFile: BulkSourceEntry?,
  val characters: List<BulkSourceEntry>,
  val userAvatars: Map<String, PickedFile>,
  val worlds: List<BulkSourceEntry>,
  val presets: List<BulkSourceEntry>,
  val chats: List<SillyTavernChatEntry>,
  val groupChats: List<BulkSourceEntry>,
  val groups: List<BulkSourceEntry>,
  val themes: List<BulkSourceEntry>,
  val backgrounds: List<BulkSourceEntry>,
  val otherSkipped: List<BulkSourceEntry>,
) {
  fun trackedPaths(): List<String> = buildList {
    settingsFile?.let { add(it.relativePath) }
    secretsFile?.let { add(it.relativePath) }
    characters.forEach { add(it.relativePath) }
    worlds.forEach { add(it.relativePath) }
    presets.forEach { add(it.relativePath) }
    chats.forEach { add(it.path) }
    groupChats.forEach { add(it.relativePath) }
    groups.forEach { add(it.relativePath) }
    themes.forEach { add(it.relativePath) }
    backgrounds.forEach { add(it.relativePath) }
    otherSkipped.forEach { add(it.relativePath) }
  }

  fun findAvatar(avatarKey: String): PickedFile? =
    userAvatars[avatarKey] ?: userAvatars.entries.firstOrNull { it.key.equals(avatarKey, ignoreCase = true) }?.value
}

internal fun detectSillyTavernLayout(entries: List<BulkSourceEntry>): SillyTavernLayout? {
  val normalised = entries.sortedBy { it.relativePath }.map { entry ->
    NormalisedEntry(normaliseRelativePath(entry.relativePath), entry)
  }
  return if (isSillyTavernUserFolder(normalised.map { it.path })) {
    classifyEntries(normalised, outsideEntries = emptyList())
  } else {
    detectSingleUserSubfolderLayout(normalised)
  }
}

private fun detectSingleUserSubfolderLayout(normalised: List<NormalisedEntry>): SillyTavernLayout? {
  val byTopDir = normalised.filter { '/' in it.path }.groupBy { it.path.substringBefore('/') }
  val matchingUserDirs = byTopDir.entries.filter { (_, children) ->
    isSillyTavernUserFolder(children.map { it.path.substringAfter('/') })
  }
  val (userDir, userEntries) = matchingUserDirs.singleOrNull() ?: return null
  val prefix = "$userDir/"
  val stripped = userEntries.map { NormalisedEntry(it.path.removePrefix(prefix), it.entry) }
  val outside = normalised.filterNot { it.path.startsWith(prefix) }.map { it.entry }
  return classifyEntries(stripped, outsideEntries = outside)
}

private fun isSillyTavernUserFolder(paths: List<String>): Boolean {
  val markers = hashSetOf<String>()
  var hasPrimary = false
  for (path in paths) {
    val marker = when {
      path == SETTINGS_FILE || path == SECRETS_FILE -> path
      else -> path.substringBefore('/', "").takeIf { it in MARKER_DIRS }
    }
    if (marker != null) {
      markers.add(marker)
      if (marker in PRIMARY_MARKERS) hasPrimary = true
      if (hasPrimary && markers.size >= MIN_SILLYTAVERN_MARKERS) return true
    }
  }
  return false
}

private fun classifyEntries(
  entries: List<NormalisedEntry>,
  outsideEntries: List<BulkSourceEntry>,
): SillyTavernLayout {
  val builder = LayoutBuilder()
  entries.forEach(builder::add)
  outsideEntries.forEach(builder::addOtherSkipped)
  return builder.build()
}

private class NormalisedEntry(
  val path: String,
  val entry: BulkSourceEntry,
)

private class LayoutBuilder {
  private var settingsFile: BulkSourceEntry? = null
  private var secretsFile: BulkSourceEntry? = null
  private val characters = mutableListOf<BulkSourceEntry>()
  private val userAvatars = linkedMapOf<String, PickedFile>()
  private val worlds = mutableListOf<BulkSourceEntry>()
  private val presets = mutableListOf<BulkSourceEntry>()
  private val chats = mutableListOf<SillyTavernChatEntry>()
  private val groupChats = mutableListOf<BulkSourceEntry>()
  private val groups = mutableListOf<BulkSourceEntry>()
  private val themes = mutableListOf<BulkSourceEntry>()
  private val backgrounds = mutableListOf<BulkSourceEntry>()
  private val otherSkipped = mutableListOf<BulkSourceEntry>()

  fun add(normalised: NormalisedEntry) {
    val path = normalised.path
    val entry = normalised.entry
    val slash = path.indexOf('/')
    if (slash < 0) {
      addRootFile(path, entry)
    } else {
      addDirectoryEntry(path.substring(0, slash), path.substring(slash + 1), entry)
    }
  }

  fun addOtherSkipped(entry: BulkSourceEntry) {
    otherSkipped += entry
  }

  private fun addRootFile(path: String, entry: BulkSourceEntry) {
    when (path) {
      SETTINGS_FILE -> settingsFile = entry
      SECRETS_FILE -> secretsFile = entry
      else -> otherSkipped += entry
    }
  }

  private fun addDirectoryEntry(topDir: String, rest: String, entry: BulkSourceEntry) {
    when (topDir) {
      CHARACTERS_DIR -> if ('/' !in rest) characters += entry else otherSkipped += entry
      USER_AVATARS_DIR -> if ('/' !in rest) userAvatars[rest] = entry.file else otherSkipped += entry
      WORLDS_DIR -> if (rest.hasExtension(".json")) worlds += entry else otherSkipped += entry
      PRESETS_DIR -> if (rest.hasExtension(".json")) presets += entry else otherSkipped += entry
      CHATS_DIR -> {
        val chatEntry = chatEntryOf(rest, entry)
        if (chatEntry != null) chats += chatEntry else otherSkipped += entry
      }
      else -> addSkippedDirectoryEntry(topDir, rest, entry)
    }
  }

  private fun addSkippedDirectoryEntry(topDir: String, rest: String, entry: BulkSourceEntry) {
    when (topDir) {
      GROUP_CHATS_DIR -> if (rest.hasExtension(".jsonl")) groupChats += entry else otherSkipped += entry
      GROUPS_DIR -> if (rest.hasExtension(".json")) groups += entry else otherSkipped += entry
      THEMES_DIR -> if (rest.hasExtension(".json")) themes += entry else otherSkipped += entry
      BACKGROUNDS_DIR -> backgrounds += entry
      else -> otherSkipped += entry
    }
  }

  fun build() = SillyTavernLayout(
    settingsFile = settingsFile,
    secretsFile = secretsFile,
    characters = characters,
    userAvatars = userAvatars,
    worlds = worlds,
    presets = presets,
    chats = chats,
    groupChats = groupChats,
    groups = groups,
    themes = themes,
    backgrounds = backgrounds,
    otherSkipped = otherSkipped,
  )
}

private fun String.hasExtension(suffix: String): Boolean = endsWith(suffix, ignoreCase = true)

private fun chatEntryOf(rest: String, entry: BulkSourceEntry): SillyTavernChatEntry? {
  val slash = rest.indexOf('/')
  val valid = slash > 0 && rest.substring(slash + 1).hasExtension(".jsonl")
  return if (valid) SillyTavernChatEntry(rest.substring(0, slash), entry) else null
}

private fun normaliseRelativePath(raw: String): String =
  raw.replace('\\', '/').trimStart('/')
