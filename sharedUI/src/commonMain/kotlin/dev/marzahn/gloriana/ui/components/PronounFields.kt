package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.characters.PronounForm
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.prompt.macros.PronounOwner
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.field_pronouns
import dev.marzahn.gloriana.ui.resources.optional
import dev.marzahn.gloriana.ui.resources.pronoun_objective
import dev.marzahn.gloriana.ui.resources.pronoun_objective_placeholder
import dev.marzahn.gloriana.ui.resources.pronoun_objective_spoken
import dev.marzahn.gloriana.ui.resources.pronoun_possessive
import dev.marzahn.gloriana.ui.resources.pronoun_possessive_placeholder
import dev.marzahn.gloriana.ui.resources.pronoun_possessive_pronoun
import dev.marzahn.gloriana.ui.resources.pronoun_possessive_pronoun_placeholder
import dev.marzahn.gloriana.ui.resources.pronoun_possessive_pronoun_spoken
import dev.marzahn.gloriana.ui.resources.pronoun_possessive_spoken
import dev.marzahn.gloriana.ui.resources.pronoun_reflexive
import dev.marzahn.gloriana.ui.resources.pronoun_reflexive_placeholder
import dev.marzahn.gloriana.ui.resources.pronoun_reflexive_spoken
import dev.marzahn.gloriana.ui.resources.pronoun_subjective
import dev.marzahn.gloriana.ui.resources.pronoun_subjective_placeholder
import dev.marzahn.gloriana.ui.resources.pronoun_subjective_spoken
import dev.marzahn.gloriana.ui.resources.pronouns_hint
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private val SideBySideFieldWidth = 140.dp

private val PronounKeys = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false)

private val PronounRows = listOf(
  listOf(PronounForm.Subjective, PronounForm.Objective),
  listOf(PronounForm.Possessive, PronounForm.PossessivePronoun),
  listOf(PronounForm.Reflexive),
)

private class PronounCopy(val label: StringResource, val spoken: StringResource, val placeholder: StringResource)

private val PronounForm.copy: PronounCopy
  get() = when (this) {
    PronounForm.Subjective -> PronounCopy(
      Res.string.pronoun_subjective,
      Res.string.pronoun_subjective_spoken,
      Res.string.pronoun_subjective_placeholder,
    )
    PronounForm.Objective -> PronounCopy(
      Res.string.pronoun_objective,
      Res.string.pronoun_objective_spoken,
      Res.string.pronoun_objective_placeholder,
    )
    PronounForm.Possessive -> PronounCopy(
      Res.string.pronoun_possessive,
      Res.string.pronoun_possessive_spoken,
      Res.string.pronoun_possessive_placeholder,
    )
    PronounForm.PossessivePronoun -> PronounCopy(
      Res.string.pronoun_possessive_pronoun,
      Res.string.pronoun_possessive_pronoun_spoken,
      Res.string.pronoun_possessive_pronoun_placeholder,
    )
    PronounForm.Reflexive -> PronounCopy(
      Res.string.pronoun_reflexive,
      Res.string.pronoun_reflexive_spoken,
      Res.string.pronoun_reflexive_placeholder,
    )
  }

@Composable
fun PronounFields(
  pronouns: Pronouns,
  owner: PronounOwner,
  onForm: (PronounForm, String) -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
) {
  LabelledField(
    stringResource(Res.string.field_pronouns),
    modifier,
    hint = textWithCode(Res.string.pronouns_hint, owner.macro(PronounForm.Subjective)),
    labelEnd = stringResource(Res.string.optional),
  ) {
    BoxWithConstraints {
      val gap = GlorianaTheme.spacing.s12
      val sideBySide = maxWidth >= SideBySideFieldWidth * 2 + gap
      val rows = if (sideBySide) PronounRows else PronounForm.entries.map(::listOf)
      Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        rows.forEach { forms ->
          Row(horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.Bottom) {
            forms.forEach { form ->
              PronounField(pronouns, form, owner, onForm, enabled, Modifier.weight(1f))
            }
            if (sideBySide && forms.size == 1) Spacer(Modifier.weight(1f))
          }
        }
      }
    }
  }
}

@Composable
private fun PronounField(
  pronouns: Pronouns,
  form: PronounForm,
  owner: PronounOwner,
  onForm: (PronounForm, String) -> Unit,
  enabled: Boolean,
  modifier: Modifier = Modifier,
) {
  val copy = form.copy
  val spoken = stringResource(copy.spoken)
  Column(modifier, verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6)) {
    Text(
      stringResource(copy.label, owner.macro(form)),
      Modifier.clearAndSetSemantics {},
      style = GlorianaTheme.type.material.labelMedium,
      color = GlorianaTheme.colors.textSubtle,
    )
    GlorianaTextField(
      form.valueIn(pronouns).orEmpty(),
      { onForm(form, it) },
      Modifier.fillMaxWidth().semantics { contentDescription = spoken },
      enabled = enabled,
      placeholder = stringResource(copy.placeholder),
      keyboardOptions = PronounKeys,
    )
  }
}
