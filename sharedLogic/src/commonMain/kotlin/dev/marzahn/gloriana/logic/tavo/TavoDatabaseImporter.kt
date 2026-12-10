package dev.marzahn.gloriana.logic.tavo

import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryQuestion
import dev.marzahn.gloriana.logic.characters.CardJsonWithAvatar
import dev.marzahn.gloriana.logic.characters.CharacterLookup
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.characters.FileImportResult
import dev.marzahn.gloriana.logic.characters.FileImportStatus
import dev.marzahn.gloriana.logic.characters.ImportFailure
import dev.marzahn.gloriana.logic.lorebook.AttachTarget
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.logic.lorebook.LorebookRepository
import dev.marzahn.gloriana.logic.lorebook.LorebookSaveResult
import dev.marzahn.gloriana.logic.personas.PersonaImport
import dev.marzahn.gloriana.logic.personas.PersonaImportResult
import dev.marzahn.gloriana.logic.presets.ContinuePostfix
import dev.marzahn.gloriana.logic.presets.EntryPlacement
import dev.marzahn.gloriana.logic.presets.EntryRole
import dev.marzahn.gloriana.logic.presets.PresetContent
import dev.marzahn.gloriana.logic.presets.PresetEntry
import dev.marzahn.gloriana.logic.presets.PresetGroup
import dev.marzahn.gloriana.logic.presets.PresetImport
import dev.marzahn.gloriana.logic.presets.PresetImportFailure
import dev.marzahn.gloriana.logic.presets.PresetImportResult
import dev.marzahn.gloriana.logic.presets.PresetRepository
import dev.marzahn.gloriana.logic.presets.StoredPreset
import dev.marzahn.gloriana.logic.presets.WrapperPrompts
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.logic.tasks.TaskProgress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid

private const val AVATAR_PREFIX = "charaCard/"
private const val CARDS_PREFIX = "CharacterCards/"

internal class TavoLibraryStores(
  val characters: CharacterRepository,
  val characterLookup: CharacterLookup,
  val personaImport: PersonaImport,
  val lorebooks: LorebookRepository,
  val presets: PresetRepository,
  val presetImport: PresetImport,
)

internal class TavoDatabaseImporter(
  private val stores: TavoLibraryStores,
  private val chatImporter: TavoChatImporter,
  private val ids: IdFactory,
) {
  suspend fun import(
    archive: TavoBackupArchive,
    database: TavoDatabase,
    alreadyInLibrary: AlreadyInLibraryQuestion,
    onProgress: (TavoImportProgress) -> Unit,
  ): TavoBackupImportOutcome {
    val snapshot = try {
      withContext(Dispatchers.IO) { readSnapshot(database) }
    } catch (_: CorruptObjectBoxException) {
      return TavoBackupImportOutcome.Failed(TavoBackupProblem.Damaged)
    }
    val state = TavoRunState(snapshot, onProgress)
    state.emitProgress()
    val entriesByPath = archiveEntriesByPath(archive)
    importCharacters(archive, entriesByPath, snapshot.characters, alreadyInLibrary, state)
    importPersonas(archive, entriesByPath, snapshot.personas, state)
    importLorebooks(snapshot.lorebooks, snapshot.characters, state)
    importPresets(snapshot.presets, state)
    recordSkippedKinds(snapshot, state)
    chatImporter.importAll(database, snapshot, state)
    return TavoBackupImportOutcome.Completed(state.report())
  }

  private suspend fun importCharacters(
    archive: TavoBackupArchive,
    entriesByPath: Map<String, TavoArchiveEntry>,
    rows: List<TavoCharacterRow>,
    alreadyInLibrary: AlreadyInLibraryQuestion,
    state: TavoRunState,
  ) {
    if (rows.isEmpty()) return
    state.startKind(TavoItemKind.Character)
    val cards = rows.map { row ->
      val avatarFile = avatarPickedFile(row.avatar, row.label(), entriesByPath, archive)
      CardJsonWithAvatar(name = row.label(), cardJson = row.toCardJsonBytes(), avatarFile = avatarFile)
    }
    stores.characters.importCards(cards, alreadyInLibrary) { index, status ->
      if (status is FileImportStatus.Done) {
        recordCharacterResult(rows[index], cards[index].name, status.result, state)
        state.advance()
      }
    }
    for (row in rows) {
      if (row.id !in state.characterIds && row.id in state.leftOutCharacterIds) {
        stores.characterLookup.findMatchId(row.name, row.creator)?.let { state.characterIds[row.id] = it }
      }
    }
  }

  private suspend fun importPersonas(
    archive: TavoBackupArchive,
    entriesByPath: Map<String, TavoArchiveEntry>,
    rows: List<TavoPersonaRow>,
    state: TavoRunState,
  ) {
    if (rows.isEmpty()) return
    state.startKind(TavoItemKind.Persona)
    for (row in rows) {
      importOnePersona(archive, entriesByPath, row, state)
      state.advance()
    }
  }

  private suspend fun importOnePersona(
    archive: TavoBackupArchive,
    entriesByPath: Map<String, TavoArchiveEntry>,
    row: TavoPersonaRow,
    state: TavoRunState,
  ) {
    val label = row.label()
    if (state.storageFull) {
      state.failed += TavoFailedItem(label, TavoItemKind.Persona, TavoItemFailure.StorageFull)
      return
    }
    val avatarFile = avatarPickedFile(row.avatar, label, entriesByPath, archive)
    when (val result = stores.personaImport.importOrFind(row.name, row.description, avatarFile)) {
      is PersonaImportResult.Imported -> {
        state.personaIds[row.id] = result.id
        state.imported += TavoImportedItem(label, TavoItemKind.Persona, result.id, TavoImportedDetail.New)
      }
      is PersonaImportResult.Updated -> {
        state.personaIds[row.id] = result.id
        state.imported += TavoImportedItem(label, TavoItemKind.Persona, result.id, TavoImportedDetail.Updated)
      }
      is PersonaImportResult.AlreadyInLibrary -> {
        state.personaIds[row.id] = result.id
        state.skipped += TavoSkippedItem(label, TavoItemKind.Persona, TavoSkipReason.AlreadyInLibrary)
      }
      PersonaImportResult.EmptyName ->
        state.failed += TavoFailedItem(label, TavoItemKind.Persona, TavoItemFailure.Damaged)
      PersonaImportResult.StorageFull -> {
        state.storageFull = true
        state.failed += TavoFailedItem(label, TavoItemKind.Persona, TavoItemFailure.StorageFull)
      }
      PersonaImportResult.Failed ->
        state.failed += TavoFailedItem(label, TavoItemKind.Persona, TavoItemFailure.CouldNotSave)
    }
  }

  private suspend fun importLorebooks(
    rows: List<TavoLorebookRow>,
    characterRows: List<TavoCharacterRow>,
    state: TavoRunState,
  ) {
    if (rows.isNotEmpty()) {
      state.startKind(TavoItemKind.Lorebook)
      val existing = existingLorebooks(stores.lorebooks)
      for (row in rows) {
        importOneLorebook(row, existing, state)
        state.advance()
      }
    }
    for (row in characterRows) {
      if (row.id !in state.importedOrUpdatedCharacterIds) continue
      val glorianaCharId = state.characterIds[row.id]
      val lorebookId = row.worldLorebookName()?.let { state.lorebookIdsByName[it] }
      if (glorianaCharId != null && lorebookId != null) {
        stores.lorebooks.attach(lorebookId, AttachTarget.Character(glorianaCharId))
      }
    }
  }

  private suspend fun importOneLorebook(
    row: TavoLorebookRow,
    existing: MutableMap<LorebookKey, Uuid>,
    state: TavoRunState,
  ) {
    val label = row.label()
    when {
      state.storageFull -> state.failed += TavoFailedItem(label, TavoItemKind.Lorebook, TavoItemFailure.StorageFull)
      else -> when (val result = row.toLorebook(ids)) {
        is TavoMapResult.Failed -> state.failed += TavoFailedItem(label, TavoItemKind.Lorebook, result.reason)
        is TavoMapResult.Mapped -> saveLorebook(row.id, result.value, existing, state)
      }
    }
  }

  private suspend fun saveLorebook(
    tavoId: Long,
    mapped: Lorebook,
    existing: MutableMap<LorebookKey, Uuid>,
    state: TavoRunState,
  ) {
    val key = LorebookKey(mapped.name, mapped.global, mapped.entries.map { it.fields })
    val matched = existing[key]
    if (matched != null) {
      state.lorebookIds[tavoId] = matched
      state.lorebookIdsByName.putIfAbsent(mapped.name, matched)
      state.skipped += TavoSkippedItem(mapped.name, TavoItemKind.Lorebook, TavoSkipReason.AlreadyInLibrary)
      return
    }
    when (val saved = stores.lorebooks.create(mapped)) {
      is LorebookSaveResult.Saved -> {
        existing[key] = saved.id
        state.lorebookIds[tavoId] = saved.id
        state.lorebookIdsByName.putIfAbsent(mapped.name, saved.id)
        state.imported += TavoImportedItem(mapped.name, TavoItemKind.Lorebook, saved.id, TavoImportedDetail.New)
      }
      LorebookSaveResult.StorageFull -> {
        state.storageFull = true
        state.failed += TavoFailedItem(mapped.name, TavoItemKind.Lorebook, TavoItemFailure.StorageFull)
      }
      else -> state.failed += TavoFailedItem(mapped.name, TavoItemKind.Lorebook, TavoItemFailure.CouldNotSave)
    }
  }

  private suspend fun importPresets(rows: List<TavoPresetRow>, state: TavoRunState) {
    if (rows.isEmpty()) return
    state.startKind(TavoItemKind.Preset)
    val existing = existingPresets(stores.presets)
    for (row in rows) {
      importOnePreset(row, existing, state)
      state.advance()
    }
  }

  private suspend fun importOnePreset(
    row: TavoPresetRow,
    existing: MutableMap<PresetKey, Uuid>,
    state: TavoRunState,
  ) {
    val label = row.label()
    when {
      state.storageFull -> state.failed += TavoFailedItem(label, TavoItemKind.Preset, TavoItemFailure.StorageFull)
      label.isEmpty() -> state.failed += TavoFailedItem(label, TavoItemKind.Preset, TavoItemFailure.Damaged)
      else -> when (val result = row.toPresetContent(ids)) {
        is TavoMapResult.Failed -> state.failed += TavoFailedItem(label, TavoItemKind.Preset, result.reason)
        is TavoMapResult.Mapped -> savePreset(row.id, label, result.value, existing, state)
      }
    }
  }

  private suspend fun savePreset(
    tavoId: Long,
    name: String,
    content: PresetContent,
    existing: MutableMap<PresetKey, Uuid>,
    state: TavoRunState,
  ) {
    val key = presetKey(name, content)
    val matched = existing[key]
    if (matched != null) {
      state.presetIds[tavoId] = matched
      state.skipped += TavoSkippedItem(name, TavoItemKind.Preset, TavoSkipReason.AlreadyInLibrary)
      return
    }
    when (val saved = stores.presetImport.importContent(name, content)) {
      is PresetImportResult.Imported -> {
        existing[key] = saved.id
        state.presetIds[tavoId] = saved.id
        state.imported += TavoImportedItem(name, TavoItemKind.Preset, saved.id, TavoImportedDetail.New)
      }
      is PresetImportResult.Failed -> {
        val reason = if (saved.reason == PresetImportFailure.StorageFull) {
          state.storageFull = true
          TavoItemFailure.StorageFull
        } else {
          TavoItemFailure.CouldNotSave
        }
        state.failed += TavoFailedItem(name, TavoItemKind.Preset, reason)
      }
    }
  }
}

private fun readSnapshot(database: TavoDatabase): DatabaseSnapshot {
  val conversations = database.conversations()
  val activeConvIds = conversations.map { it.id }.toSet()
  val skipped = database.skippedCounts()
  return DatabaseSnapshot(
    characters = database.characters(),
    personas = database.personas(),
    lorebooks = database.lorebooks(),
    presets = database.presets(),
    conversations = conversations,
    messageIdsByConversation = database.messageIdsByConversation(activeConvIds),
    variantIdsByConversation = database.variantIdsByConversation(activeConvIds),
    activeRegexCount = skipped.regexCount,
    activeEndpointCount = skipped.endpointCount,
  )
}

private fun recordCharacterResult(
  row: TavoCharacterRow,
  displayName: String,
  result: FileImportResult,
  state: TavoRunState,
) {
  when (result) {
    is FileImportResult.Imported -> {
      state.characterIds[row.id] = result.id
      state.importedOrUpdatedCharacterIds += row.id
      val detail = if (result.copied) TavoImportedDetail.Copied else TavoImportedDetail.New
      state.imported += TavoImportedItem(displayName, TavoItemKind.Character, result.id, detail)
    }
    is FileImportResult.Updated -> {
      state.characterIds[row.id] = result.id
      state.importedOrUpdatedCharacterIds += row.id
      state.imported += TavoImportedItem(displayName, TavoItemKind.Character, result.id, TavoImportedDetail.Updated)
    }
    FileImportResult.LeftOut -> {
      state.leftOutCharacterIds += row.id
      state.skipped += TavoSkippedItem(displayName, TavoItemKind.Character, TavoSkipReason.DuplicateLeftOut)
    }
    is FileImportResult.Failed -> {
      if (result.reason == ImportFailure.StorageFull) state.storageFull = true
      state.failed += TavoFailedItem(displayName, TavoItemKind.Character, TavoItemFailure.Card(result.reason))
    }
  }
}

private fun recordSkippedKinds(snapshot: DatabaseSnapshot, state: TavoRunState) {
  if (snapshot.activeRegexCount > 0) {
    state.skipped += TavoSkippedItem(
      name = "",
      kind = TavoItemKind.RegexScript,
      reason = TavoSkipReason.NotSupportedYet,
      count = snapshot.activeRegexCount,
    )
  }
  if (snapshot.activeEndpointCount > 0) {
    state.skipped += TavoSkippedItem(
      name = "",
      kind = TavoItemKind.ApiKey,
      reason = TavoSkipReason.ApiKeysNotImported,
      count = snapshot.activeEndpointCount,
    )
  }
}

private suspend fun existingLorebooks(lorebooks: LorebookRepository): MutableMap<LorebookKey, Uuid> {
  val map = mutableMapOf<LorebookKey, Uuid>()
  for (item in lorebooks.lorebooks().first()) {
    val full = lorebooks.lorebook(item.id).first() ?: continue
    map[LorebookKey(full.name, full.global, full.entries.map { it.fields })] = full.id
  }
  return map
}

private suspend fun existingPresets(presets: PresetRepository): MutableMap<PresetKey, Uuid> {
  val map = mutableMapOf<PresetKey, Uuid>()
  for (summary in presets.presets().first()) {
    val stored = presets.preset(summary.id).first() as? StoredPreset.Readable ?: continue
    map[presetKey(stored.preset.name, stored.preset.content)] = stored.preset.id
  }
  return map
}

private fun archiveEntriesByPath(archive: TavoBackupArchive): Map<String, TavoArchiveEntry> =
  archive.entries
    .filter { !it.isDirectory && !it.unsafe && !it.duplicate && it.path != null }
    .associateBy { it.path!! }

private fun avatarPickedFile(
  avatar: String,
  fallbackName: String,
  entriesByPath: Map<String, TavoArchiveEntry>,
  archive: TavoBackupArchive,
): ArchivePickedFile? = avatarArchiveEntry(avatar, entriesByPath)?.let { entry ->
  ArchivePickedFile(entry.characterCardName ?: fallbackName, entry, archive)
}

private fun avatarArchiveEntry(
  avatar: String,
  entriesByPath: Map<String, TavoArchiveEntry>,
): TavoArchiveEntry? {
  val relative = avatar.takeIf { it.isNotBlank() }?.removePrefix(AVATAR_PREFIX)?.takeIf { it.isNotEmpty() }
  return relative?.let { entriesByPath["$CARDS_PREFIX$it"] }
}

private fun presetKey(name: String, content: PresetContent): PresetKey = PresetKey(
  name = name,
  rows = content.rows.map { row ->
    when (row) {
      is PresetEntry -> PresetRowKey.Entry(
        identifier = row.identifier,
        name = row.name,
        text = row.text,
        filledByApp = row.filledByApp,
        enabled = row.enabled,
        role = row.role,
        placement = row.placement,
      )
      is PresetGroup -> PresetRowKey.Group(row.name)
    }
  },
  wrappers = content.wrappers,
  continuePostfix = content.continuePostfix,
)

internal class DatabaseSnapshot(
  val characters: List<TavoCharacterRow>,
  val personas: List<TavoPersonaRow>,
  val lorebooks: List<TavoLorebookRow>,
  val presets: List<TavoPresetRow>,
  val conversations: List<TavoConversationRow>,
  val messageIdsByConversation: Map<Long, List<Long>>,
  val variantIdsByConversation: Map<Long, Map<Long, List<Long>>>,
  val activeRegexCount: Int,
  val activeEndpointCount: Int,
) {
  val totalItems: Int
    get() = characters.size + personas.size + lorebooks.size + presets.size + conversations.size

  val plannedItems: List<Pair<String, TavoItemKind>> by lazy {
    val charNames = characters.associate { it.id to it.name }
    characters.map { it.label() to TavoItemKind.Character } +
      personas.map { it.label() to TavoItemKind.Persona } +
      lorebooks.map { it.label() to TavoItemKind.Lorebook } +
      presets.map { it.label() to TavoItemKind.Preset } +
      conversations.map { it.label(charNames) to TavoItemKind.Chat }
  }
}

internal class TavoRunState(
  private val snapshot: DatabaseSnapshot,
  private val onProgress: (TavoImportProgress) -> Unit,
) {
  val imported = mutableListOf<TavoImportedItem>()
  val skipped = mutableListOf<TavoSkippedItem>()
  val failed = mutableListOf<TavoFailedItem>()
  val characterIds = mutableMapOf<Long, Uuid>()
  val importedOrUpdatedCharacterIds = mutableSetOf<Long>()
  val characterNames = snapshot.characters.associate { it.id to it.name }
  val leftOutCharacterIds = mutableSetOf<Long>()
  val personaIds = mutableMapOf<Long, Uuid>()
  val lorebookIds = mutableMapOf<Long, Uuid>()
  val lorebookIdsByName = mutableMapOf<String, Uuid>()
  val presetIds = mutableMapOf<Long, Uuid>()
  var storageFull = false
  private var done = 0
  private var activeKind: TavoItemKind? = null
  private val doneByKind = mutableMapOf<TavoItemKind, Int>()
  private val totalsByKind = listOf(
    TavoItemKind.Character to snapshot.characters.size,
    TavoItemKind.Persona to snapshot.personas.size,
    TavoItemKind.Lorebook to snapshot.lorebooks.size,
    TavoItemKind.Preset to snapshot.presets.size,
    TavoItemKind.Chat to snapshot.conversations.size,
  ).filter { it.second > 0 }

  fun startKind(kind: TavoItemKind) {
    activeKind = kind
    emitProgress()
  }

  fun advance() {
    done++
    activeKind?.let { kind -> doneByKind[kind] = (doneByKind[kind] ?: 0) + 1 }
    emitProgress()
  }

  fun emitProgress() {
    val currentDone = done
    val total = snapshot.totalItems
    val snapshotImported = imported.toList()
    val snapshotSkipped = skipped.toList()
    val snapshotFailed = failed.toList()
    val kindRows = totalsByKind.map { (kind, kindTotal) ->
      val kindDone = doneByKind[kind] ?: 0
      TavoKindProgress(kind, kindDone, kindTotal, active = kind == activeKind && kindDone < kindTotal)
    }
    onProgress(
      TavoImportProgress(TaskProgress(done = currentDone, of = total), reading = false, kinds = kindRows) {
        val remaining = snapshot.plannedItems.drop(currentDone).map { (name, kind) ->
          TavoFailedItem(name, kind, TavoItemFailure.BackgroundTimeRanOut)
        }
        TavoBackupImportReport(snapshotImported, snapshotSkipped, snapshotFailed + remaining)
      },
    )
  }

  fun report(): TavoBackupImportReport = TavoBackupImportReport(imported.toList(), skipped.toList(), failed.toList())
}

private data class LorebookKey(val name: String, val global: Boolean, val entries: List<LorebookEntryFields>)

private sealed interface PresetRowKey {
  data class Entry(
    val identifier: String,
    val name: String,
    val text: String,
    val filledByApp: Boolean,
    val enabled: Boolean,
    val role: EntryRole,
    val placement: EntryPlacement,
  ) : PresetRowKey

  data class Group(val name: String) : PresetRowKey
}

private data class PresetKey(
  val name: String,
  val rows: List<PresetRowKey>,
  val wrappers: WrapperPrompts,
  val continuePostfix: ContinuePostfix,
)
