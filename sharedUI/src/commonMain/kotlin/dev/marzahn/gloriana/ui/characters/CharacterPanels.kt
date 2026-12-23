package dev.marzahn.gloriana.ui.characters

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.ui.characters.fields.FieldMacros
import dev.marzahn.gloriana.ui.characters.fields.LongTextField
import dev.marzahn.gloriana.ui.components.FieldInView
import dev.marzahn.gloriana.ui.components.GlorianaTextField
import dev.marzahn.gloriana.ui.components.KnownTags
import dev.marzahn.gloriana.ui.components.LabelledField
import dev.marzahn.gloriana.ui.components.Panel
import dev.marzahn.gloriana.ui.components.PanelAudience
import dev.marzahn.gloriana.ui.components.PanelRow
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.character_card_details
import dev.marzahn.gloriana.ui.resources.character_dialogue
import dev.marzahn.gloriana.ui.resources.character_greetings
import dev.marzahn.gloriana.ui.resources.character_identity
import dev.marzahn.gloriana.ui.resources.character_lorebooks
import dev.marzahn.gloriana.ui.resources.character_profile
import dev.marzahn.gloriana.ui.resources.character_prompts
import dev.marzahn.gloriana.ui.resources.ic_add_comment_20
import dev.marzahn.gloriana.ui.resources.ic_contact_page_20
import dev.marzahn.gloriana.ui.resources.ic_description
import dev.marzahn.gloriana.ui.resources.ic_menu_book
import dev.marzahn.gloriana.ui.resources.ic_person
import dev.marzahn.gloriana.ui.resources.ic_tune
import dev.marzahn.gloriana.ui.state.ListChange
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

class CharacterFieldEditing(
  val name: FieldInView,
  val depth: FieldInView,
  val onEdit: (CharacterEdit) -> Unit,
  val onChangeTags: (ListChange<String>) -> Unit,
  val onAddGreeting: (GreetingList) -> Int?,
  val onAvatar: (PickedFile) -> Unit,
  val onRetry: () -> Unit,
  val knownTags: KnownTags = KnownTags.Loading,
)

internal class PanelInput(val page: CharacterPageState.Shown, val editing: CharacterFieldEditing) {
  val copy: CharacterCopy get() = page.copy
  val enabled: Boolean get() = !page.session.isSaving

  fun edit(edit: CharacterEdit) = editing.onEdit(edit)
}

@Composable
fun CharacterPanels(page: CharacterPageState.Shown, editing: CharacterFieldEditing, modifier: Modifier = Modifier) {
  val input = PanelInput(page, editing)
  Column(modifier, verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s18)) {
    CharacterSection(Res.drawable.ic_person, Res.string.character_identity, identityRows(input))
    CharacterSection(Res.drawable.ic_description, Res.string.character_profile, profileRows(input))
    CharacterSection(Res.drawable.ic_add_comment_20, Res.string.character_greetings, greetingRows(input))
    CharacterSection(Res.drawable.ic_add_comment_20, Res.string.character_dialogue, dialogueRows(input))
    CharacterSection(Res.drawable.ic_tune, Res.string.character_prompts, promptRows(input))
    CharacterSection(Res.drawable.ic_menu_book, Res.string.character_lorebooks, lorebookRows(input))
    CharacterSection(
      Res.drawable.ic_contact_page_20,
      Res.string.character_card_details,
      privateRows(input),
      PanelAudience.Private,
    )
  }
}

@Composable
private fun CharacterSection(
  icon: DrawableResource,
  title: StringResource,
  rows: List<PanelRow>,
  audience: PanelAudience = PanelAudience.Model,
) {
  Panel(icon, stringResource(title), rows, audience = audience)
}

@Composable
@NonRestartableComposable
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
  macros: FieldMacros = FieldMacros.Standard,
) {
  val text = stringResource(label)
  OptionalField(text, hint) {
    LongTextField(
      text,
      input.copy.text(field),
      { input.edit(CharacterEdit.SetText(field, it)) },
      enabled = input.enabled,
      macros = macros,
    )
  }
}
