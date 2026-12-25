package dev.marzahn.gloriana.ui.personas

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import dev.marzahn.gloriana.logic.prompt.macros.PronounOwner
import dev.marzahn.gloriana.ui.components.Avatar
import dev.marzahn.gloriana.ui.components.AvatarField
import dev.marzahn.gloriana.ui.components.AvatarSize
import dev.marzahn.gloriana.ui.components.GlorianaTextField
import dev.marzahn.gloriana.ui.components.KnownTags
import dev.marzahn.gloriana.ui.components.LabelledField
import dev.marzahn.gloriana.ui.components.Panel
import dev.marzahn.gloriana.ui.components.PronounFields
import dev.marzahn.gloriana.ui.components.TagsField
import dev.marzahn.gloriana.ui.components.textWithCode
import dev.marzahn.gloriana.ui.lorebooks.attach.LorebookAttachments
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.attach_hint_persona
import dev.marzahn.gloriana.ui.resources.field_description
import dev.marzahn.gloriana.ui.resources.field_name
import dev.marzahn.gloriana.ui.resources.field_tags
import dev.marzahn.gloriana.ui.resources.ic_description
import dev.marzahn.gloriana.ui.resources.ic_lock
import dev.marzahn.gloriana.ui.resources.persona_avatar_hint
import dev.marzahn.gloriana.ui.resources.persona_description_hint
import dev.marzahn.gloriana.ui.resources.persona_field_label
import dev.marzahn.gloriana.ui.resources.persona_field_note
import dev.marzahn.gloriana.ui.resources.persona_label_hint
import dev.marzahn.gloriana.ui.resources.persona_name_hint
import dev.marzahn.gloriana.ui.resources.persona_no_name
import dev.marzahn.gloriana.ui.resources.persona_note_hint
import dev.marzahn.gloriana.ui.resources.persona_panel_private
import dev.marzahn.gloriana.ui.resources.persona_panel_sent
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private const val DESCRIPTION_LINES = 3

private const val NAME_PLACEHOLDER = "{{user}}"

@Composable
internal fun PersonaPanels(page: PersonaPageState.Shown, editing: PersonaFieldEditing) {
  Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s24)) {
    SentPanel(page, editing)
    PrivatePanel(page, editing)
  }
}

class PersonaFieldEditing(
  val nameFocus: FocusRequester,
  val onIntent: (PersonaIntent) -> Unit,
  val onChooseAvatar: () -> Unit,
  val knownTags: KnownTags = KnownTags.Loading,
)

@Composable
private fun SentPanel(page: PersonaPageState.Shown, editing: PersonaFieldEditing) {
  val fields = page.fields
  val enabled = !page.session.isSaving
  val onIntent = editing.onIntent
  Panel(
    Res.drawable.ic_description,
    stringResource(Res.string.persona_panel_sent),
    listOf(
      { NameField(fields.name, page.session.nameMissing, enabled, editing) },
      {
        OptionalField(Res.string.field_description, Res.string.persona_description_hint) {
          GlorianaTextField(
            fields.description,
            { onIntent(PersonaIntent.SetDescription(it)) },
            Modifier.fillMaxWidth(),
            enabled = enabled,
            singleLine = false,
            minLines = DESCRIPTION_LINES,
            textStyle = GlorianaTheme.type.reading,
          )
        }
      },
      {
        PronounFields(
          fields.pronouns,
          PronounOwner.Persona,
          { form, text -> onIntent(PersonaIntent.SetPronoun(form, text)) },
          enabled = enabled,
        )
      },
      {
        LorebookAttachments(
          page.attachments,
          stringResource(Res.string.attach_hint_persona),
          enabled,
          onEdit = { onIntent(PersonaIntent.Lorebooks(it)) },
        )
      },
    ),
  )
}

@Composable
private fun PrivatePanel(page: PersonaPageState.Shown, editing: PersonaFieldEditing) {
  val fields = page.fields
  val enabled = !page.session.isSaving
  val shownName = page.shownName
  Panel(
    Res.drawable.ic_lock,
    stringResource(Res.string.persona_panel_private),
    listOf(
      {
        AvatarField(
          hasAvatar = fields.avatar != null,
          hint = stringResource(Res.string.persona_avatar_hint),
          error = page.session.avatarError,
          onChoose = editing.onChooseAvatar,
          onRemove = { editing.onIntent(PersonaIntent.SetAvatar(null)) },
          enabled = enabled,
        ) {
          Avatar(page.route.avatarId, shownName, AvatarSize.Header, avatarPath = page.avatarPath)
        }
      },
      {
        OptionalTextField(Res.string.persona_field_label, Res.string.persona_label_hint, fields.personaLabel, enabled) {
          editing.onIntent(PersonaIntent.SetLabel(it))
        }
      },
      {
        OptionalTextField(
          Res.string.persona_field_note,
          Res.string.persona_note_hint,
          fields.personaNote,
          enabled,
          singleLine = false,
        ) { editing.onIntent(PersonaIntent.SetNote(it)) }
      },
      {
        TagsField(
          label = stringResource(Res.string.field_tags),
          tags = page.copy.tags,
          knownTags = editing.knownTags,
          onChange = { editing.onIntent(PersonaIntent.ChangeTags(it)) },
          enabled = enabled,
        )
      },
    ),
  )
}

@Composable
private fun NameField(name: String, missing: Boolean, enabled: Boolean, editing: PersonaFieldEditing) {
  PersonaNameField(
    stringResource(Res.string.field_name),
    name,
    { editing.onIntent(PersonaIntent.SetName(it)) },
    editing.nameFocus,
    error = if (missing) stringResource(Res.string.persona_no_name) else null,
    enabled = enabled,
  )
}

@Composable
internal fun PersonaNameField(
  label: String,
  name: String,
  onName: (String) -> Unit,
  focus: FocusRequester,
  modifier: Modifier = Modifier,
  error: String? = null,
  enabled: Boolean = true,
  onDone: (() -> Unit)? = null,
  selectAll: Boolean = false,
) {
  val keys = nameKeys(onDone)
  LabelledField(label, modifier, hint = textWithCode(Res.string.persona_name_hint, NAME_PLACEHOLDER), error = error) {
    GlorianaTextField(
      name,
      onName,
      Modifier.fillMaxWidth().focusRequester(focus),
      enabled = enabled,
      error = error,
      keyboardOptions = keys.options,
      keyboardActions = keys.actions,
      selectAll = selectAll,
    )
  }
}

private class NameKeys(val options: KeyboardOptions, val actions: KeyboardActions)

private fun nameKeys(onDone: (() -> Unit)?): NameKeys = if (onDone == null) {
  NameKeys(KeyboardOptions.Default, KeyboardActions.Default)
} else {
  NameKeys(KeyboardOptions(imeAction = ImeAction.Done), KeyboardActions(onDone = { onDone() }))
}

@Composable
private fun OptionalTextField(
  label: StringResource,
  hint: StringResource,
  value: String,
  enabled: Boolean,
  singleLine: Boolean = true,
  onChange: (String) -> Unit,
) {
  OptionalField(label, hint) {
    GlorianaTextField(value, onChange, Modifier.fillMaxWidth(), enabled = enabled, singleLine = singleLine)
  }
}

@Composable
private fun OptionalField(label: StringResource, hint: StringResource, field: @Composable () -> Unit) {
  LabelledField(
    stringResource(label),
    hint = AnnotatedString(stringResource(hint)),
    optional = true,
    field = field,
  )
}
