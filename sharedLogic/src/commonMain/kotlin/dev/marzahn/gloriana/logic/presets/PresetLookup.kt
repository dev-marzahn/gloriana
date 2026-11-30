package dev.marzahn.gloriana.logic.presets

import dev.marzahn.gloriana.logic.presets.storage.DefaultPreset
import dev.marzahn.gloriana.logic.presets.storage.PresetDao
import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

class PresetLookup internal constructor(private val dao: PresetDao, private val preset: DefaultPreset) {
  suspend fun exists(id: Uuid): Boolean = dao.exists(id)

  fun default(): Flow<Uuid?> = preset.shipped.observeUnsetUntilShipped()
}
