package dev.marzahn.gloriana.ui.settings.writing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.marzahn.gloriana.logic.connection.ConnectionPick
import dev.marzahn.gloriana.logic.writing.WritingSettingsProblem
import dev.marzahn.gloriana.ui.components.BackButtonShown
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.DetailPage
import dev.marzahn.gloriana.ui.components.DetailSkeleton
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.GlorianaTextField
import dev.marzahn.gloriana.ui.components.LabelledField
import dev.marzahn.gloriana.ui.components.NotSavedCopy
import dev.marzahn.gloriana.ui.components.NotSavedLine
import dev.marzahn.gloriana.ui.components.NoteCard
import dev.marzahn.gloriana.ui.components.NoteLine
import dev.marzahn.gloriana.ui.components.PageBack
import dev.marzahn.gloriana.ui.components.PageTitle
import dev.marzahn.gloriana.ui.components.Panel
import dev.marzahn.gloriana.ui.components.RetryNote
import dev.marzahn.gloriana.ui.components.SaveButton
import dev.marzahn.gloriana.ui.components.SkeletonHeader
import dev.marzahn.gloriana.ui.components.notSavedText
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.GuardUnsavedChanges
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.UnsavedPage
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.back_to_chat
import dev.marzahn.gloriana.ui.resources.back_to_settings
import dev.marzahn.gloriana.ui.resources.connection_pick_missing_error
import dev.marzahn.gloriana.ui.resources.discard_title
import dev.marzahn.gloriana.ui.resources.discard_writing_settings
import dev.marzahn.gloriana.ui.resources.ic_auto_fix_high_20
import dev.marzahn.gloriana.ui.resources.ic_restart_alt_20
import dev.marzahn.gloriana.ui.resources.not_saved_detail
import dev.marzahn.gloriana.ui.resources.not_saved_storage_detail
import dev.marzahn.gloriana.ui.resources.writing_connection_picker_title
import dev.marzahn.gloriana.ui.resources.writing_prompt_empty_error
import dev.marzahn.gloriana.ui.resources.writing_prompt_hint
import dev.marzahn.gloriana.ui.resources.writing_prompt_label
import dev.marzahn.gloriana.ui.resources.writing_section_improving
import dev.marzahn.gloriana.ui.resources.writing_settings
import dev.marzahn.gloriana.ui.resources.writing_settings_error
import dev.marzahn.gloriana.ui.resources.writing_settings_error_detail
import dev.marzahn.gloriana.ui.resources.writing_settings_intro
import dev.marzahn.gloriana.ui.resources.writing_settings_not_saved
import dev.marzahn.gloriana.ui.resources.writing_settings_not_saved_storage
import dev.marzahn.gloriana.ui.resources.writing_use_defaults
import dev.marzahn.gloriana.ui.settings.ConnectionPickDialog
import dev.marzahn.gloriana.ui.settings.ConnectionPickField
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

private const val PROMPT_MIN_LINES = 4

class WritingSettingsActions(
  val onBack: () -> Unit,
  val onRetry: () -> Unit,
  val onEditPrompt: (String) -> Unit,
  val onPickConnection: (ConnectionPick) -> Unit,
  val onUseDefaults: () -> Unit,
  val onSave: () -> Unit,
)

@Composable
fun WritingSettingsScreen(modifier: Modifier = Modifier) {
  val viewModel: WritingSettingsViewModel = koinViewModel()
  val navigator = LocalShellNavigator.current
  val state by viewModel.state.collectAsStateWithLifecycle()
  val focus = remember { WritingSettingsProblem.entries.associateWith { FocusRequester() } }
  LaunchedEffect(viewModel) { viewModel.focusRequests.collect { focus.getValue(it).requestFocus() } }
  val unsaved = (state as? WritingSettingsState.Shown)?.takeIf { it.unsaved.losesEditsOnLeave }?.let {
    UnsavedPage(
      stringResource(Res.string.discard_title),
      stringResource(Res.string.discard_writing_settings),
      stringResource(Res.string.writing_settings),
      viewModel::discard,
    )
  }
  GuardUnsavedChanges(WritingSettingsRoute, unsaved)
  val fromChat = navigator.current == Destination.Chats
  val actions = WritingSettingsActions(
    onBack = { navigator.pop(if (fromChat) Destination.Chats else Destination.Settings) },
    onRetry = viewModel::retry,
    onEditPrompt = viewModel::editPrompt,
    onPickConnection = viewModel::pickConnection,
    onUseDefaults = viewModel::useDefaults,
    onSave = viewModel::save,
  )
  WritingSettingsContent(state, actions, focus, fromChat, modifier)
}

@Composable
internal fun WritingSettingsContent(
  state: WritingSettingsState,
  actions: WritingSettingsActions,
  focus: Map<WritingSettingsProblem, FocusRequester>,
  fromChat: Boolean,
  modifier: Modifier = Modifier,
) {
  val back = PageBack(
    stringResource(if (fromChat) Res.string.back_to_chat else Res.string.back_to_settings),
    actions.onBack,
    if (fromChat) BackButtonShown.OnEveryWidth else BackButtonShown.BelowTheWorkbench,
  )
  DetailPage(back, modifier) {
    PageTitle(
      stringResource(Res.string.writing_settings),
      intro = stringResource(Res.string.writing_settings_intro)
        .takeUnless { state is WritingSettingsState.CouldNotLoad },
    )
    when (state) {
      WritingSettingsState.Loading -> DetailSkeleton(SkeletonHeader.None, buttons = 2)
      WritingSettingsState.CouldNotLoad ->
        RetryNote(stringResource(Res.string.writing_settings_error), Res.string.writing_settings_error_detail) {
          actions.onRetry()
        }
      is WritingSettingsState.Shown -> ShownWritingSettings(state, actions, focus)
    }
  }
}

@Composable
private fun ShownWritingSettings(
  state: WritingSettingsState.Shown,
  actions: WritingSettingsActions,
  focus: Map<WritingSettingsProblem, FocusRequester>,
) {
  var pickingConnection by rememberSaveable { mutableStateOf(false) }
  val spacing = GlorianaTheme.spacing
  val draft = state.unsaved.draft

  Column(verticalArrangement = Arrangement.spacedBy(spacing.s16)) {
    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(spacing.s8),
      verticalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
      SaveButton(state.unsaved.isSaving, state.canSave, actions.onSave)
      GlorianaButton(
        stringResource(Res.string.writing_use_defaults),
        actions.onUseDefaults,
        kind = ButtonKind.Secondary,
        icon = Res.drawable.ic_restart_alt_20,
        enabled = state.canUseDefaults,
      )
    }

    state.note?.let { failure -> NoteCard { NoteLine(notSavedText(failure, WritingSettingsNotSaved)) } }

    ImprovingPanel(state, actions, focus) { pickingConnection = true }
  }

  if (pickingConnection) {
    ConnectionPickDialog(
      title = stringResource(Res.string.writing_connection_picker_title),
      selected = draft.connection,
      connections = state.connections,
      onPick = { chosen ->
        pickingConnection = false
        actions.onPickConnection(chosen)
      },
      onDismiss = { pickingConnection = false },
    )
  }
}

@Composable
private fun ImprovingPanel(
  state: WritingSettingsState.Shown,
  actions: WritingSettingsActions,
  focus: Map<WritingSettingsProblem, FocusRequester>,
  onOpenPicker: () -> Unit,
) {
  val draft = state.unsaved.draft
  val connectionError = if (WritingSettingsProblem.ConnectionMissing in state.errors) {
    stringResource(Res.string.connection_pick_missing_error)
  } else {
    null
  }
  val promptError = if (WritingSettingsProblem.Prompt in state.errors) {
    stringResource(Res.string.writing_prompt_empty_error)
  } else {
    null
  }
  Panel(
    Res.drawable.ic_auto_fix_high_20,
    stringResource(Res.string.writing_section_improving),
    listOf(
      {
        ConnectionPickField(
          selected = draft.connection,
          connections = state.connections,
          errorText = connectionError,
          onOpen = onOpenPicker,
          modifier = Modifier.focusRequester(focus.getValue(WritingSettingsProblem.ConnectionMissing)),
        )
      },
      {
        LabelledField(
          stringResource(Res.string.writing_prompt_label),
          hint = AnnotatedString(stringResource(Res.string.writing_prompt_hint)),
          error = promptError,
        ) {
          GlorianaTextField(
            value = draft.prompt,
            onValueChange = actions.onEditPrompt,
            modifier = Modifier.fillMaxWidth().focusRequester(focus.getValue(WritingSettingsProblem.Prompt)),
            error = promptError,
            singleLine = false,
            minLines = PROMPT_MIN_LINES,
            textStyle = GlorianaTheme.type.reading,
          )
        }
      },
    ),
  )
}

private val WritingSettingsNotSaved = NotSavedCopy(
  NotSavedLine(Res.string.writing_settings_not_saved_storage, Res.string.not_saved_storage_detail),
  NotSavedLine(Res.string.writing_settings_not_saved, Res.string.not_saved_detail),
)
