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
import dev.marzahn.gloriana.ui.components.FieldNote
import dev.marzahn.gloriana.ui.components.GlorianaTextField
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.field_optional
import dev.marzahn.gloriana.ui.resources.ic_close
import dev.marzahn.gloriana.ui.resources.lorebook_entry_remove_chip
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

internal fun chipsTyped(chips: List<String>, text: String): ChipsTyped {
  val cut = text.lastIndexOf(CHIP_SEPARATOR)
  if (cut < 0) return ChipsTyped(chips, text)
  return ChipsTyped(chips.withChips(text.substring(0, cut)), text.substring(cut + 1))
}

internal fun List<String>.withChips(text: String): List<String> =
  text.split(CHIP_SEPARATOR).map(String::trim).filter(String::isNotEmpty).fold(this) { chips, chip ->
    if (chip in chips) chips else chips + chip
  }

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
  onChange: (List<String>) -> Unit,
  modifier: Modifier = Modifier,
  choices: List<String> = emptyList(),
) {
  val spacing = GlorianaTheme.spacing
  val typing = remember { ChipTyping() }
  val label = if (text.optional) stringResource(Res.string.field_optional, text.label) else text.label
  Column(modifier, verticalArrangement = Arrangement.spacedBy(spacing.s6)) {
    Text(label, style = GlorianaTheme.type.material.labelMedium, color = GlorianaTheme.colors.textSubtle)
    FlowRow(
      Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(spacing.s6),
      verticalArrangement = Arrangement.spacedBy(spacing.s6),
    ) {
      chips.forEachIndexed { index, chip ->
        Chip(chip, selected = typing.lastSelected && index == chips.lastIndex) {
          onChange(typing.remove(chips, chip))
        }
      }
      ChipTypingField(text.placeholder, typing, chips, onChange)
    }
    suggestionsFor(typing.text, choices, chips).forEach { choice ->
      Suggestion(choice) { onChange(typing.pick(chips, choice)) }
    }
    FieldNote(text.hint?.let(::AnnotatedString), null)
  }
}

internal class ChipTyping {
  var text by mutableStateOf("")
    private set
  var lastSelected by mutableStateOf(false)
    private set

  fun commit(chips: List<String>): List<String> {
    lastSelected = false
    return chips.withChips(text).also { text = "" }
  }

  fun type(chips: List<String>, value: String): List<String> {
    lastSelected = false
    val typed = chipsTyped(chips, value)
    text = typed.typing
    return typed.chips
  }

  fun remove(chips: List<String>, chip: String): List<String> {
    lastSelected = false
    return chips - chip
  }

  fun pick(chips: List<String>, choice: String): List<String> {
    lastSelected = false
    text = ""
    return chips + choice
  }

  fun backspaceOnEmpty(chips: List<String>): List<String>? {
    if (text.isNotEmpty() || chips.isEmpty()) return null
    val next = if (lastSelected) chips.dropLast(1) else chips
    lastSelected = !lastSelected
    return next
  }
}

@Composable
private fun FlowRowScope.ChipTypingField(
  placeholder: String,
  typing: ChipTyping,
  chips: List<String>,
  onChange: (List<String>) -> Unit,
) {
  fun changeTo(next: List<String>) {
    if (next != chips) onChange(next)
  }
  GlorianaTextField(
    typing.text,
    { changeTo(typing.type(chips, it)) },
    Modifier
      .weight(1f)
      .widthIn(min = TypingLeast)
      .onFocusChanged { if (!it.isFocused) changeTo(typing.commit(chips)) }
      .onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        when (event.key) {
          Key.Enter, Key.NumPadEnter -> true.also { changeTo(typing.commit(chips)) }
          Key.Backspace -> typing.backspaceOnEmpty(chips)?.let(::changeTo) != null
          else -> false
        }
      },
    placeholder = placeholder,
    keyboardOptions = KeyboardOptions(
      capitalization = KeyboardCapitalization.None,
      autoCorrectEnabled = false,
      imeAction = ImeAction.Done,
    ),
    keyboardActions = KeyboardActions(onDone = { changeTo(typing.commit(chips)) }),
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
