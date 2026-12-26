package dev.marzahn.gloriana.ui.lorebooks.entry

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.components.FieldHintGap
import dev.marzahn.gloriana.ui.components.FieldNote
import dev.marzahn.gloriana.ui.components.GlorianaTextField
import dev.marzahn.gloriana.ui.components.PageAnswer
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.field_optional
import dev.marzahn.gloriana.ui.resources.ic_close
import dev.marzahn.gloriana.ui.resources.lorebook_entry_remove_chip
import dev.marzahn.gloriana.ui.state.ListChange
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private const val CHIP_SEPARATOR = ','
private const val MOST_SUGGESTIONS = 5
private val ChipCloseIcon = 16.dp
private val ChipCloseTarget = 28.dp
private val ChipBorder = 1.dp
private val ChipSelectedBorder = 2.dp
private val TypingLeast = 140.dp
private val SuggestionHeight = 40.dp

internal class ChipsTyped(val chips: List<String>, val typing: String)

internal fun chipsTyped(text: String): ChipsTyped {
  val cut = text.lastIndexOf(CHIP_SEPARATOR)
  if (cut < 0) return ChipsTyped(emptyList(), text)
  return ChipsTyped(chipsIn(text.substring(0, cut)), text.substring(cut + 1))
}

internal fun chipsIn(text: String): List<String> =
  text.split(CHIP_SEPARATOR).map(String::trim).filter(String::isNotEmpty)

internal fun List<String>.withChips(added: List<String>): List<String> =
  added.fold(this) { chips, chip -> if (chip in chips) chips else chips + chip }

internal fun suggestionsFor(typing: String, choices: List<String>, chips: List<String>): List<String> {
  val wanted = typing.trim()
  if (wanted.isEmpty()) return emptyList()
  return choices.filter { it.contains(wanted, ignoreCase = true) && it !in chips }.take(MOST_SUGGESTIONS)
}

internal class ChipFieldText(
  val label: String,
  val placeholder: String,
  val hint: String?,
  val optional: Boolean = false,
)

@Composable
internal fun ChipField(
  text: ChipFieldText,
  chips: List<String>,
  onChange: (ListChange<String>) -> Unit,
  modifier: Modifier = Modifier,
  choices: List<String> = emptyList(),
) {
  val spacing = GlorianaTheme.spacing
  val typing = remember { ChipTyping() }
  val label = if (text.optional) stringResource(Res.string.field_optional, text.label) else text.label
  Column(modifier, verticalArrangement = Arrangement.spacedBy(FieldHintGap)) {
    Text(label, style = GlorianaTheme.type.material.labelMedium, color = GlorianaTheme.colors.textSubtle)
    FlowRow(
      Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(spacing.s6),
      verticalArrangement = Arrangement.spacedBy(spacing.s6),
    ) {
      chips.forEachIndexed { index, chip ->
        Chip(chip, selected = typing.lastSelected && index == chips.lastIndex) {
          typing.remove(chip, onChange)
        }
      }
      ChipTypingField(text.placeholder, typing, chips, onChange)
    }
    suggestionsFor(typing.text, choices, chips).forEach { choice ->
      Suggestion(choice) { typing.pick(choice, onChange) }
    }
    if (text.hint != null) FieldNote(AnnotatedString(text.hint), null)
  }
}

internal class ChipTyping {
  var text by mutableStateOf("")
    private set
  var lastSelected by mutableStateOf(false)
    private set

  fun commit(onChange: (ListChange<String>) -> Unit) = take(ChipsTyped(chipsIn(text), typing = ""), onChange)

  fun type(value: String, onChange: (ListChange<String>) -> Unit) = take(chipsTyped(value), onChange)

  fun pick(choice: String, onChange: (ListChange<String>) -> Unit) =
    take(ChipsTyped(listOf(choice), typing = ""), onChange)

  fun remove(chip: String, onChange: (ListChange<String>) -> Unit) {
    lastSelected = false
    onChange { it - chip }
  }

  fun backspaceOnEmpty(chips: List<String>, onChange: (ListChange<String>) -> Unit): Boolean {
    if (text.isNotEmpty() || chips.isEmpty()) return false
    if (lastSelected) onChange { it.dropLast(1) }
    lastSelected = !lastSelected
    return true
  }

  private fun take(typed: ChipsTyped, onChange: (ListChange<String>) -> Unit) {
    lastSelected = false
    text = typed.typing
    if (typed.chips.isNotEmpty()) onChange { it.withChips(typed.chips) }
  }
}

@Composable
private fun FlowRowScope.ChipTypingField(
  placeholder: String,
  typing: ChipTyping,
  chips: List<String>,
  onChange: (ListChange<String>) -> Unit,
) {
  GlorianaTextField(
    typing.text,
    { typing.type(it, onChange) },
    Modifier
      .weight(1f)
      .widthIn(min = TypingLeast)
      .onFocusChanged { if (!it.isFocused) typing.commit(onChange) }
      .onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        when (event.key) {
          Key.Enter, Key.NumPadEnter -> true.also { typing.commit(onChange) }
          Key.Backspace -> typing.backspaceOnEmpty(chips, onChange)
          else -> false
        }
      },
    placeholder = placeholder,
    keyboardOptions = KeyboardOptions(
      capitalization = KeyboardCapitalization.None,
      autoCorrectEnabled = false,
      imeAction = ImeAction.Done,
    ),
    keyboardActions = KeyboardActions(onDone = { typing.commit(onChange) }),
    answer = PageAnswer.AtOnce,
  )
}

@Composable
private fun Chip(chip: String, selected: Boolean, onRemove: () -> Unit) {
  val colors = GlorianaTheme.colors
  val shape = GlorianaTheme.shapes.control
  val remove = stringResource(Res.string.lorebook_entry_remove_chip, chip)
  Row(
    Modifier
      .background(colors.surface2, shape)
      .border(if (selected) ChipSelectedBorder else ChipBorder, if (selected) colors.accent else colors.border, shape)
      .padding(start = GlorianaTheme.spacing.s10, end = GlorianaTheme.spacing.s6),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(chip, style = GlorianaTheme.type.material.bodyMedium, color = colors.text)
    Box(
      Modifier
        .reachingPast(ChipCloseTarget)
        .tappable(shape, onClick = onRemove)
        .semantics { contentDescription = remove }
        .minimumInteractiveComponentSize()
        .size(ChipCloseTarget),
      contentAlignment = Alignment.Center,
    ) {
      Icon(painterResource(Res.drawable.ic_close), null, Modifier.size(ChipCloseIcon), tint = colors.textMuted)
    }
  }
}

private fun Modifier.reachingPast(drawn: Dp): Modifier = layout { measurable, _ ->
  val target = measurable.measure(Constraints())
  val side = drawn.roundToPx()
  layout(side, side) { target.place((side - target.width) / 2, (side - target.height) / 2) }
}

@Composable
private fun Suggestion(choice: String, onPick: () -> Unit) {
  Box(
    Modifier
      .fillMaxWidth()
      .heightIn(min = SuggestionHeight)
      .tappable(GlorianaTheme.shapes.control, onClick = onPick)
      .padding(horizontal = GlorianaTheme.spacing.s12),
    contentAlignment = Alignment.CenterStart,
  ) {
    Text(choice, style = GlorianaTheme.type.material.bodyLarge, color = GlorianaTheme.colors.text)
  }
}
