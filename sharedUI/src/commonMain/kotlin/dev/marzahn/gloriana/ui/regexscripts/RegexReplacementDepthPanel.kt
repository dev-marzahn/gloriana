package dev.marzahn.gloriana.ui.regexscripts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.regexscripts.RegexSubstituteMode
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript
import dev.marzahn.gloriana.ui.components.FieldHintGap
import dev.marzahn.gloriana.ui.components.GlorianaDropdownField
import dev.marzahn.gloriana.ui.components.GlorianaTextField
import dev.marzahn.gloriana.ui.components.LabelPlace
import dev.marzahn.gloriana.ui.components.LabelledField
import dev.marzahn.gloriana.ui.components.Panel
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_layers
import dev.marzahn.gloriana.ui.resources.regex_depth_hint
import dev.marzahn.gloriana.ui.resources.regex_error_depth_order
import dev.marzahn.gloriana.ui.resources.regex_error_depth_whole
import dev.marzahn.gloriana.ui.resources.regex_macros_escaped
import dev.marzahn.gloriana.ui.resources.regex_macros_in_find
import dev.marzahn.gloriana.ui.resources.regex_macros_in_find_hint
import dev.marzahn.gloriana.ui.resources.regex_macros_none
import dev.marzahn.gloriana.ui.resources.regex_macros_raw
import dev.marzahn.gloriana.ui.resources.regex_max_depth
import dev.marzahn.gloriana.ui.resources.regex_min_depth
import dev.marzahn.gloriana.ui.resources.regex_panel_depth_and_macros
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private val DepthSideBySideMinWidth = 320.dp

@Composable
internal fun DepthAndMacrosPanel(
  script: RegexScript,
  minDepthText: String,
  maxDepthText: String,
  errors: ReplacementErrors,
  enabled: Boolean,
  minFocus: FocusRequester,
  maxFocus: FocusRequester,
  onMinChange: (String) -> Unit,
  onMaxChange: (String) -> Unit,
  onSubstituteChange: (RegexSubstituteMode) -> Unit,
) {
  Panel(
    Res.drawable.ic_layers,
    stringResource(Res.string.regex_panel_depth_and_macros),
    listOf(
      { DepthRow(minDepthText, maxDepthText, errors, enabled, minFocus, maxFocus, onMinChange, onMaxChange) },
      { MacrosInFindRow(script, enabled, onSubstituteChange) },
    ),
  )
}

@Composable
private fun DepthRow(
  minDepthText: String,
  maxDepthText: String,
  errors: ReplacementErrors,
  enabled: Boolean,
  minFocus: FocusRequester,
  maxFocus: FocusRequester,
  onMinChange: (String) -> Unit,
  onMaxChange: (String) -> Unit,
) {
  val spacing = GlorianaTheme.spacing
  val minError = if (errors.minDepthInvalid) stringResource(Res.string.regex_error_depth_whole) else null
  val maxError = when {
    errors.maxDepthInvalid -> stringResource(Res.string.regex_error_depth_whole)
    errors.maxUnderMin -> stringResource(Res.string.regex_error_depth_order)
    else -> null
  }
  Column(verticalArrangement = Arrangement.spacedBy(FieldHintGap)) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
      val minField = @Composable { fieldModifier: Modifier ->
        DepthField(Res.string.regex_min_depth, minDepthText, minError, enabled, minFocus, onMinChange, fieldModifier)
      }
      val maxField = @Composable { fieldModifier: Modifier ->
        DepthField(Res.string.regex_max_depth, maxDepthText, maxError, enabled, maxFocus, onMaxChange, fieldModifier)
      }
      if (maxWidth >= DepthSideBySideMinWidth) {
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s12)) {
          minField(Modifier.weight(1f))
          maxField(Modifier.weight(1f))
        }
      } else {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.s12)) {
          minField(Modifier.fillMaxWidth())
          maxField(Modifier.fillMaxWidth())
        }
      }
    }
    Text(
      stringResource(Res.string.regex_depth_hint),
      style = GlorianaTheme.type.material.bodySmall,
      color = GlorianaTheme.colors.textSubtle,
    )
  }
}

@Composable
private fun DepthField(
  label: StringResource,
  value: String,
  error: String?,
  enabled: Boolean,
  focusRequester: FocusRequester,
  onChange: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  LabelledField(stringResource(label), modifier, error = error, labelPlace = LabelPlace.Above) {
    GlorianaTextField(
      value,
      onChange,
      Modifier.fillMaxWidth().focusRequester(focusRequester),
      enabled = enabled,
      error = error,
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
  }
}

@Composable
private fun MacrosInFindRow(
  script: RegexScript,
  enabled: Boolean,
  onSubstituteChange: (RegexSubstituteMode) -> Unit,
) {
  val currentMode = RegexSubstituteMode.fromCode(script.substituteRegex)
  LabelledField(
    stringResource(Res.string.regex_macros_in_find),
    hint = AnnotatedString(stringResource(Res.string.regex_macros_in_find_hint)),
  ) {
    GlorianaDropdownField(
      selected = currentMode,
      options = RegexSubstituteMode.entries,
      label = { mode -> stringResource(mode.label) },
      onSelect = onSubstituteChange,
      placeholder = stringResource(Res.string.regex_macros_none),
      enabled = enabled,
    )
  }
}

private val RegexSubstituteMode.label: StringResource
  get() = when (this) {
    RegexSubstituteMode.None -> Res.string.regex_macros_none
    RegexSubstituteMode.Raw -> Res.string.regex_macros_raw
    RegexSubstituteMode.Escaped -> Res.string.regex_macros_escaped
  }
