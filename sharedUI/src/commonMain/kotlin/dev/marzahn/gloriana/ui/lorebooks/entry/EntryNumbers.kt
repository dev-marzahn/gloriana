package dev.marzahn.gloriana.ui.lorebooks.entry

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import dev.marzahn.gloriana.logic.lorebook.EntryPosition
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields

internal sealed interface ReadNumber<out V> {
  data class Value<V>(val value: V) : ReadNumber<V>

  data object Bad : ReadNumber<Nothing>
}

private fun wholeNumber(text: String): Int? = text.trim().toIntOrNull()?.takeIf { it >= 0 }

internal class NumberRule<V> private constructor(
  val field: EntryField<V>,
  private val whenEmpty: ReadNumber<V>,
  private val shownEmpty: V?,
  private val toValue: (Int) -> V,
) {
  fun read(text: String): ReadNumber<V> {
    if (text.isBlank()) return whenEmpty
    return wholeNumber(text)?.let { ReadNumber.Value(toValue(it)) } ?: ReadNumber.Bad
  }

  fun show(value: V): String = if (value == shownEmpty) "" else value.toString()

  companion object {
    fun required(field: EntryField<Int>) = NumberRule(field, ReadNumber.Bad, null) { it }

    fun optional(field: EntryField<Int?>) = NumberRule<Int?>(field, ReadNumber.Value(null), null) { it }

    fun offWhenEmpty(field: EntryField<Int>) = NumberRule(field, ReadNumber.Value(0), 0) { it }
  }
}

internal enum class UnsavedEdits { Held, Dropped }

internal class NumberEntry<V>(val rule: NumberRule<V>, fields: LorebookEntryFields, val folded: Boolean = false) {
  private var followed = rule.field.of(fields)
  var text by mutableStateOf(rule.show(followed))
    private set
  private var errorAsked by mutableStateOf(false)
  var wantsFocus by mutableStateOf(false)
  val focus = FocusRequester()

  val isBad: Boolean get() = rule.read(text) == ReadNumber.Bad

  val showsError: Boolean get() = errorAsked && isBad

  fun typed(value: String): ReadNumber<V> {
    text = value
    errorAsked = false
    return rule.read(value)
  }

  fun follow(fields: LorebookEntryFields, edits: UnsavedEdits) {
    val stored = rule.field.of(fields)
    val storedMoved = stored != followed
    followed = stored
    val textDisagrees = rule.read(text) != ReadNumber.Value(stored)
    if ((storedMoved || edits == UnsavedEdits.Dropped) && textDisagrees) {
      text = rule.show(stored)
      errorAsked = false
    }
  }

  fun askToFix() {
    errorAsked = true
  }
}

internal class EntryNumbers(fields: LorebookEntryFields) {
  val depth = NumberEntry(NumberRule.required(EntryNumberFields.Depth), fields)
  val order = NumberEntry(NumberRule.required(EntryNumberFields.Order), fields)
  val weight = NumberEntry(NumberRule.required(EntryNumberFields.Weight), fields, folded = true)
  val scanDepth = NumberEntry(NumberRule.optional(EntryNumberFields.ScanDepth), fields, folded = true)
  val sticky = NumberEntry(NumberRule.optional(EntryNumberFields.Sticky), fields, folded = true)
  val cooldown = NumberEntry(NumberRule.optional(EntryNumberFields.Cooldown), fields, folded = true)
  val delay = NumberEntry(NumberRule.optional(EntryNumberFields.Delay), fields, folded = true)
  val delayUntilRecursion =
    NumberEntry(NumberRule.offWhenEmpty(EntryNumberFields.DelayUntilRecursion), fields, folded = true)

  private val all = listOf(depth, order, weight, scanDepth, sticky, cooldown, delay, delayUntilRecursion)

  var unfoldAsked by mutableStateOf(false)

  fun anyBad(fields: LorebookEntryFields): Boolean = shownIn(fields).any(NumberEntry<*>::isBad)

  fun follow(fields: LorebookEntryFields, edits: UnsavedEdits) = all.forEach { it.follow(fields, edits) }

  fun check(fields: LorebookEntryFields): Boolean {
    val bad = shownIn(fields).filter(NumberEntry<*>::isBad)
    bad.forEach(NumberEntry<*>::askToFix)
    val first = bad.firstOrNull() ?: return true
    if (first.folded) unfoldAsked = true
    first.wantsFocus = true
    return false
  }

  private fun shownIn(fields: LorebookEntryFields): List<NumberEntry<*>> =
    if (fields.position == EntryPosition.AtDepth) all else all - depth
}

@Composable
internal fun rememberEntryNumbers(key: Any, fields: LorebookEntryFields, edits: UnsavedEdits): EntryNumbers {
  val numbers = remember(key) { EntryNumbers(fields) }
  LaunchedEffect(numbers, fields, edits) { numbers.follow(fields, edits) }
  return numbers
}
