package dev.marzahn.gloriana.ui.presets

import androidx.compose.runtime.Stable
import dev.marzahn.gloriana.logic.presets.EntryPlacement
import dev.marzahn.gloriana.logic.presets.PresetEntry
import dev.marzahn.gloriana.ui.components.AskToFix
import dev.marzahn.gloriana.ui.components.TypedField

@Stable
internal class PresetEntryFields(
  val depth: TypedField<Int>,
  val name: TypedField<String>,
) {
  fun anyBad(entry: PresetEntry): Boolean = depthBad(entry) || nameBad(entry)

  fun title(entry: PresetEntry, storedName: String): String =
    if (entry.filledByApp) entry.name else name.text.trim().ifEmpty { storedName }

  fun check(entry: PresetEntry): Boolean {
    val badDepth = depthBad(entry)
    val badName = nameBad(entry)
    if (badDepth) depth.askToFix(AskToFix.TakeFocus)
    if (badName) name.askToFix(if (badDepth) AskToFix.KeepFocus else AskToFix.TakeFocus)
    return !badDepth && !badName
  }

  private fun depthBad(entry: PresetEntry): Boolean = entry.placement is EntryPlacement.InChat && depth.isBad

  private fun nameBad(entry: PresetEntry): Boolean = !entry.filledByApp && name.isBad
}
