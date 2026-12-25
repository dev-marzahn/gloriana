package dev.marzahn.gloriana.logic.sillytavern

import dev.marzahn.gloriana.logic.bulkimport.BulkFileFailure
import dev.marzahn.gloriana.logic.bulkimport.BulkImportOutcome
import dev.marzahn.gloriana.logic.bulkimport.BulkImportProgress
import dev.marzahn.gloriana.logic.bulkimport.BulkItemKind
import dev.marzahn.gloriana.logic.bulkimport.BulkProgressTracker
import dev.marzahn.gloriana.logic.bulkimport.BulkSkipReason
import dev.marzahn.gloriana.logic.bulkimport.BulkSourceEntry
import dev.marzahn.gloriana.logic.bulkimport.CharacterDuplicateResolver
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryQuestion
import dev.marzahn.gloriana.logic.characters.storage.matchKey
import dev.marzahn.gloriana.logic.files.stripFileExtension
import dev.marzahn.gloriana.logic.importing.ImportOutcome
import dev.marzahn.gloriana.logic.importing.KeyedLibrary
import dev.marzahn.gloriana.logic.json.arrayAt
import dev.marzahn.gloriana.logic.json.asString
import dev.marzahn.gloriana.logic.json.parsedElement
import dev.marzahn.gloriana.logic.json.string
import dev.marzahn.gloriana.logic.personas.PersonaImport
import kotlinx.serialization.json.JsonObject
import kotlin.uuid.Uuid

internal class SillyTavernRunState(
  val sourceName: String,
  val layout: SillyTavernLayout,
  val tracker: BulkProgressTracker,
  alreadyInLibrary: AlreadyInLibraryQuestion,
) {
  val duplicateResolver = CharacterDuplicateResolver(alreadyInLibrary)
  val personaIdsByKey = mutableMapOf<String, Uuid>()
  private val importedCharactersByFileStem = mutableMapOf<String, Uuid>()
  private val notImportedCharacterFileStems = mutableSetOf<String>()
  private val characterNamesByFileStem = mutableMapOf<String, String>()
  var storageFull: Boolean = false
    private set

  fun fail(path: String?, kind: BulkItemKind?, reason: BulkFileFailure) {
    if (reason == BulkFileFailure.StorageFull) storageFull = true
    tracker.recordFailure(path, kind, reason)
  }

  fun <T : Any> valueOrFail(path: String, kind: BulkItemKind, read: SillyTavernFileRead<T>): T? = when (read) {
    is SillyTavernFileRead.Read -> read.value
    is SillyTavernFileRead.Failed -> {
      fail(path, kind, read.reason)
      null
    }
  }

  inline fun <T> forEachUntilStorageFull(
    items: List<T>,
    kind: BulkItemKind,
    pathOf: (T) -> String?,
    action: (index: Int, item: T) -> Unit,
  ) {
    for ((index, item) in items.withIndex()) {
      if (storageFull) {
        fail(pathOf(item), kind, BulkFileFailure.StorageFull)
      } else {
        action(index, item)
      }
    }
  }

  inline fun <T : Any> forEachRead(
    entries: List<BulkSourceEntry>,
    kind: BulkItemKind,
    read: (BulkSourceEntry) -> SillyTavernFileRead<T>,
    save: (path: String, value: T) -> Unit,
  ) = forEachUntilStorageFull(entries, kind, { it.relativePath }) { _, entry ->
    val value = valueOrFail(entry.relativePath, kind, read(entry))
    if (value != null) save(entry.relativePath, value)
  }

  fun recordImportedCharacter(fileStem: String, name: String, id: Uuid) {
    val stemKey = matchKey(fileStem)
    importedCharactersByFileStem[stemKey] = id
    characterNamesByFileStem[stemKey] = name
  }

  fun recordNotImportedCharacter(fileStem: String, name: String? = null) {
    val stemKey = matchKey(fileStem)
    notImportedCharacterFileStems += stemKey
    if (name != null) characterNamesByFileStem[stemKey] = name
  }

  fun resolveCharacterId(folderName: String): Uuid? = importedCharactersByFileStem[matchKey(folderName)]

  fun isNotImportedCharacter(folderName: String): Boolean = matchKey(folderName) in notImportedCharacterFileStems

  fun characterNameForMember(memberFile: String): String {
    val stem = stripFileExtension(memberFile)
    return characterNamesByFileStem[matchKey(stem)] ?: stem
  }
}

internal class SillyTavernDirectoryImporter(
  private val reader: SillyTavernReader,
  private val characters: SillyTavernCharacterImporter,
  private val personas: PersonaImport,
  private val library: KeyedLibrary,
  private val chats: SillyTavernChatImporter,
) {
  suspend fun import(
    sourceName: String,
    layout: SillyTavernLayout,
    unreadableSubfolders: List<String>,
    alreadyInLibrary: AlreadyInLibraryQuestion,
    onProgress: (BulkImportProgress) -> Unit,
  ): BulkImportOutcome {
    val tracker = BulkProgressTracker(layout.trackedPaths() + unreadableSubfolders, onProgress)
    tracker.emit(activeKind = null)
    for (folderPath in unreadableSubfolders) {
      tracker.recordFailure(folderPath, kind = null, BulkFileFailure.CantBeOpened)
    }
    val state = SillyTavernRunState(sourceName, layout, tracker, alreadyInLibrary)
    val settings = readSettings(state)
    characters.importAll(state, settings)
    importPersonas(state, personas, settings)
    importLorebooks(state, reader, library, settings)
    importPresets(state, reader, library)
    importGlobalRegexSet(state, reader, library, settings)
    chats.importAll(state)
    recordSkippedFiles(state)
    if (state.storageFull) tracker.failRemainingAsStorageFull()
    tracker.emit(activeKind = null)
    return ImportOutcome.Completed(tracker.snapshotReport())
  }

  private suspend fun readSettings(state: SillyTavernRunState): SillyTavernSettings {
    val entry = state.layout.settingsFile ?: return SillyTavernSettings.Empty
    val path = entry.relativePath
    return state.valueOrFail(path, BulkItemKind.Settings, reader.settings(entry))
      ?.also {
        state.tracker.recordSkipped(path, "settings.json", BulkItemKind.Settings, BulkSkipReason.UnsupportedKind)
      }
      ?: SillyTavernSettings.Empty
  }

  private suspend fun recordSkippedFiles(state: SillyTavernRunState) {
    state.layout.secretsFile?.let { entry ->
      state.tracker.recordSkipped(
        path = entry.relativePath,
        name = "secrets.json",
        kind = BulkItemKind.ApiKeys,
        reason = BulkSkipReason.SecretsNotImported,
      )
    }
    val groupMembersByChatId = readGroupMembersByChatId(state)
    for (entry in state.layout.groupChats) {
      val chatId = stripFileExtension(entry.relativePath.substringAfterLast('/'))
      val members = groupMembersByChatId[chatId].orEmpty()
      val label = if (members.isNotEmpty()) members.joinToString(", ") else chatId
      state.tracker.recordSkipped(entry.relativePath, label, BulkItemKind.Chat, BulkSkipReason.GroupChat(members))
    }
    recordSkippedEntries(state.tracker, state.layout.groups, BulkItemKind.Group, BulkSkipReason.UnsupportedKind)
    recordSkippedEntries(state.tracker, state.layout.themes, BulkItemKind.Theme, BulkSkipReason.UnsupportedKind)
    for (entry in state.layout.backgrounds) {
      val name = entry.relativePath.substringAfterLast('/')
      state.tracker.recordSkipped(entry.relativePath, name, BulkItemKind.Background, BulkSkipReason.UnsupportedKind)
    }
    for (entry in state.layout.otherSkipped) {
      state.tracker.recordSkipped(
        entry.relativePath,
        entry.relativePath,
        BulkItemKind.Other,
        BulkSkipReason.UnsupportedKind,
      )
    }
  }

  private suspend fun readGroupMembersByChatId(state: SillyTavernRunState): Map<String, List<String>> = buildMap {
    for (entry in state.layout.groups) {
      putAll(readGroupChatMembers(state, entry))
    }
  }

  private suspend fun readGroupChatMembers(
    state: SillyTavernRunState,
    entry: BulkSourceEntry,
  ): Map<String, List<String>> {
    val read = reader.text(entry) as? SillyTavernFileRead.Read
    val root = read?.let { parsedElement(it.value) as? JsonObject } ?: return emptyMap()
    val members = root.arrayAt("members").mapNotNull { it.asString()?.trim() }
      .filter { it.isNotEmpty() }
      .map(state::characterNameForMember)
    return if (members.isEmpty()) {
      emptyMap()
    } else {
      val chatIds = buildList {
        root.string("chat_id")?.takeIf { it.isNotBlank() }?.let(::add)
        for (item in root.arrayAt("chats")) {
          item.asString()?.takeIf { it.isNotBlank() }?.let(::add)
        }
      }
      chatIds.associateWith { members }
    }
  }

  private fun recordSkippedEntries(
    tracker: BulkProgressTracker,
    entries: List<BulkSourceEntry>,
    kind: BulkItemKind,
    reason: BulkSkipReason,
  ) {
    for (entry in entries) {
      val name = stripFileExtension(entry.relativePath.substringAfterLast('/'))
      tracker.recordSkipped(entry.relativePath, name, kind, reason)
    }
  }
}
