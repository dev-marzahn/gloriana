package dev.marzahn.gloriana.logic.tavo

import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryQuestion
import dev.marzahn.gloriana.logic.importing.ImportOutcome
import dev.marzahn.gloriana.logic.importing.KeyedLibrary
import dev.marzahn.gloriana.logic.importing.KeyedSaveOutcome
import dev.marzahn.gloriana.logic.importing.LorebookDedupeKey
import dev.marzahn.gloriana.logic.importing.PresetDedupeKey
import dev.marzahn.gloriana.logic.importing.RegexSetDedupeKey
import dev.marzahn.gloriana.logic.importing.lorebookDedupeKey
import dev.marzahn.gloriana.logic.importing.presetDedupeKey
import dev.marzahn.gloriana.logic.importing.regexSetDedupeKey
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.personas.PersonaImport
import dev.marzahn.gloriana.logic.personas.PersonaImportResult
import dev.marzahn.gloriana.logic.presets.PresetContent
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.logic.tasks.TaskProgress
import kotlin.uuid.Uuid

internal class TavoDatabaseImporter(
  private val reader: TavoSnapshotReader,
  private val characters: TavoCharacters,
  private val personas: PersonaImport,
  private val library: KeyedLibrary,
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
      reader.read(database)
    } catch (_: CorruptObjectBoxException) {
      return ImportOutcome.Failed(TavoBackupProblem.Damaged)
    }
    val state = TavoRunState(snapshot, onProgress)
    state.emitProgress()
    val rows = snapshot.library
    val avatars = TavoAvatars(archive)
    characters.importAll(rows.characters, avatars, alreadyInLibrary, state)
    importPersonas(rows.personas, avatars, state)
    importLorebooks(rows.lorebooks, rows.characters, state)
    importPresets(rows.presets, state)
    importRegexSets(rows.regexSets, state)
    recordSkippedKinds(snapshot, state)
    chatImporter.importAll(database, snapshot, state)
    return ImportOutcome.Completed(state.report())
  }

  private suspend fun importPersonas(rows: List<TavoPersonaRow>, avatars: TavoAvatars, state: TavoRunState) {
    if (rows.isEmpty()) return
    state.startKind(TavoItemKind.Persona)
    for (row in rows) {
      importOnePersona(row, avatars, state)
      state.advance()
    }
  }

  private suspend fun importOnePersona(row: TavoPersonaRow, avatars: TavoAvatars, state: TavoRunState) {
    val label = row.label()
    if (state.storageFull) {
      state.failed += TavoFailedItem(label, TavoItemKind.Persona, TavoItemFailure.StorageFull)
      return
    }
    when (val result = personas.importOrFind(row.name, row.description, avatars.file(row.avatar, label))) {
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
    importKeyedItems(rows, state, lorebookImportKind(state))
    for (row in characterRows) {
      if (row.id !in state.importedOrUpdatedCharacterIds) continue
      val glorianaCharId = state.characterIds[row.id]
      val lorebookId = row.worldLorebookName()?.let { state.lorebookIdsByName[it] }
      if (glorianaCharId != null && lorebookId != null) {
        library.attachLorebook(lorebookId, glorianaCharId)
      }
    }
  }

  private suspend fun importPresets(rows: List<TavoPresetRow>, state: TavoRunState) {
    importKeyedItems(rows, state, presetImportKind(state))
  }

  private suspend fun importRegexSets(rows: List<TavoRegexRow>, state: TavoRunState) {
    importKeyedItems(rows, state, regexSetImportKind(state))
  }

  private fun lorebookImportKind(state: TavoRunState) =
    object : TavoKeyedKind<TavoLorebookRow, Lorebook, LorebookDedupeKey> {
      override val kind = TavoItemKind.Lorebook

      override suspend fun loadExisting() = library.lorebookKeys()

      override fun rowId(row: TavoLorebookRow) = row.id

      override fun label(row: TavoLorebookRow) = row.label()

      override fun map(row: TavoLorebookRow) = row.toLorebook(ids)

      override fun key(mapped: Lorebook) = lorebookDedupeKey(mapped)

      override fun name(mapped: Lorebook) = mapped.name

      override suspend fun save(mapped: Lorebook): KeyedSaveOutcome = library.saveLorebook(mapped)

      override fun onResolved(tavoId: Long, mapped: Lorebook, id: Uuid) {
        state.lorebookIds[tavoId] = id
        state.lorebookIdsByName.putIfAbsent(mapped.name, id)
      }
    }

  private fun presetImportKind(state: TavoRunState) =
    object : TavoKeyedKind<TavoPresetRow, NamedPresetContent, PresetDedupeKey> {
      override val kind = TavoItemKind.Preset

      override suspend fun loadExisting() = library.presetKeys()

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

      override fun key(mapped: NamedPresetContent) = presetDedupeKey(mapped.name, mapped.content)

      override fun name(mapped: NamedPresetContent) = mapped.name

      override suspend fun save(mapped: NamedPresetContent): KeyedSaveOutcome =
        library.savePresetContent(mapped.name, mapped.content)

      override fun onResolved(tavoId: Long, mapped: NamedPresetContent, id: Uuid) {
        state.presetIds[tavoId] = id
      }
    }

  private fun regexSetImportKind(state: TavoRunState) =
    object : TavoKeyedKind<TavoRegexRow, RegexSet, RegexSetDedupeKey> {
      override val kind = TavoItemKind.RegexSet

      override suspend fun loadExisting() = library.regexSetKeys()

      override fun rowId(row: TavoRegexRow) = row.id

      override fun label(row: TavoRegexRow) = row.label()

      override fun map(row: TavoRegexRow) = row.toRegexSet(ids)

      override fun key(mapped: RegexSet) = regexSetDedupeKey(mapped)

      override fun name(mapped: RegexSet) = mapped.name

      override suspend fun save(mapped: RegexSet): KeyedSaveOutcome = library.saveRegexSet(mapped)

      override fun onResolved(tavoId: Long, mapped: RegexSet, id: Uuid) {
        state.regexSetIds[tavoId] = id
      }
    }
}

private class NamedPresetContent(val name: String, val content: PresetContent)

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

internal class TavoRunState(
  private val snapshot: DatabaseSnapshot,
  private val onProgress: (TavoImportProgress) -> Unit,
) {
  val imported = mutableListOf<TavoImportedItem>()
  val skipped = mutableListOf<TavoSkippedItem>()
  val failed = mutableListOf<TavoFailedItem>()
  val characterIds = mutableMapOf<Long, Uuid>()
  val importedOrUpdatedCharacterIds = mutableSetOf<Long>()
  val characterNames = snapshot.library.characterNames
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
  private val totalsByKind = snapshot.totalsByKind.filter { (_, total) -> total > 0 }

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
      TavoImportProgress(
        progress = TaskProgress(done = currentDone, of = total),
        reading = false,
        kinds = kindRows,
        buildCutReport = {
          val remaining = snapshot.plannedItems.drop(currentDone).map { (name, kind) ->
            TavoFailedItem(name, kind, TavoItemFailure.BackgroundTimeRanOut)
          }
          TavoBackupImportReport(snapshotImported, snapshotSkipped, snapshotFailed + remaining)
        },
      ),
    )
  }

  fun report(): TavoBackupImportReport = TavoBackupImportReport(imported.toList(), skipped.toList(), failed.toList())
}
