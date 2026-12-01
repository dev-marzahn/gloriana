package dev.marzahn.gloriana.ui.characters

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.characters.NoteRole
import dev.marzahn.gloriana.ui.characters.fields.LongTextField
import dev.marzahn.gloriana.ui.components.GlorianaTextField
import dev.marzahn.gloriana.ui.components.LabelledField
import dev.marzahn.gloriana.ui.components.Segment
import dev.marzahn.gloriana.ui.components.SegmentedControl
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.character_depth_hint
import dev.marzahn.gloriana.ui.resources.depth_invalid
import dev.marzahn.gloriana.ui.resources.field_depth
import dev.marzahn.gloriana.ui.resources.field_note
import dev.marzahn.gloriana.ui.resources.field_role
import dev.marzahn.gloriana.ui.resources.role_assistant
import dev.marzahn.gloriana.ui.resources.role_system
import dev.marzahn.gloriana.ui.resources.role_user
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource

private val DepthWidth = 96.dp
private val DepthHintReadableWidth = 128.dp

@Composable
internal fun NoteRow(input: PanelInput) {
  val note = input.copy.note
  val label = stringResource(Res.string.field_note)
  Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s12)) {
    OptionalField(label) {
      LongTextField(label, note.text, { input.edit(CharacterEdit.SetNoteText(it)) }, enabled = input.enabled)
    }
    SideBySideWhereBothFit(
      firstReadableWidth = DepthHintReadableWidth,
      first = { DepthField(input) },
      second = {
        LabelledField(stringResource(Res.string.field_role)) {
          SegmentedControl(
            roleSegments(),
            note.role,
            { input.edit(CharacterEdit.SetRole(it)) },
            enabled = input.enabled,
          )
        }
      },
    )
  }
}

@Composable
private fun SideBySideWhereBothFit(
  firstReadableWidth: Dp,
  first: @Composable () -> Unit,
  second: @Composable () -> Unit,
) {
  val gap = GlorianaTheme.spacing.s12
  Layout(listOf(first, second)) { (firsts, seconds), constraints ->
    val gapPx = gap.roundToPx()
    val firstLeast = firsts.maxOf { it.minIntrinsicWidth(constraints.maxHeight) }
    val firstWidth = maxOf(firstLeast, firstReadableWidth.roundToPx())
    val secondWidth = seconds.maxOf { it.maxIntrinsicWidth(constraints.maxHeight) }
    val sideBySide = constraints.maxWidth >= firstWidth + gapPx + secondWidth
    val free = constraints.copy(minWidth = 0, minHeight = 0)
    if (sideBySide) {
      val left = firsts.map { it.measure(free.copy(maxWidth = constraints.maxWidth - gapPx - secondWidth)) }
      val right = seconds.map { it.measure(free.copy(maxWidth = secondWidth)) }
      layout(constraints.maxWidth, (left + right).maxOf { it.height }) {
        left.forEach { it.place(0, 0) }
        right.forEach { it.place(constraints.maxWidth - secondWidth, 0) }
      }
    } else {
      val stacked = (firsts + seconds).map { it.measure(free) }
      layout(constraints.maxWidth, stacked.sumOf { it.height } + gapPx * (stacked.size - 1)) {
        var top = 0
        stacked.forEach { placeable ->
          placeable.place(0, top)
          top += placeable.height + gapPx
        }
      }
    }
  }
}

@Composable
private fun DepthField(input: PanelInput) {
  val error = if (input.page.session.depthInvalid) stringResource(Res.string.depth_invalid) else null
  KeptInViewWhileFocused(view = input.editing.depth.view) {
    LabelledField(
      stringResource(Res.string.field_depth),
      hint = AnnotatedString(stringResource(Res.string.character_depth_hint)),
      error = error,
    ) {
      GlorianaTextField(
        input.copy.note.depthText,
        { input.edit(CharacterEdit.SetDepth(it)) },
        Modifier.width(DepthWidth).focusRequester(input.editing.depth.focus),
        enabled = input.enabled,
        error = error,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
      )
    }
  }
}

@Composable
private fun roleSegments(): List<Segment<NoteRole>> = NoteRole.entries.map { role ->
  Segment(
    role,
    stringResource(
      when (role) {
        NoteRole.System -> Res.string.role_system
        NoteRole.User -> Res.string.role_user
        NoteRole.Assistant -> Res.string.role_assistant
      },
    ),
  )
}
