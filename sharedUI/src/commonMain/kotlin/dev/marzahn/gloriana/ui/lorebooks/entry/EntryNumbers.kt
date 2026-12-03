package dev.marzahn.gloriana.ui.lorebooks.entry

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.marzahn.gloriana.logic.lorebook.EntryPosition
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.ui.components.AskToFix
import dev.marzahn.gloriana.ui.components.NumberRule
import dev.marzahn.gloriana.ui.components.TypedNumber
import dev.marzahn.gloriana.ui.components.UnsavedEdits

internal class EntryNumber<V>(
  val field: EntryField<V>,
  rule: NumberRule<V>,
  fields: LorebookEntryFields,
  val folded: Boolean = false,
) {
  val number = TypedNumber(rule, field.of(fields))

  fun follow(fields: LorebookEntryFields, edits: UnsavedEdits) = number.follow(field.of(fields), edits)
}

internal class EntryNumbers(fields: LorebookEntryFields) {
  val depth = EntryNumber(EntryNumberFields.Depth, NumberRule.Required, fields)
  val order = EntryNumber(EntryNumberFields.Order, NumberRule.Required, fields)
  val weight = EntryNumber(EntryNumberFields.Weight, NumberRule.Required, fields, folded = true)
  val scanDepth = EntryNumber(EntryNumberFields.ScanDepth, NumberRule.Optional, fields, folded = true)
  val sticky = EntryNumber(EntryNumberFields.Sticky, NumberRule.Optional, fields, folded = true)
  val cooldown = EntryNumber(EntryNumberFields.Cooldown, NumberRule.Optional, fields, folded = true)
  val delay = EntryNumber(EntryNumberFields.Delay, NumberRule.Optional, fields, folded = true)
  val delayUntilRecursion =
    EntryNumber(EntryNumberFields.DelayUntilRecursion, NumberRule.OffWhenEmpty, fields, folded = true)

  private val all = listOf(depth, order, weight, scanDepth, sticky, cooldown, delay, delayUntilRecursion)

  var unfoldAsked by mutableStateOf(false)

  fun anyBad(fields: LorebookEntryFields): Boolean = badIn(fields).isNotEmpty()

  fun follow(fields: LorebookEntryFields, edits: UnsavedEdits) = all.forEach { it.follow(fields, edits) }

  fun check(fields: LorebookEntryFields): Boolean {
    val bad = badIn(fields)
    val first = bad.firstOrNull() ?: return true
    bad.forEach { it.number.askToFix(if (it == first) AskToFix.TakeFocus else AskToFix.KeepFocus) }
    if (first.folded) unfoldAsked = true
    return false
  }

  private fun badIn(fields: LorebookEntryFields): List<EntryNumber<*>> {
    val shown = if (fields.position == EntryPosition.AtDepth) all else all - depth
    return shown.filter { it.number.isBad }
  }
}

@Composable
internal fun rememberEntryNumbers(key: Any, fields: LorebookEntryFields, edits: UnsavedEdits): EntryNumbers {
  val numbers = remember(key) { EntryNumbers(fields) }
  LaunchedEffect(numbers, fields, edits) { numbers.follow(fields, edits) }
  return numbers
}
