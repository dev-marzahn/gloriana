package dev.marzahn.gloriana.ui.characters

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.AnnotatedString
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.prompt.macros.PronounOwner
import dev.marzahn.gloriana.logic.tags.TagWithCount
import dev.marzahn.gloriana.ui.characters.fields.LongTextField
import dev.marzahn.gloriana.ui.components.FieldInView
import dev.marzahn.gloriana.ui.components.GlorianaTextField
import dev.marzahn.gloriana.ui.components.KeptInViewWhileFocused
import dev.marzahn.gloriana.ui.components.LabelledField
import dev.marzahn.gloriana.ui.components.Panel
import dev.marzahn.gloriana.ui.components.PanelRow
import dev.marzahn.gloriana.ui.components.PronounFields
import dev.marzahn.gloriana.ui.components.textWithCode
import dev.marzahn.gloriana.ui.lists.ScrollViewport
import dev.marzahn.gloriana.ui.lorebooks.attach.LorebookAttachments
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.attach_hint_character
import dev.marzahn.gloriana.ui.resources.character_name_hint
import dev.marzahn.gloriana.ui.resources.character_no_name
import dev.marzahn.gloriana.ui.resources.field_description
import dev.marzahn.gloriana.ui.resources.field_examples
import dev.marzahn.gloriana.ui.resources.field_greeting
import dev.marzahn.gloriana.ui.resources.field_main_prompt
import dev.marzahn.gloriana.ui.resources.field_name
import dev.marzahn.gloriana.ui.resources.field_nickname
import dev.marzahn.gloriana.ui.resources.field_personality
import dev.marzahn.gloriana.ui.resources.field_post_history
import dev.marzahn.gloriana.ui.resources.field_scenario
import dev.marzahn.gloriana.ui.resources.ic_description
import dev.marzahn.gloriana.ui.resources.ic_lock
import dev.marzahn.gloriana.ui.resources.overrides_hint
import dev.marzahn.gloriana.ui.resources.panel_model
import dev.marzahn.gloriana.ui.resources.panel_private
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private const val NAME_MACRO = "{{char}}"
private const val ORIGINAL_MACRO = "{{original}}"

class CharacterFieldEditing(
  val name: FieldInView,
  val depth: FieldInView,
  val onEdit: (CharacterEdit) -> Unit,
  val onAddGreeting: (GreetingList) -> Int?,
  val onAvatar: (PickedFile) -> Unit,
  val onRetry: () -> Unit,
  val viewport: ScrollViewport,
  val knownTags: List<TagWithCount> = emptyList(),
)

internal class PanelInput(val page: CharacterPageState.Shown, val editing: CharacterFieldEditing) {
  val copy: CharacterCopy get() = page.copy
  val enabled: Boolean get() = !page.session.isSaving

  fun edit(edit: CharacterEdit) = editing.onEdit(edit)
}

@Composable
fun CharacterPanels(page: CharacterPageState.Shown, editing: CharacterFieldEditing, modifier: Modifier = Modifier) {
  val input = PanelInput(page, editing)
  Column(modifier, verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s24)) {
    Panel(Res.drawable.ic_description, stringResource(Res.string.panel_model), sentRows(input))
    Panel(Res.drawable.ic_lock, stringResource(Res.string.panel_private), privateRows(input))
  }
}

private fun sentRows(input: PanelInput): List<PanelRow> = listOf(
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
  { LongTextRow(input, CharacterText.Description, Res.string.field_description) },
  { LongTextRow(input, CharacterText.Personality, Res.string.field_personality) },
  { LongTextRow(input, CharacterText.Scenario, Res.string.field_scenario) },
  { LongTextRow(input, CharacterText.Greeting, Res.string.field_greeting) },
  { GreetingsRow(input, GreetingList.Alternate) },
  { GreetingsRow(input, GreetingList.Group) },
  { LongTextRow(input, CharacterText.ExampleMessages, Res.string.field_examples) },
  { LongTextRow(input, CharacterText.MainPrompt, Res.string.field_main_prompt, overridesHint()) },
  { LongTextRow(input, CharacterText.PostHistoryInstructions, Res.string.field_post_history, overridesHint()) },
  { NoteRow(input) },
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
private fun overridesHint(): AnnotatedString = textWithCode(Res.string.overrides_hint, ORIGINAL_MACRO)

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
internal fun OptionalField(label: String, hint: AnnotatedString? = null, field: @Composable () -> Unit) {
  LabelledField(label, hint = hint, optional = true, field = field)
}

@Composable
internal fun ShortTextRow(input: PanelInput, field: CharacterText, label: StringResource) {
  OptionalField(stringResource(label)) {
    GlorianaTextField(
      input.copy.text(field),
      { input.edit(CharacterEdit.SetText(field, it)) },
      Modifier.fillMaxWidth(),
      enabled = input.enabled,
    )
  }
}

@Composable
internal fun LongTextRow(
  input: PanelInput,
  field: CharacterText,
  label: StringResource,
  hint: AnnotatedString? = null,
) {
  val text = stringResource(label)
  OptionalField(text, hint) {
    LongTextField(
      text,
      input.copy.text(field),
      { input.edit(CharacterEdit.SetText(field, it)) },
      enabled = input.enabled,
    )
  }
}

@Composable
private fun GreetingsRow(input: PanelInput, list: GreetingList) {
  GreetingsField(
    list,
    input.copy.greetings(list),
    input.enabled,
    input.editing.viewport,
    onEdit = input::edit,
    onAdd = { input.editing.onAddGreeting(list) },
  )
}
