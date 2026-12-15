package dev.marzahn.gloriana.logic.importing

import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.logic.lorebook.LorebookRepository
import dev.marzahn.gloriana.logic.presets.ContinuePostfix
import dev.marzahn.gloriana.logic.presets.EntryPlacement
import dev.marzahn.gloriana.logic.presets.EntryRole
import dev.marzahn.gloriana.logic.presets.PresetContent
import dev.marzahn.gloriana.logic.presets.PresetEntry
import dev.marzahn.gloriana.logic.presets.PresetGroup
import dev.marzahn.gloriana.logic.presets.PresetRepository
import dev.marzahn.gloriana.logic.presets.StoredPreset
import dev.marzahn.gloriana.logic.presets.WrapperPrompts
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetRepository
import kotlinx.coroutines.flow.first
import kotlin.uuid.Uuid

internal data class LorebookDedupeKey(
  val name: String,
  val global: Boolean,
  val entries: List<LorebookEntryFields>,
)

internal sealed interface PresetRowKey {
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

internal data class PresetDedupeKey(
  val name: String,
  val rows: List<PresetRowKey>,
  val wrappers: WrapperPrompts,
  val continuePostfix: ContinuePostfix,
)

internal data class RegexSetDedupeKey(
  val name: String,
  val scripts: List<RegexScript>,
)

internal fun lorebookDedupeKey(lorebook: Lorebook): LorebookDedupeKey =
  LorebookDedupeKey(lorebook.name, lorebook.global, lorebook.entries.map { it.fields })

internal fun presetDedupeKey(name: String, content: PresetContent): PresetDedupeKey = PresetDedupeKey(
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

internal fun regexSetDedupeKey(set: RegexSet): RegexSetDedupeKey =
  RegexSetDedupeKey(set.name, set.scripts.map { it.copy(id = Uuid.NIL) })

internal suspend fun loadExistingLorebooks(lorebooks: LorebookRepository): MutableMap<LorebookDedupeKey, Uuid> {
  val map = mutableMapOf<LorebookDedupeKey, Uuid>()
  for (item in lorebooks.lorebooks().first()) {
    val full = lorebooks.lorebook(item.id).first() ?: continue
    map[lorebookDedupeKey(full)] = full.id
  }
  return map
}

internal suspend fun loadExistingPresets(presets: PresetRepository): MutableMap<PresetDedupeKey, Uuid> {
  val map = mutableMapOf<PresetDedupeKey, Uuid>()
  for (summary in presets.presets().first()) {
    val stored = presets.preset(summary.id).first() as? StoredPreset.Readable ?: continue
    map[presetDedupeKey(stored.preset.name, stored.preset.content)] = stored.preset.id
  }
  return map
}

internal suspend fun loadExistingRegexSets(regexSets: RegexSetRepository): MutableMap<RegexSetDedupeKey, Uuid> =
  regexSets.all().associateTo(mutableMapOf()) { set -> regexSetDedupeKey(set) to set.id }

internal class LibraryKeyIndex(
  private val lorebooks: LorebookRepository,
  private val presets: PresetRepository,
  private val regexSets: RegexSetRepository,
) {
  private var lorebookKeys: MutableMap<LorebookDedupeKey, Uuid>? = null
  private var presetKeys: MutableMap<PresetDedupeKey, Uuid>? = null
  private var regexSetKeys: MutableMap<RegexSetDedupeKey, Uuid>? = null

  suspend fun lorebookKeys(): MutableMap<LorebookDedupeKey, Uuid> =
    lorebookKeys ?: loadExistingLorebooks(lorebooks).also { lorebookKeys = it }

  suspend fun presetKeys(): MutableMap<PresetDedupeKey, Uuid> =
    presetKeys ?: loadExistingPresets(presets).also { presetKeys = it }

  suspend fun regexSetKeys(): MutableMap<RegexSetDedupeKey, Uuid> =
    regexSetKeys ?: loadExistingRegexSets(regexSets).also { regexSetKeys = it }
}
