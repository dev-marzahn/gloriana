package dev.marzahn.gloriana.ui.characters

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.AnnotatedString
import dev.marzahn.gloriana.logic.prompt.macros.PronounOwner
import dev.marzahn.gloriana.ui.characters.fields.FieldMacros
import dev.marzahn.gloriana.ui.components.GlorianaTextField
import dev.marzahn.gloriana.ui.components.KeptInViewWhileFocused
import dev.marzahn.gloriana.ui.components.LabelledField
import dev.marzahn.gloriana.ui.components.PanelRow
import dev.marzahn.gloriana.ui.components.PronounFields
import dev.marzahn.gloriana.ui.components.textWithCode
import dev.marzahn.gloriana.ui.lorebooks.attach.LorebookAttachments
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.attach_hint_character
import dev.marzahn.gloriana.ui.resources.character_name_hint
import dev.marzahn.gloriana.ui.resources.character_no_name
import dev.marzahn.gloriana.ui.resources.field_description
import dev.marzahn.gloriana.ui.resources.field_examples
import dev.marzahn.gloriana.ui.resources.field_main_prompt
import dev.marzahn.gloriana.ui.resources.field_name
import dev.marzahn.gloriana.ui.resources.field_nickname
import dev.marzahn.gloriana.ui.resources.field_personality
import dev.marzahn.gloriana.ui.resources.field_post_history
import dev.marzahn.gloriana.ui.resources.field_scenario
import dev.marzahn.gloriana.ui.resources.overrides_hint
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private const val NAME_MACRO = "{{char}}"
private const val ORIGINAL_MACRO = "{{original}}"

internal fun identityRows(input: PanelInput): List<PanelRow> = listOf(
  { NameRow(input) },
  { ShortTextRow(input, CharacterText.Nickname, Res.string.field_nickname) },
  {
    PronounFields(
      input.copy.pronouns,
      PronounOwner.Character,
      { form, text -> input.edit(CharacterEdit.SetPronoun(form, text)) },
      enabled = input.enabled,
    )
  },
)

internal fun profileRows(input: PanelInput): List<PanelRow> = listOf(
  { LongTextRow(input, CharacterText.Description, Res.string.field_description) },
  { LongTextRow(input, CharacterText.Personality, Res.string.field_personality) },
  { LongTextRow(input, CharacterText.Scenario, Res.string.field_scenario) },
)

internal fun greetingRows(input: PanelInput): List<PanelRow> = listOf(
  { GreetingsBox(input) },
)

internal fun dialogueRows(input: PanelInput): List<PanelRow> = listOf(
  { LongTextRow(input, CharacterText.ExampleMessages, Res.string.field_examples) },
)

internal fun promptRows(input: PanelInput): List<PanelRow> = listOf(
  { OverrideRow(input, CharacterText.MainPrompt, Res.string.field_main_prompt) },
  { OverrideRow(input, CharacterText.PostHistoryInstructions, Res.string.field_post_history) },
  { NoteRow(input) },
)

internal fun lorebookRows(input: PanelInput): List<PanelRow> = listOf(
  {
    LorebookAttachments(
      input.page.attachments,
      stringResource(Res.string.attach_hint_character),
      input.enabled,
      onEdit = { input.edit(CharacterEdit.Lorebooks(it)) },
    )
  },
)

@Composable
private fun NameRow(input: PanelInput) {
  val error = if (input.page.session.nameMissing) stringResource(Res.string.character_no_name) else null
  KeptInViewWhileFocused(view = input.editing.name.view) {
    LabelledField(
      stringResource(Res.string.field_name),
      hint = textWithCode(Res.string.character_name_hint, NAME_MACRO),
      error = error,
    ) {
      GlorianaTextField(
        input.copy.text(CharacterText.Name),
        { input.edit(CharacterEdit.SetText(CharacterText.Name, it)) },
        Modifier.fillMaxWidth().focusRequester(input.editing.name.focus),
        enabled = input.enabled,
        error = error,
      )
    }
  }
}

@Composable
private fun OverrideRow(input: PanelInput, field: CharacterText, label: StringResource) {
  LongTextRow(input, field, label, overridesHint(), FieldMacros.WithOriginal)
}

@Composable
private fun overridesHint(): AnnotatedString = textWithCode(Res.string.overrides_hint, ORIGINAL_MACRO)
