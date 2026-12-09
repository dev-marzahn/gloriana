package dev.marzahn.gloriana.ui.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.marzahn.gloriana.logic.settings.JavaScriptLevel
import dev.marzahn.gloriana.logic.settings.JavaScriptLevelFailure
import dev.marzahn.gloriana.ui.components.InfoCard
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.NoteCard
import dev.marzahn.gloriana.ui.components.NoteLine
import dev.marzahn.gloriana.ui.components.SingleChoiceSheet
import dev.marzahn.gloriana.ui.components.boldThenPlain
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_code_20
import dev.marzahn.gloriana.ui.resources.ic_shield_20
import dev.marzahn.gloriana.ui.resources.javascript_choice_text
import dev.marzahn.gloriana.ui.resources.javascript_gate_blocked
import dev.marzahn.gloriana.ui.resources.javascript_gate_blocked_android_detail
import dev.marzahn.gloriana.ui.resources.javascript_gate_blocked_detail
import dev.marzahn.gloriana.ui.resources.javascript_in_messages
import dev.marzahn.gloriana.ui.resources.javascript_level_chat
import dev.marzahn.gloriana.ui.resources.javascript_level_chat_line
import dev.marzahn.gloriana.ui.resources.javascript_level_everywhere
import dev.marzahn.gloriana.ui.resources.javascript_level_everywhere_line
import dev.marzahn.gloriana.ui.resources.javascript_level_off
import dev.marzahn.gloriana.ui.resources.javascript_level_off_line
import dev.marzahn.gloriana.ui.resources.javascript_not_changed
import dev.marzahn.gloriana.ui.resources.javascript_not_changed_detail
import dev.marzahn.gloriana.ui.resources.javascript_not_changed_storage
import dev.marzahn.gloriana.ui.resources.javascript_not_changed_storage_detail
import dev.marzahn.gloriana.ui.resources.javascript_row
import dev.marzahn.gloriana.ui.resources.javascript_row_description
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

internal expect val webViewUpdateMayFixSandbox: Boolean

private val JavaScriptLevelChoices = listOf(
  JavaScriptLevel.Off,
  JavaScriptLevel.ChatAfterFirstScript,
  JavaScriptLevel.Everywhere,
)

private val JavaScriptLevelFailure.headline: StringResource
  get() = when (this) {
    JavaScriptLevelFailure.NotChanged -> Res.string.javascript_not_changed
    JavaScriptLevelFailure.NoStorage -> Res.string.javascript_not_changed_storage
  }

private val JavaScriptLevelFailure.detail: StringResource
  get() = when (this) {
    JavaScriptLevelFailure.NotChanged -> Res.string.javascript_not_changed_detail
    JavaScriptLevelFailure.NoStorage -> Res.string.javascript_not_changed_storage_detail
  }

internal val JavaScriptLevel.label: StringResource
  get() = when (this) {
    JavaScriptLevel.Off -> Res.string.javascript_level_off
    JavaScriptLevel.ChatAfterFirstScript -> Res.string.javascript_level_chat
    JavaScriptLevel.Everywhere -> Res.string.javascript_level_everywhere
  }

private val JavaScriptLevel.line: StringResource
  get() = when (this) {
    JavaScriptLevel.Off -> Res.string.javascript_level_off_line
    JavaScriptLevel.ChatAfterFirstScript -> Res.string.javascript_level_chat_line
    JavaScriptLevel.Everywhere -> Res.string.javascript_level_everywhere_line
  }

@Composable
internal fun JavaScriptLevelRow(
  level: JavaScriptLevel,
  density: ListDensity,
  onOpen: () -> Unit,
  modifier: Modifier = Modifier,
) {
  ChoiceSettingRow(
    name = Res.string.javascript_in_messages,
    valueLabel = stringResource(level.label),
    description = Res.string.javascript_row_description,
    explanation = Res.string.javascript_row,
    icon = Res.drawable.ic_code_20,
    density = density,
    onOpen = onOpen,
    modifier = modifier,
  )
}

@Composable
internal fun JavaScriptLevelChoiceSheet(
  current: JavaScriptLevel,
  choice: ChoiceSheetState<JavaScriptLevelFailure>,
  gateBlocked: Boolean,
  onPick: (JavaScriptLevel) -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val type = GlorianaTheme.type.material
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  SingleChoiceSheet(
    title = stringResource(Res.string.javascript_in_messages),
    subtitle = stringResource(Res.string.javascript_choice_text),
    options = JavaScriptLevelChoices,
    current = current,
    labelOf = { stringResource(it.label) },
    lineOf = { stringResource(it.line) },
    onPick = onPick,
    onDismiss = onDismiss,
    modifier = modifier,
    notice = {
      if (gateBlocked) {
        val detail = if (webViewUpdateMayFixSandbox) {
          Res.string.javascript_gate_blocked_android_detail
        } else {
          Res.string.javascript_gate_blocked_detail
        }
        InfoCard(Res.drawable.ic_shield_20, Modifier.padding(bottom = spacing.s16)) {
          Text(
            boldThenPlain(stringResource(Res.string.javascript_gate_blocked), stringResource(detail)),
            style = type.bodyMedium,
            color = colors.textMuted,
          )
        }
      }
      choice.failure?.let { failure ->
        NoteCard(Modifier.padding(bottom = spacing.s16)) {
          NoteLine(boldThenPlain(stringResource(failure.headline), stringResource(failure.detail)))
        }
      }
    },
  )
}
