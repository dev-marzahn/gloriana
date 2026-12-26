package dev.marzahn.gloriana.ui.lorebooks.entry

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.marzahn.gloriana.logic.lorebook.EntryPosition
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.ui.components.AskToFix
import dev.marzahn.gloriana.ui.components.FieldRule
import dev.marzahn.gloriana.ui.components.TypedField
import dev.marzahn.gloriana.ui.components.UnsavedEdits

internal val ChanceRange = 0..100
internal val ChanceRule = FieldRule.NumberWithin(ChanceRange)

internal class EntryNumber<V>(
  val field: EntryField<V>,
  rule: FieldRule<V>,
  fields: LorebookEntryFields,
  val folded: Boolean = false,
) {
  val number = TypedField(rule, field.of(fields))

  fun follow(fields: LorebookEntryFields, edits: UnsavedEdits) = number.follow(field.of(fields), edits)
}

internal class EntryNumbers(fields: LorebookEntryFields) {
  val depth = EntryNumber(EntryNumberFields.Depth, FieldRule.RequiredNumber, fields)
  val order = EntryNumber(EntryNumberFields.Order, FieldRule.RequiredNumber, fields)
  val chance = EntryNumber(EntryNumberFields.Chance, ChanceRule, fields, folded = true)
  val weight = EntryNumber(EntryNumberFields.Weight, FieldRule.RequiredNumber, fields, folded = true)
  val scanDepth = EntryNumber(EntryNumberFields.ScanDepth, FieldRule.OptionalNumber, fields, folded = true)
  val sticky = EntryNumber(EntryNumberFields.Sticky, FieldRule.OptionalNumber, fields, folded = true)
  val cooldown = EntryNumber(EntryNumberFields.Cooldown, FieldRule.OptionalNumber, fields, folded = true)
  val delay = EntryNumber(EntryNumberFields.Delay, FieldRule.OptionalNumber, fields, folded = true)
  val delayUntilRecursion =
    EntryNumber(EntryNumberFields.DelayUntilRecursion, FieldRule.OffWhenEmpty, fields, folded = true)

  private val all = listOf(depth, order, chance, weight, scanDepth, sticky, cooldown, delay, delayUntilRecursion)

  var unfoldAsked by mutableStateOf(false)

  fun holdsOnLeave(fields: LorebookEntryFields, stored: LorebookEntryFields?): Boolean =
    !isUntouched(fields, stored) && badIn(fields).isNotEmpty()

  fun checkOnLeave(fields: LorebookEntryFields, stored: LorebookEntryFields?): Boolean =
    isUntouched(fields, stored) || check(fields)

  fun follow(fields: LorebookEntryFields, edits: UnsavedEdits) = all.forEach { it.follow(fields, edits) }

  fun check(fields: LorebookEntryFields): Boolean {
    val bad = badIn(fields)
    val first = bad.firstOrNull() ?: return true
    bad.forEach { it.number.askToFix(if (it == first) AskToFix.TakeFocus else AskToFix.KeepFocus) }
    if (first.folded) unfoldAsked = true
    return false
  }

  private fun isUntouched(fields: LorebookEntryFields, stored: LorebookEntryFields?): Boolean =
    fields == stored && all.none { it.number.isEdited }

  private fun badIn(fields: LorebookEntryFields): List<EntryNumber<*>> {
    val unused = setOfNotNull(
      depth.takeIf { fields.position != EntryPosition.AtDepth },
      chance.takeIf { !fields.useProbability && !it.number.isEdited },
    )
    return (all - unused).filter { it.number.isBad }
  }
}

@Composable
internal fun rememberEntryNumbers(key: Any, fields: LorebookEntryFields, edits: UnsavedEdits): EntryNumbers {
  val numbers = remember(key) { EntryNumbers(fields) }
  SideEffect(numbers, fields, edits) { numbers.follow(fields, edits) }
  return numbers
}
