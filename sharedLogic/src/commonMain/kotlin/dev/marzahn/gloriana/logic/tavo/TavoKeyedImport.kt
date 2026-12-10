package dev.marzahn.gloriana.logic.tavo

import kotlin.uuid.Uuid

internal suspend fun <Row, Mapped, Key> importKeyedItems(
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

internal sealed interface KeyedSaveOutcome {
  data class Saved(val id: Uuid) : KeyedSaveOutcome

  data object StorageFull : KeyedSaveOutcome

  data object CouldNotSave : KeyedSaveOutcome
}

internal interface TavoKeyedKind<Row, Mapped, Key> {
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
