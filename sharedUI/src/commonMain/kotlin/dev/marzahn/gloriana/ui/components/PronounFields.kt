package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.characters.PronounForm
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.prompt.macros.PronounOwner
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.field_pronouns
import dev.marzahn.gloriana.ui.resources.pronoun_empty
import dev.marzahn.gloriana.ui.resources.pronoun_objective
import dev.marzahn.gloriana.ui.resources.pronoun_objective_example
import dev.marzahn.gloriana.ui.resources.pronoun_objective_spoken
import dev.marzahn.gloriana.ui.resources.pronoun_possessive
import dev.marzahn.gloriana.ui.resources.pronoun_possessive_example
import dev.marzahn.gloriana.ui.resources.pronoun_possessive_pronoun
import dev.marzahn.gloriana.ui.resources.pronoun_possessive_pronoun_example
import dev.marzahn.gloriana.ui.resources.pronoun_possessive_pronoun_spoken
import dev.marzahn.gloriana.ui.resources.pronoun_possessive_spoken
import dev.marzahn.gloriana.ui.resources.pronoun_reflexive
import dev.marzahn.gloriana.ui.resources.pronoun_reflexive_example
import dev.marzahn.gloriana.ui.resources.pronoun_reflexive_spoken
import dev.marzahn.gloriana.ui.resources.pronoun_subjective
import dev.marzahn.gloriana.ui.resources.pronoun_subjective_example
import dev.marzahn.gloriana.ui.resources.pronoun_subjective_spoken
import dev.marzahn.gloriana.ui.resources.pronouns_hint
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.disabledUnless
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private val PairedFieldWidth = 140.dp
private val PairedPlaceholderWidth = 116.dp

private val PronounKeys = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false)

private class PronounLayout(val rows: List<List<PronounForm>>, val columns: Int)

private val Paired = PronounLayout(
  listOf(
    listOf(PronounForm.Subjective, PronounForm.Objective),
    listOf(PronounForm.Possessive, PronounForm.PossessivePronoun),
    listOf(PronounForm.Reflexive),
  ),
  columns = 2,
)

private val Stacked = PronounLayout(PronounForm.entries.map(::listOf), columns = 1)

private class PronounCopy(val label: StringResource, val example: StringResource, val spoken: StringResource)

private val PronounForm.copy: PronounCopy
  get() = with(Res.string) {
    when (this@copy) {
      PronounForm.Subjective -> PronounCopy(pronoun_subjective, pronoun_subjective_example, pronoun_subjective_spoken)
      PronounForm.Objective -> PronounCopy(pronoun_objective, pronoun_objective_example, pronoun_objective_spoken)
      PronounForm.Possessive -> PronounCopy(pronoun_possessive, pronoun_possessive_example, pronoun_possessive_spoken)
      PronounForm.PossessivePronoun ->
        PronounCopy(pronoun_possessive_pronoun, pronoun_possessive_pronoun_example, pronoun_possessive_pronoun_spoken)
      PronounForm.Reflexive -> PronounCopy(pronoun_reflexive, pronoun_reflexive_example, pronoun_reflexive_spoken)
    }
  }

@Composable
private fun PronounOwner.helper(form: PronounForm): AnnotatedString = code(macro(form))

@Composable
fun PronounFields(
  pronouns: Pronouns,
  owner: PronounOwner,
  onForm: (PronounForm, String) -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
) {
  val spacing = GlorianaTheme.spacing
  val label = stringResource(Res.string.field_pronouns)
  LabelledField(label, modifier, optional = true, labelPlace = LabelPlace.Above) {
    BoxWithConstraints {
      val layout = layoutFor(owner, maxWidth)
      Column(verticalArrangement = Arrangement.spacedBy(spacing.s16)) {
        layout.rows.forEach { forms ->
          PronounGroup(forms, owner, layout.columns, enabled) { form, cell ->
            PronounField(pronouns, form, owner, onForm, enabled, cell)
          }
        }
        FieldNote(AnnotatedString(stringResource(Res.string.pronouns_hint)), error = null, enabled = enabled)
      }
    }
  }
}

@Composable
private fun layoutFor(owner: PronounOwner, width: Dp): PronounLayout {
  val gap = GlorianaTheme.spacing.s12
  val helperStyle = GlorianaTheme.type.material.bodySmall
  val placeholderStyle = GlorianaTheme.type.material.bodyLarge
  val examples = PronounForm.entries.map { stringResource(it.copy.example) }
  val measurer = rememberTextMeasurer()
  val density = LocalDensity.current
  val helpers = PronounForm.entries.map { owner.helper(it) }
  val widest = remember(helpers, examples, helperStyle, placeholderStyle, density) {
    WidestCopy(
      helper = helpers.maxOf { measurer.widthOf(it, helperStyle, density) },
      example = examples.maxOf { measurer.widthOf(AnnotatedString(it), placeholderStyle, density) },
    )
  }
  val pairsFit = width >= PairedFieldWidth * 2 + gap &&
    widest.helper <= PairedFieldWidth &&
    widest.example <= PairedPlaceholderWidth
  return if (pairsFit) Paired else Stacked
}

private class WidestCopy(val helper: Dp, val example: Dp)

private fun TextMeasurer.widthOf(text: AnnotatedString, style: TextStyle, density: Density): Dp =
  with(density) { measure(text, style, softWrap = false).size.width.toDp() }

@Composable
private fun PronounGroup(
  forms: List<PronounForm>,
  owner: PronounOwner,
  columns: Int,
  enabled: Boolean,
  field: @Composable (PronounForm, Modifier) -> Unit,
) {
  val hintColor = GlorianaTheme.colors.textSubtle.disabledUnless(enabled)
  val type = GlorianaTheme.type.material
  Column(Modifier.keptInViewWhileTypedIn()) {
    CellRow(forms, columns, Alignment.Bottom) { form, cell ->
      val label = stringResource(form.copy.label)
      Text(label, cell.unheard(AnnotatedString(label)), style = type.labelMedium, color = fieldLabelColor(enabled))
    }
    Spacer(Modifier.height(FieldHintGap))
    CellRow(forms, columns, Alignment.Top, field)
    Spacer(Modifier.height(FieldHintGap))
    CellRow(forms, columns, Alignment.Top) { form, cell ->
      val helper = owner.helper(form)
      Text(helper, cell.unheard(helper), style = type.bodySmall, color = hintColor, maxLines = 1)
    }
  }
}

@Composable
private fun CellRow(
  forms: List<PronounForm>,
  columns: Int,
  alignment: Alignment.Vertical,
  cell: @Composable (PronounForm, Modifier) -> Unit,
) {
  Row(horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s12), verticalAlignment = alignment) {
    forms.forEach { form -> cell(form, Modifier.weight(1f)) }
    repeat(columns - forms.size) { Spacer(Modifier.weight(1f)) }
  }
}

@Composable
private fun UnheardExample(example: String) {
  FieldPlaceholder(example, Modifier.unheard(AnnotatedString(example)))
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
  val value = form.valueIn(pronouns).orEmpty()
  val spoken = stringResource(form.copy.spoken, owner.macroName(form).replace('_', ' '))
  val empty = stringResource(Res.string.pronoun_empty)
  GlorianaTextField(
    rememberFieldText(value, { onForm(form, it) }),
    modifier = modifier.fillMaxWidth().semantics {
      contentDescription = spoken
      if (value.isBlank()) stateDescription = empty
    },
    enabled = enabled,
    placeholderSlot = { UnheardExample(stringResource(form.copy.example)) },
    keyboardOptions = PronounKeys,
  )
}
