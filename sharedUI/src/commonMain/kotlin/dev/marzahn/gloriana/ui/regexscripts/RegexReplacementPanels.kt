package dev.marzahn.gloriana.ui.regexscripts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import dev.marzahn.gloriana.logic.regexscripts.FindRegexProblem
import dev.marzahn.gloriana.logic.regexscripts.RegexPlacement
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript
import dev.marzahn.gloriana.ui.components.GlorianaCheckbox
import dev.marzahn.gloriana.ui.components.GlorianaSwitch
import dev.marzahn.gloriana.ui.components.GlorianaTextField
import dev.marzahn.gloriana.ui.components.LabelledField
import dev.marzahn.gloriana.ui.components.Panel
import dev.marzahn.gloriana.ui.components.Segment
import dev.marzahn.gloriana.ui.components.SegmentWidth
import dev.marzahn.gloriana.ui.components.SegmentedControl
import dev.marzahn.gloriana.ui.components.SettingRow
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.field_name
import dev.marzahn.gloriana.ui.resources.ic_find_replace
import dev.marzahn.gloriana.ui.resources.ic_tune
import dev.marzahn.gloriana.ui.resources.regex_error_bad_find
import dev.marzahn.gloriana.ui.resources.regex_error_find_out_of_memory
import dev.marzahn.gloriana.ui.resources.regex_error_find_syntax
import dev.marzahn.gloriana.ui.resources.regex_error_find_timed_out
import dev.marzahn.gloriana.ui.resources.regex_error_no_find
import dev.marzahn.gloriana.ui.resources.regex_error_no_name
import dev.marzahn.gloriana.ui.resources.regex_field_find
import dev.marzahn.gloriana.ui.resources.regex_field_find_hint
import dev.marzahn.gloriana.ui.resources.regex_field_on
import dev.marzahn.gloriana.ui.resources.regex_field_on_hint
import dev.marzahn.gloriana.ui.resources.regex_field_replace
import dev.marzahn.gloriana.ui.resources.regex_field_replace_hint
import dev.marzahn.gloriana.ui.resources.regex_field_trim
import dev.marzahn.gloriana.ui.resources.regex_field_trim_hint
import dev.marzahn.gloriana.ui.resources.regex_panel_find_and_replace
import dev.marzahn.gloriana.ui.resources.regex_panel_where
import dev.marzahn.gloriana.ui.resources.regex_runs_in
import dev.marzahn.gloriana.ui.resources.regex_runs_in_chat
import dev.marzahn.gloriana.ui.resources.regex_runs_in_summaries
import dev.marzahn.gloriana.ui.resources.regex_runs_on
import dev.marzahn.gloriana.ui.resources.regex_summaries_only_hint
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.disabledUnless
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun FindAndReplacePanel(
  script: RegexScript,
  trimText: String,
  errors: ReplacementErrors,
  enabled: Boolean,
  nameFocus: FocusRequester,
  findFocus: FocusRequester,
  onUpdate: (RegexScript) -> Unit,
  onTrimChange: (String) -> Unit,
) {
  Panel(
    Res.drawable.ic_find_replace,
    stringResource(Res.string.regex_panel_find_and_replace),
    listOf(
      { OnSettingRow(script, enabled, onUpdate) },
      { ReplacementNameRow(script, errors.nameMissing, enabled, nameFocus, onUpdate) },
      { FindFieldRow(script, errors, enabled, findFocus, onUpdate) },
      { ReplaceFieldRow(script, enabled, onUpdate) },
      { TrimFieldRow(trimText, enabled, onTrimChange) },
    ),
  )
}

@Composable
private fun OnSettingRow(script: RegexScript, enabled: Boolean, onUpdate: (RegexScript) -> Unit) {
  SettingRow(
    stringResource(Res.string.regex_field_on),
    AnnotatedString(stringResource(Res.string.regex_field_on_hint)),
    error = null,
  ) {
    GlorianaSwitch(!script.disabled, { on -> onUpdate(script.copy(disabled = !on)) }, enabled = enabled)
  }
}

@Composable
private fun ReplacementNameRow(
  script: RegexScript,
  missing: Boolean,
  enabled: Boolean,
  nameFocus: FocusRequester,
  onUpdate: (RegexScript) -> Unit,
) {
  val error = if (missing) stringResource(Res.string.regex_error_no_name) else null
  LabelledField(stringResource(Res.string.field_name), error = error) {
    GlorianaTextField(
      script.scriptName,
      { onUpdate(script.copy(scriptName = it)) },
      Modifier.fillMaxWidth().focusRequester(nameFocus),
      enabled = enabled,
      error = error,
      keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
    )
  }
}

@Composable
private fun FindFieldRow(
  script: RegexScript,
  errors: ReplacementErrors,
  enabled: Boolean,
  findFocus: FocusRequester,
  onUpdate: (RegexScript) -> Unit,
) {
  val monoStyle = GlorianaTheme.type.material.bodyLarge.copy(fontFamily = FontFamily.Monospace)
  val error = when {
    errors.findMissing -> stringResource(Res.string.regex_error_no_find)
    errors.badFindProblem != null ->
      stringResource(Res.string.regex_error_bad_find, describeFindProblem(errors.badFindProblem))
    else -> null
  }
  LabelledField(
    stringResource(Res.string.regex_field_find),
    hint = AnnotatedString(stringResource(Res.string.regex_field_find_hint)),
    error = error,
  ) {
    GlorianaTextField(
      script.findRegex,
      { onUpdate(script.copy(findRegex = it)) },
      Modifier.fillMaxWidth().focusRequester(findFocus),
      enabled = enabled,
      error = error,
      textStyle = monoStyle,
    )
  }
}

@Composable
private fun describeFindProblem(problem: FindRegexProblem): String = when (problem) {
  is FindRegexProblem.InvalidSyntax -> problem.detail ?: stringResource(Res.string.regex_error_find_syntax)
  FindRegexProblem.TimedOut -> stringResource(Res.string.regex_error_find_timed_out)
  FindRegexProblem.OutOfMemory -> stringResource(Res.string.regex_error_find_out_of_memory)
  is FindRegexProblem.Failed -> problem.detail ?: stringResource(Res.string.regex_error_find_syntax)
}

@Composable
private fun ReplaceFieldRow(script: RegexScript, enabled: Boolean, onUpdate: (RegexScript) -> Unit) {
  val monoStyle = GlorianaTheme.type.material.bodyLarge.copy(fontFamily = FontFamily.Monospace)
  LabelledField(
    stringResource(Res.string.regex_field_replace),
    hint = AnnotatedString(stringResource(Res.string.regex_field_replace_hint)),
  ) {
    GlorianaTextField(
      script.replaceString,
      { onUpdate(script.copy(replaceString = it)) },
      Modifier.fillMaxWidth(),
      enabled = enabled,
      singleLine = false,
      textStyle = monoStyle,
    )
  }
}

@Composable
private fun TrimFieldRow(trimText: String, enabled: Boolean, onTrimChange: (String) -> Unit) {
  val monoStyle = GlorianaTheme.type.material.bodyLarge.copy(fontFamily = FontFamily.Monospace)
  LabelledField(
    stringResource(Res.string.regex_field_trim),
    hint = AnnotatedString(stringResource(Res.string.regex_field_trim_hint)),
  ) {
    GlorianaTextField(
      trimText,
      onTrimChange,
      Modifier.fillMaxWidth(),
      enabled = enabled,
      singleLine = false,
      textStyle = monoStyle,
    )
  }
}

@Composable
internal fun WhereItRunsPanel(
  script: RegexScript,
  enabled: Boolean,
  onUpdate: (RegexScript) -> Unit,
  onOpenTiming: () -> Unit,
) {
  val chatSettingsEnabled = enabled && !script.summarisationOnly
  Panel(
    Res.drawable.ic_tune,
    stringResource(Res.string.regex_panel_where),
    listOf(
      { RunsInRow(script, enabled, onUpdate) },
      { TimingField(timing = script.timing, enabled = chatSettingsEnabled, onClick = onOpenTiming) },
      { RunsOnRow(script, chatSettingsEnabled, onUpdate) },
    ),
  )
}

@Composable
private fun RunsInRow(script: RegexScript, enabled: Boolean, onUpdate: (RegexScript) -> Unit) {
  val segments = listOf(
    Segment(false, stringResource(Res.string.regex_runs_in_chat)),
    Segment(true, stringResource(Res.string.regex_runs_in_summaries)),
  )
  val hint = if (script.summarisationOnly) {
    AnnotatedString(stringResource(Res.string.regex_summaries_only_hint))
  } else {
    null
  }
  LabelledField(stringResource(Res.string.regex_runs_in), hint = hint) {
    SegmentedControl(
      segments = segments,
      selected = script.summarisationOnly,
      onSelect = { summariesOnly -> onUpdate(script.copy(summarisationOnly = summariesOnly)) },
      width = SegmentWidth.Filling,
      enabled = enabled,
    )
  }
}

@Composable
private fun RunsOnRow(script: RegexScript, enabled: Boolean, onUpdate: (RegexScript) -> Unit) {
  LabelledField(stringResource(Res.string.regex_runs_on)) {
    Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6)) {
      RegexPlacementOrder.forEach { placement ->
        PlacementCheckbox(placement, script, enabled, onUpdate)
      }
    }
  }
}

@Composable
private fun PlacementCheckbox(
  placement: RegexPlacement,
  script: RegexScript,
  enabled: Boolean,
  onUpdate: (RegexScript) -> Unit,
) {
  val checked = placement.code in script.placement
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  Row(
    Modifier
      .fillMaxWidth()
      .toggleable(
        value = checked,
        enabled = enabled,
        role = Role.Checkbox,
        onValueChange = { next ->
          val updated = if (next) {
            if (placement.code in script.placement) script.placement else script.placement + placement.code
          } else {
            script.placement.filterNot { it == placement.code }
          }
          onUpdate(script.copy(placement = updated))
        },
      )
      .padding(vertical = GlorianaTheme.spacing.s6),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8),
  ) {
    GlorianaCheckbox(checked = checked, onCheckedChange = null, enabled = enabled)
    Column(Modifier.weight(1f)) {
      Text(stringResource(placement.label), style = type.bodyLarge, color = colors.text.disabledUnless(enabled))
      placement.hint?.let { hintRes ->
        Text(stringResource(hintRes), style = type.bodySmall, color = colors.textSubtle.disabledUnless(enabled))
      }
    }
  }
}
