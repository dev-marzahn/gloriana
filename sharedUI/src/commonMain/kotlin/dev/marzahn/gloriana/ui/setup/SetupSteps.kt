package dev.marzahn.gloriana.ui.setup

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.components.AppMark
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.DefaultMark
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.GlorianaTextField
import dev.marzahn.gloriana.ui.components.InfoCard
import dev.marzahn.gloriana.ui.components.LabelledField
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.ListRow
import dev.marzahn.gloriana.ui.components.NoteCard
import dev.marzahn.gloriana.ui.components.NoteLine
import dev.marzahn.gloriana.ui.components.PanelFrame
import dev.marzahn.gloriana.ui.components.RowLine
import dev.marzahn.gloriana.ui.components.RowTile
import dev.marzahn.gloriana.ui.components.boldThenPlain
import dev.marzahn.gloriana.ui.components.chevron
import dev.marzahn.gloriana.ui.components.textWithCode
import dev.marzahn.gloriana.ui.connections.NewConnectionStart
import dev.marzahn.gloriana.ui.connections.TemplateRow
import dev.marzahn.gloriana.ui.personas.NameProblem
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_arrow_forward_20
import dev.marzahn.gloriana.ui.resources.ic_check_circle_filled_20
import dev.marzahn.gloriana.ui.resources.ic_hub_20
import dev.marzahn.gloriana.ui.resources.ic_info_20
import dev.marzahn.gloriana.ui.resources.joined_by_dot
import dev.marzahn.gloriana.ui.resources.persona_name_hint
import dev.marzahn.gloriana.ui.resources.saving
import dev.marzahn.gloriana.ui.resources.setup_begin
import dev.marzahn.gloriana.ui.resources.setup_bring_character
import dev.marzahn.gloriana.ui.resources.setup_bring_character_line
import dev.marzahn.gloriana.ui.resources.setup_connect_model
import dev.marzahn.gloriana.ui.resources.setup_connect_model_line
import dev.marzahn.gloriana.ui.resources.setup_connection_done
import dev.marzahn.gloriana.ui.resources.setup_connection_more
import dev.marzahn.gloriana.ui.resources.setup_connection_text
import dev.marzahn.gloriana.ui.resources.setup_continue
import dev.marzahn.gloriana.ui.resources.setup_name_empty
import dev.marzahn.gloriana.ui.resources.setup_name_not_saved
import dev.marzahn.gloriana.ui.resources.setup_name_not_saved_detail
import dev.marzahn.gloriana.ui.resources.setup_name_not_saved_storage
import dev.marzahn.gloriana.ui.resources.setup_name_not_saved_storage_detail
import dev.marzahn.gloriana.ui.resources.setup_next
import dev.marzahn.gloriana.ui.resources.setup_resumed
import dev.marzahn.gloriana.ui.resources.setup_start_chat
import dev.marzahn.gloriana.ui.resources.setup_start_chat_line
import dev.marzahn.gloriana.ui.resources.setup_welcome_text
import dev.marzahn.gloriana.ui.resources.setup_welcome_title
import dev.marzahn.gloriana.ui.resources.setup_you_info
import dev.marzahn.gloriana.ui.resources.setup_you_text
import dev.marzahn.gloriana.ui.resources.setup_you_title
import dev.marzahn.gloriana.ui.resources.setup_your_name
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private val WelcomeMarkSize = 56.dp
private val NumberSize = 28.dp
private const val NAME_PLACEHOLDER = "{{user}}"

private class WelcomeRow(val title: StringResource, val line: StringResource, val done: Boolean)

@Composable
internal fun DoneLine(text: String) {
  val colors = GlorianaTheme.colors
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8),
  ) {
    Icon(painterResource(Res.drawable.ic_check_circle_filled_20), null, tint = colors.textMuted)
    Text(text, style = GlorianaTheme.type.material.bodyMedium, color = colors.textMuted)
  }
}

@Composable
internal fun MutedLine(text: String) {
  Text(text, style = GlorianaTheme.type.material.bodyMedium, color = GlorianaTheme.colors.textMuted)
}

@Composable
internal fun WelcomeStep(state: SetupState.Shown, onIntent: (SetupIntent) -> Unit, actions: SetupFrameActions) {
  val library = state.library
  val rows = listOf(
    WelcomeRow(Res.string.setup_connect_model, Res.string.setup_connect_model_line, library.connection != null),
    WelcomeRow(
      Res.string.setup_bring_character,
      Res.string.setup_bring_character_line,
      library.characters.isNotEmpty(),
    ),
    WelcomeRow(Res.string.setup_start_chat, Res.string.setup_start_chat_line, done = false),
  )
  val primary = nextButton(
    { onIntent(SetupIntent.Start) },
    if (state.resumed) Res.string.setup_continue else Res.string.setup_begin,
  )
  SetupFrame(SetupStep.Welcome, actions, primary) {
    AppMark(size = WelcomeMarkSize)
    SetupHeading(stringResource(Res.string.setup_welcome_title), stringResource(Res.string.setup_welcome_text))
    rows.forEachIndexed { index, row -> WelcomeRowView(index + 1, row) }
    if (state.resumed) MutedLine(stringResource(Res.string.setup_resumed))
  }
}

@Composable
private fun WelcomeRowView(number: Int, row: WelcomeRow) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s12),
  ) {
    Box(Modifier.size(NumberSize), contentAlignment = Alignment.Center) {
      if (row.done) {
        Icon(
          painterResource(Res.drawable.ic_check_circle_filled_20),
          null,
          Modifier.size(NumberSize),
          tint = colors.textMuted,
        )
      } else {
        Box(
          Modifier.size(NumberSize).border(1.dp, colors.borderStrong, GlorianaTheme.shapes.pill),
          contentAlignment = Alignment.Center,
        ) {
          Text(number.toString(), style = type.labelLarge, color = colors.textMuted)
        }
      }
    }
    Column {
      Text(stringResource(row.title), style = type.titleMedium, color = colors.text)
      Text(stringResource(row.line), style = type.bodyMedium, color = colors.textMuted)
    }
  }
}

@Composable
internal fun ConnectionStep(
  state: SetupState.Shown,
  onIntent: (SetupIntent) -> Unit,
  onPick: (NewConnectionStart) -> Unit,
  actions: SetupFrameActions,
) {
  val connection = state.library.connection
  val primary = connection?.let { nextButton({ onIntent(SetupIntent.Next) }) }
  SetupFrame(SetupStep.Connection, actions, primary) {
    SetupHeading(stringResource(Res.string.setup_connect_model), stringResource(Res.string.setup_connection_text))
    if (connection == null) {
      PanelFrame {
        NewConnectionStart.choices.forEach { start ->
          TemplateRow(start, { onPick(start) }, ListDensity.Screen.chevron())
        }
      }
    } else {
      DoneLine(stringResource(Res.string.setup_connection_done))
      PanelFrame {
        ListRow(
          name = connection.name,
          line = RowLine.Plain(stringResource(Res.string.joined_by_dot, connection.model, connection.host)),
          onClick = null,
          avatar = { RowTile(Res.drawable.ic_hub_20, ListDensity.Screen) },
          nameMark = { DefaultMark(isDefault = true) },
        )
      }
      MutedLine(stringResource(Res.string.setup_connection_more))
    }
  }
}

@Composable
internal fun YouStep(state: SetupState.Shown, onIntent: (SetupIntent) -> Unit, actions: SetupFrameActions) {
  val entry = state.name
  val submit = { onIntent(SetupIntent.SaveName) }
  val primary = nextButton(submit, if (entry.saving) Res.string.saving else Res.string.setup_next, !entry.saving)
  val focus = remember { FocusRequester() }
  LaunchedEffect(focus) { focus.requestFocus() }
  SetupFrame(SetupStep.You, actions, primary) {
    SetupHeading(stringResource(Res.string.setup_you_title), stringResource(Res.string.setup_you_text))
    NotSavedNote(entry.problem)
    val error = stringResource(Res.string.setup_name_empty).takeIf { entry.problem == NameProblem.Empty }
    LabelledField(
      stringResource(Res.string.setup_your_name),
      hint = textWithCode(Res.string.persona_name_hint, NAME_PLACEHOLDER),
      error = error,
    ) {
      GlorianaTextField(
        state.shownName,
        { onIntent(SetupIntent.TypeName(it)) },
        Modifier.fillMaxWidth().focusRequester(focus),
        enabled = !entry.saving,
        error = error,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { submit() }),
      )
    }
    InfoCard(Res.drawable.ic_info_20) { MutedLine(stringResource(Res.string.setup_you_info)) }
  }
}

@Composable
private fun NotSavedNote(problem: NameProblem?) {
  val (bold, plain) = when (problem) {
    NameProblem.StorageFull -> Res.string.setup_name_not_saved_storage to Res.string.setup_name_not_saved_storage_detail
    NameProblem.NotSaved -> Res.string.setup_name_not_saved to Res.string.setup_name_not_saved_detail
    NameProblem.Empty, null -> return
  }
  NoteCard { NoteLine(boldThenPlain(stringResource(bold), stringResource(plain))) }
}
