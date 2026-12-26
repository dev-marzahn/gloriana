package dev.marzahn.gloriana.ui.characters

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.characters.fields.LongTextField
import dev.marzahn.gloriana.ui.components.GlorianaTextField
import dev.marzahn.gloriana.ui.components.KeptInViewWhileFocused
import dev.marzahn.gloriana.ui.components.LabelPlace
import dev.marzahn.gloriana.ui.components.LabelledField
import dev.marzahn.gloriana.ui.components.SegmentedControl
import dev.marzahn.gloriana.ui.components.SideBySideWhereBothFit
import dev.marzahn.gloriana.ui.components.promptRoleSegments
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.character_depth_hint
import dev.marzahn.gloriana.ui.resources.depth_invalid
import dev.marzahn.gloriana.ui.resources.field_depth
import dev.marzahn.gloriana.ui.resources.field_note
import dev.marzahn.gloriana.ui.resources.field_role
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
            promptRoleSegments(),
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
private fun DepthField(input: PanelInput) {
  val error = if (input.page.session.depthInvalid) stringResource(Res.string.depth_invalid) else null
  KeptInViewWhileFocused(view = input.editing.focus.depth.view) {
    LabelledField(
      stringResource(Res.string.field_depth),
      hint = AnnotatedString(stringResource(Res.string.character_depth_hint)),
      error = error,
      labelPlace = LabelPlace.Above,
    ) {
      GlorianaTextField(
        input.copy.note.depthText,
        { input.edit(CharacterEdit.SetDepth(it)) },
        Modifier.width(DepthWidth).focusRequester(input.editing.focus.depth.focus),
        enabled = input.enabled,
        error = error,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
      )
    }
  }
}
