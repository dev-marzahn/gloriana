package dev.marzahn.gloriana.logic.tavo

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.assets.isStorageFull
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
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetRepository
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
  val regexSets: RegexSetRepository,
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
    importCharacters(archive, snapshot.characters, alreadyInLibrary, state)
    importPersonas(snapshot.personas, state)
    importLorebooks(snapshot.lorebooks, snapshot.characters, state)
    importPresets(snapshot.presets, state)
    importRegexSets(snapshot.regexSets, state)
    recordSkippedKinds(snapshot, state)
    chatImporter.importAll(database, snapshot, state)
    return TavoBackupImportOutcome.Completed(state.report())
  }

  private suspend fun importCharacters(
    archive: TavoBackupArchive,
    rows: List<TavoCharacterRow>,
    alreadyInLibrary: AlreadyInLibraryQuestion,
    state: TavoRunState,
  ) {
    if (rows.isEmpty()) return
    state.startKind(TavoItemKind.Character)
    val entriesByPath = archive.entries
      .filter { !it.isDirectory && !it.unsafe && !it.duplicate && it.path != null }
      .associateBy { it.path!! }
    val cards = rows.map { row ->
      val avatarEntry = avatarArchiveEntry(row.avatar, entriesByPath)
      val avatarFile = avatarEntry?.let { ArchivePickedFile(it.characterCardName ?: row.label(), it, archive) }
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

  private suspend fun importPersonas(rows: List<TavoPersonaRow>, state: TavoRunState) {
    if (rows.isEmpty()) return
    state.startKind(TavoItemKind.Persona)
    for (row in rows) {
      importOnePersona(row, state)
      state.advance()
    }
  }

  private suspend fun importOnePersona(row: TavoPersonaRow, state: TavoRunState) {
    val label = row.label()
    if (state.storageFull) {
      state.failed += TavoFailedItem(label, TavoItemKind.Persona, TavoItemFailure.StorageFull)
      return
    }
    when (val result = stores.personaImport.importOrFind(row.name, row.description)) {
      is PersonaImportResult.Imported -> {
        state.personaIds[row.id] = result.id
        state.imported += TavoImportedItem(label, TavoItemKind.Persona, result.id, TavoImportedDetail.New)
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
    importKeyedItems(rows, state, lorebookImportKind(state))
    for (row in characterRows) {
      if (row.id !in state.importedOrUpdatedCharacterIds) continue
      val glorianaCharId = state.characterIds[row.id]
      val lorebookId = row.worldLorebookName()?.let { state.lorebookIdsByName[it] }
      if (glorianaCharId != null && lorebookId != null) {
        stores.lorebooks.attach(lorebookId, AttachTarget.Character(glorianaCharId))
      }
    }
  }

  private suspend fun importPresets(rows: List<TavoPresetRow>, state: TavoRunState) {
    importKeyedItems(rows, state, presetImportKind(state))
  }

  private suspend fun importRegexSets(rows: List<TavoRegexRow>, state: TavoRunState) {
    importKeyedItems(rows, state, regexSetImportKind(state))
  }

  private fun lorebookImportKind(state: TavoRunState) = object : TavoKeyedKind<TavoLorebookRow, Lorebook, LorebookKey> {
    override val kind = TavoItemKind.Lorebook

    override suspend fun loadExisting() = existingLorebooks(stores.lorebooks)

    override fun rowId(row: TavoLorebookRow) = row.id

    override fun label(row: TavoLorebookRow) = row.label()

    override fun map(row: TavoLorebookRow) = row.toLorebook(ids)

    override fun key(mapped: Lorebook) = LorebookKey(mapped.name, mapped.global, mapped.entries.map { it.fields })

    override fun name(mapped: Lorebook) = mapped.name

    override suspend fun save(mapped: Lorebook): KeyedSaveOutcome = when (val saved = stores.lorebooks.create(mapped)) {
      is LorebookSaveResult.Saved -> KeyedSaveOutcome.Saved(saved.id)
      LorebookSaveResult.StorageFull -> KeyedSaveOutcome.StorageFull
      else -> KeyedSaveOutcome.CouldNotSave
    }

    override fun onResolved(tavoId: Long, mapped: Lorebook, id: Uuid) {
      state.lorebookIds[tavoId] = id
      state.lorebookIdsByName.putIfAbsent(mapped.name, id)
    }
  }

  private fun presetImportKind(state: TavoRunState) =
    object : TavoKeyedKind<TavoPresetRow, NamedPresetContent, PresetKey> {
      override val kind = TavoItemKind.Preset

      override suspend fun loadExisting() = existingPresets(stores.presets)

      override fun rowId(row: TavoPresetRow) = row.id

      override fun label(row: TavoPresetRow) = row.label()

      override fun map(row: TavoPresetRow): TavoMapResult<NamedPresetContent> {
        val label = row.label()
        if (label.isEmpty()) return TavoMapResult.Failed(TavoItemFailure.Damaged)
        return when (val mapped = row.toPresetContent(ids)) {
          is TavoMapResult.Failed -> mapped
          is TavoMapResult.Mapped -> TavoMapResult.Mapped(NamedPresetContent(label, mapped.value))
        }
      }

      override fun key(mapped: NamedPresetContent) = presetKey(mapped.name, mapped.content)

      override fun name(mapped: NamedPresetContent) = mapped.name

      override suspend fun save(mapped: NamedPresetContent): KeyedSaveOutcome =
        when (val saved = stores.presetImport.importContent(mapped.name, mapped.content)) {
          is PresetImportResult.Imported -> KeyedSaveOutcome.Saved(saved.id)
          is PresetImportResult.Failed -> if (saved.reason == PresetImportFailure.StorageFull) {
            KeyedSaveOutcome.StorageFull
          } else {
            KeyedSaveOutcome.CouldNotSave
          }
        }

      override fun onResolved(tavoId: Long, mapped: NamedPresetContent, id: Uuid) {
        state.presetIds[tavoId] = id
      }
    }

  private fun regexSetImportKind(state: TavoRunState) =
    object : TavoKeyedKind<TavoRegexRow, RegexSet, RegexSetKey> {
      override val kind = TavoItemKind.RegexSet

      override suspend fun loadExisting() =
        stores.regexSets.all().associateTo(mutableMapOf()) { set -> regexSetKey(set) to set.id }

      override fun rowId(row: TavoRegexRow) = row.id

      override fun label(row: TavoRegexRow) = row.label()

      override fun map(row: TavoRegexRow) = row.toRegexSet(ids)

      override fun key(mapped: RegexSet) = regexSetKey(mapped)

      override fun name(mapped: RegexSet) = mapped.name

      override suspend fun save(mapped: RegexSet): KeyedSaveOutcome = failingAs({ error ->
        if (error.isStorageFull()) KeyedSaveOutcome.StorageFull else KeyedSaveOutcome.CouldNotSave
      }) {
        stores.regexSets.save(mapped)
        KeyedSaveOutcome.Saved(mapped.id)
      }

      override fun onResolved(tavoId: Long, mapped: RegexSet, id: Uuid) {
        state.regexSetIds[tavoId] = id
      }
    }
}

private suspend fun <Row, Mapped, Key> importKeyedItems(
  rows: List<Row>,
  state: TavoRunState,
  spec: TavoKeyedKind<Row, Mapped, Key>,
) {
  if (rows.isEmpty()) return
  state.startKind(spec.kind)
  val existing = spec.loadExisting()
  for (row in rows) {
    importOneKeyedItem(row, existing, state, spec)
    state.advance()
  }
}

private suspend fun <Row, Mapped, Key> importOneKeyedItem(
  row: Row,
  existing: MutableMap<Key, Uuid>,
  state: TavoRunState,
  spec: TavoKeyedKind<Row, Mapped, Key>,
) {
  val label = spec.label(row)
  if (state.storageFull) {
    state.failed += TavoFailedItem(label, spec.kind, TavoItemFailure.StorageFull)
    return
  }
  when (val result = spec.map(row)) {
    is TavoMapResult.Failed -> state.failed += TavoFailedItem(label, spec.kind, result.reason)
    is TavoMapResult.Mapped -> saveKeyedItem(spec.rowId(row), result.value, existing, state, spec)
  }
}

private suspend fun <Row, Mapped, Key> saveKeyedItem(
  tavoId: Long,
  mapped: Mapped,
  existing: MutableMap<Key, Uuid>,
  state: TavoRunState,
  spec: TavoKeyedKind<Row, Mapped, Key>,
) {
  val key = spec.key(mapped)
  val name = spec.name(mapped)
  val matched = existing[key]
  if (matched != null) {
    spec.onResolved(tavoId, mapped, matched)
    state.skipped += TavoSkippedItem(name, spec.kind, TavoSkipReason.AlreadyInLibrary)
    return
  }
  when (val saved = spec.save(mapped)) {
    is KeyedSaveOutcome.Saved -> {
      existing[key] = saved.id
      spec.onResolved(tavoId, mapped, saved.id)
      state.imported += TavoImportedItem(name, spec.kind, saved.id, TavoImportedDetail.New)
    }
    KeyedSaveOutcome.StorageFull -> {
      state.storageFull = true
      state.failed += TavoFailedItem(name, spec.kind, TavoItemFailure.StorageFull)
    }
    KeyedSaveOutcome.CouldNotSave ->
      state.failed += TavoFailedItem(name, spec.kind, TavoItemFailure.CouldNotSave)
  }
}

private typealias RegexSetKey = Pair<String, List<RegexScript>>

private fun regexSetKey(set: RegexSet): RegexSetKey =
  set.name to set.scripts.map { it.copy(id = Uuid.NIL) }

private class NamedPresetContent(val name: String, val content: PresetContent)

private sealed interface KeyedSaveOutcome {
  data class Saved(val id: Uuid) : KeyedSaveOutcome

  data object StorageFull : KeyedSaveOutcome

  data object CouldNotSave : KeyedSaveOutcome
}

private interface TavoKeyedKind<Row, Mapped, Key> {
  val kind: TavoItemKind

  suspend fun loadExisting(): MutableMap<Key, Uuid>

  fun rowId(row: Row): Long

  fun label(row: Row): String

  fun map(row: Row): TavoMapResult<Mapped>

  fun key(mapped: Mapped): Key

  fun name(mapped: Mapped): String

  suspend fun save(mapped: Mapped): KeyedSaveOutcome

  fun onResolved(tavoId: Long, mapped: Mapped, id: Uuid)
}

private fun readSnapshot(database: TavoDatabase): DatabaseSnapshot {
  val conversations = database.conversations()
  val activeConvIds = conversations.map { it.id }.toSet()
  return DatabaseSnapshot(
    characters = database.characters(),
    personas = database.personas(),
    lorebooks = database.lorebooks(),
    presets = database.presets(),
    regexSets = database.regexSets(),
    conversations = conversations,
    messageIdsByConversation = database.messageIdsByConversation(activeConvIds),
    variantIdsByConversation = database.variantIdsByConversation(activeConvIds),
    activeEndpointCount = database.skippedEndpointCount,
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
  val regexSets: List<TavoRegexRow>,
  val conversations: List<TavoConversationRow>,
  val messageIdsByConversation: Map<Long, List<Long>>,
  val variantIdsByConversation: Map<Long, Map<Long, List<Long>>>,
  val activeEndpointCount: Int,
) {
  val totalItems: Int
    get() = characters.size + personas.size + lorebooks.size + presets.size + regexSets.size + conversations.size

  val plannedItems: List<Pair<String, TavoItemKind>> by lazy {
    val charNames = characters.associate { it.id to it.name }
    characters.map { it.label() to TavoItemKind.Character } +
      personas.map { it.label() to TavoItemKind.Persona } +
      lorebooks.map { it.label() to TavoItemKind.Lorebook } +
      presets.map { it.label() to TavoItemKind.Preset } +
      regexSets.map { it.label() to TavoItemKind.RegexSet } +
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
  val regexSetIds = mutableMapOf<Long, Uuid>()
  var storageFull = false
  private var done = 0
  private var activeKind: TavoItemKind? = null
  private val doneByKind = mutableMapOf<TavoItemKind, Int>()
  private val totalsByKind = listOf(
    TavoItemKind.Character to snapshot.characters.size,
    TavoItemKind.Persona to snapshot.personas.size,
    TavoItemKind.Lorebook to snapshot.lorebooks.size,
    TavoItemKind.Preset to snapshot.presets.size,
    TavoItemKind.RegexSet to snapshot.regexSets.size,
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
