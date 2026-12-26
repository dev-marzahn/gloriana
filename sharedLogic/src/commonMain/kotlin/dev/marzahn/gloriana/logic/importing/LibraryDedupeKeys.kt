package dev.marzahn.gloriana.logic.importing

import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.logic.presets.ContinuePostfix
import dev.marzahn.gloriana.logic.presets.EntryPlacement
import dev.marzahn.gloriana.logic.presets.PresetContent
import dev.marzahn.gloriana.logic.presets.PresetEntry
import dev.marzahn.gloriana.logic.presets.PresetGroup
import dev.marzahn.gloriana.logic.presets.WrapperPrompts
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.roles.PromptRole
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
    val role: PromptRole,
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

private class LoadedOnFirstUse<T : Any>(private val load: suspend () -> T) {
  private var loaded: T? = null

  suspend fun value(): T = loaded ?: load().also { loaded = it }
}

internal class LibraryKeyIndex(library: KeyedLibrary) {
  private val lorebookKeys = LoadedOnFirstUse(library::lorebookKeys)
  private val presetKeys = LoadedOnFirstUse(library::presetKeys)
  private val regexSetKeys = LoadedOnFirstUse(library::regexSetKeys)

  suspend fun lorebookKeys(): MutableMap<LorebookDedupeKey, Uuid> = lorebookKeys.value()

  suspend fun presetKeys(): MutableMap<PresetDedupeKey, Uuid> = presetKeys.value()

  suspend fun regexSetKeys(): MutableMap<RegexSetDedupeKey, Uuid> = regexSetKeys.value()
}
