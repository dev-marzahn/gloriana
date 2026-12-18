package dev.marzahn.gloriana.ui.settings.summary

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.marzahn.gloriana.logic.connection.ConnectionPick
import dev.marzahn.gloriana.logic.summary.SummarySettings
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.DetailPage
import dev.marzahn.gloriana.ui.components.DetailSkeleton
import dev.marzahn.gloriana.ui.components.FieldNote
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
import dev.marzahn.gloriana.ui.components.SettingRow
import dev.marzahn.gloriana.ui.components.SkeletonHeader
import dev.marzahn.gloriana.ui.components.notSavedText
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.GuardUnsavedChanges
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.UnsavedPage
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.back_to_settings
import dev.marzahn.gloriana.ui.resources.discard_summary_settings
import dev.marzahn.gloriana.ui.resources.discard_title
import dev.marzahn.gloriana.ui.resources.field_optional
import dev.marzahn.gloriana.ui.resources.ic_edit_note_20
import dev.marzahn.gloriana.ui.resources.ic_layers
import dev.marzahn.gloriana.ui.resources.ic_notes
import dev.marzahn.gloriana.ui.resources.ic_restart_alt_20
import dev.marzahn.gloriana.ui.resources.not_saved_detail
import dev.marzahn.gloriana.ui.resources.not_saved_storage_detail
import dev.marzahn.gloriana.ui.resources.connection_pick_missing_error
import dev.marzahn.gloriana.ui.resources.summary_connection_picker_title
import dev.marzahn.gloriana.ui.resources.summary_layer_size_hint
import dev.marzahn.gloriana.ui.resources.summary_layer_size_label
import dev.marzahn.gloriana.ui.resources.summary_layers_hint
import dev.marzahn.gloriana.ui.resources.summary_layers_label
import dev.marzahn.gloriana.ui.resources.summary_messages_hint
import dev.marzahn.gloriana.ui.resources.summary_messages_label
import dev.marzahn.gloriana.ui.resources.summary_preview
import dev.marzahn.gloriana.ui.resources.summary_preview_clause_join
import dev.marzahn.gloriana.ui.resources.summary_preview_layer_deeper
import dev.marzahn.gloriana.ui.resources.summary_preview_layer_zero
import dev.marzahn.gloriana.ui.resources.summary_promoted_hint
import dev.marzahn.gloriana.ui.resources.summary_promoted_label
import dev.marzahn.gloriana.ui.resources.summary_promoted_range_error
import dev.marzahn.gloriana.ui.resources.summary_prompt_empty_error
import dev.marzahn.gloriana.ui.resources.summary_prompt_hint
import dev.marzahn.gloriana.ui.resources.summary_prompt_label
import dev.marzahn.gloriana.ui.resources.summary_range_error
import dev.marzahn.gloriana.ui.resources.summary_section_snippets_and_layers
import dev.marzahn.gloriana.ui.resources.summary_section_summarising
import dev.marzahn.gloriana.ui.resources.summary_section_word_for_word
import dev.marzahn.gloriana.ui.resources.summary_settings
import dev.marzahn.gloriana.ui.resources.summary_settings_error
import dev.marzahn.gloriana.ui.resources.summary_settings_error_detail
import dev.marzahn.gloriana.ui.resources.summary_settings_intro
import dev.marzahn.gloriana.ui.resources.summary_settings_not_saved
import dev.marzahn.gloriana.ui.resources.summary_settings_not_saved_storage
import dev.marzahn.gloriana.ui.resources.summary_snippet_messages_hint
import dev.marzahn.gloriana.ui.resources.summary_snippet_messages_label
import dev.marzahn.gloriana.ui.resources.summary_tokens_hint
import dev.marzahn.gloriana.ui.resources.summary_tokens_label
import dev.marzahn.gloriana.ui.resources.summary_tokens_suffix
import dev.marzahn.gloriana.ui.resources.summary_use_defaults
import dev.marzahn.gloriana.ui.settings.ConnectionPickDialog
import dev.marzahn.gloriana.ui.settings.ConnectionPickField
import dev.marzahn.gloriana.ui.text.grouped
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

private const val PROMPT_MIN_LINES = 4
private val NumberFieldWidth = 148.dp

class SummarySettingsActions(
  val onBack: () -> Unit,
  val onRetry: () -> Unit,
  val onEditText: (SummaryField.Text, String) -> Unit,
  val onPickConnection: (ConnectionPick) -> Unit,
  val onUseDefaults: () -> Unit,
  val onSave: () -> Unit,
)

@Composable
fun SummarySettingsScreen(modifier: Modifier = Modifier) {
  val viewModel: SummarySettingsViewModel = koinViewModel()
  val navigator = LocalShellNavigator.current
  val state by viewModel.state.collectAsStateWithLifecycle()
  val focus = remember { SummaryField.focusOrder.associateWith { FocusRequester() } }
  LaunchedEffect(viewModel) { viewModel.focusRequests.collect { focus.getValue(it).requestFocus() } }
  val unsaved = (state as? SummarySettingsState.Shown)?.takeIf { it.unsaved.losesEditsOnLeave }?.let {
    UnsavedPage(
      stringResource(Res.string.discard_title),
      stringResource(Res.string.discard_summary_settings),
      stringResource(Res.string.summary_settings),
      viewModel::discard,
    )
  }
  GuardUnsavedChanges(SummarySettingsRoute, unsaved)
  val actions = SummarySettingsActions(
    onBack = { navigator.pop(Destination.Settings) },
    onRetry = viewModel::retry,
    onEditText = viewModel::editText,
    onPickConnection = viewModel::pickConnection,
    onUseDefaults = viewModel::useDefaults,
    onSave = viewModel::save,
  )
  SummarySettingsContent(state, actions, focus, modifier)
}

@Composable
internal fun SummarySettingsContent(
  state: SummarySettingsState,
  actions: SummarySettingsActions,
  focus: Map<SummaryField, FocusRequester>,
  modifier: Modifier = Modifier,
) {
  DetailPage(PageBack(stringResource(Res.string.back_to_settings), actions.onBack), modifier) {
    PageTitle(
      stringResource(Res.string.summary_settings),
      intro = stringResource(Res.string.summary_settings_intro)
        .takeUnless { state is SummarySettingsState.CouldNotLoad },
    )
    when (state) {
      SummarySettingsState.Loading -> DetailSkeleton(SkeletonHeader.None, buttons = 2)
      SummarySettingsState.CouldNotLoad ->
        RetryNote(stringResource(Res.string.summary_settings_error), Res.string.summary_settings_error_detail) {
          actions.onRetry()
        }
      is SummarySettingsState.Shown -> ShownSummarySettings(state, actions, focus)
    }
  }
}

@Composable
private fun ShownSummarySettings(
  state: SummarySettingsState.Shown,
  actions: SummarySettingsActions,
  focus: Map<SummaryField, FocusRequester>,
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
        stringResource(Res.string.summary_use_defaults),
        actions.onUseDefaults,
        kind = ButtonKind.Secondary,
        icon = Res.drawable.ic_restart_alt_20,
        enabled = state.canUseDefaults,
      )
    }

    state.note?.let { failure -> NoteCard { NoteLine(notSavedText(failure, SummarySettingsNotSaved)) } }

    SummarisingPanel(state, actions, focus) { pickingConnection = true }
    WordForWordPanel(state, actions, focus)
    Column(verticalArrangement = Arrangement.spacedBy(spacing.s8)) {
      SnippetsAndLayersPanel(state, actions, focus)
      if (state.errors.isEmpty()) {
        draft.preview()?.let { preview ->
          FieldNote(AnnotatedString(previewText(preview)), null)
        }
      }
    }
  }

  if (pickingConnection) {
    ConnectionPickDialog(
      title = stringResource(Res.string.summary_connection_picker_title),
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
private fun SummarisingPanel(
  state: SummarySettingsState.Shown,
  actions: SummarySettingsActions,
  focus: Map<SummaryField, FocusRequester>,
  onOpenPicker: () -> Unit,
) {
  val draft = state.unsaved.draft
  val promptError = state.errors[SummaryField.Text.Prompt]?.text()
  Panel(
    Res.drawable.ic_edit_note_20,
    stringResource(Res.string.summary_section_summarising),
    listOf(
      {
        ConnectionPickField(
          selected = draft.connection,
          connections = state.connections,
          errorText = state.errors[SummaryField.Connection]?.text(),
          onOpen = onOpenPicker,
          modifier = Modifier.focusRequester(focus.getValue(SummaryField.Connection)),
        )
      },
      {
        LabelledField(
          stringResource(Res.string.summary_prompt_label),
          hint = AnnotatedString(stringResource(Res.string.summary_prompt_hint)),
          error = promptError,
        ) {
          GlorianaTextField(
            value = draft.prompt,
            onValueChange = { actions.onEditText(SummaryField.Text.Prompt, it) },
            modifier = Modifier.fillMaxWidth().focusRequester(focus.getValue(SummaryField.Text.Prompt)),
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

@Composable
private fun WordForWordPanel(
  state: SummarySettingsState.Shown,
  actions: SummarySettingsActions,
  focus: Map<SummaryField, FocusRequester>,
) {
  val draft = state.unsaved.draft
  Panel(
    Res.drawable.ic_notes,
    stringResource(Res.string.summary_section_word_for_word),
    listOf(
      {
        NumberSettingRow(
          title = stringResource(Res.string.summary_messages_label),
          hint = stringResource(Res.string.summary_messages_hint),
          value = draft.verbatimMessages,
          errorText = state.errors[SummaryField.Text.VerbatimMessages]?.text(),
          onChange = { actions.onEditText(SummaryField.Text.VerbatimMessages, it) },
          modifier = Modifier.focusRequester(focus.getValue(SummaryField.Text.VerbatimMessages)),
        )
      },
      {
        NumberSettingRow(
          title = stringResource(Res.string.field_optional, stringResource(Res.string.summary_tokens_label)),
          hint = stringResource(Res.string.summary_tokens_hint),
          value = draft.verbatimTokens,
          errorText = state.errors[SummaryField.Text.VerbatimTokens]?.text(),
          onChange = { actions.onEditText(SummaryField.Text.VerbatimTokens, it) },
          modifier = Modifier.focusRequester(focus.getValue(SummaryField.Text.VerbatimTokens)),
          suffix = stringResource(Res.string.summary_tokens_suffix),
        )
      },
    ),
  )
}

@Composable
private fun SnippetsAndLayersPanel(
  state: SummarySettingsState.Shown,
  actions: SummarySettingsActions,
  focus: Map<SummaryField, FocusRequester>,
) {
  val draft = state.unsaved.draft
  Panel(
    Res.drawable.ic_layers,
    stringResource(Res.string.summary_section_snippets_and_layers),
    listOf(
      {
        NumberSettingRow(
          title = stringResource(Res.string.summary_snippet_messages_label),
          hint = stringResource(Res.string.summary_snippet_messages_hint),
          value = draft.snippetMessages,
          errorText = state.errors[SummaryField.Text.SnippetMessages]?.text(),
          onChange = { actions.onEditText(SummaryField.Text.SnippetMessages, it) },
          modifier = Modifier.focusRequester(focus.getValue(SummaryField.Text.SnippetMessages)),
        )
      },
      {
        NumberSettingRow(
          title = stringResource(Res.string.summary_layer_size_label),
          hint = stringResource(Res.string.summary_layer_size_hint),
          value = draft.layerSize,
          errorText = state.errors[SummaryField.Text.LayerSize]?.text(),
          onChange = { actions.onEditText(SummaryField.Text.LayerSize, it) },
          modifier = Modifier.focusRequester(focus.getValue(SummaryField.Text.LayerSize)),
        )
      },
      {
        NumberSettingRow(
          title = stringResource(Res.string.summary_promoted_label),
          hint = stringResource(Res.string.summary_promoted_hint),
          value = draft.promoted,
          errorText = state.errors[SummaryField.Text.Promoted]?.text(),
          onChange = { actions.onEditText(SummaryField.Text.Promoted, it) },
          modifier = Modifier.focusRequester(focus.getValue(SummaryField.Text.Promoted)),
        )
      },
      {
        NumberSettingRow(
          title = stringResource(Res.string.summary_layers_label),
          hint = stringResource(Res.string.summary_layers_hint),
          value = draft.layers,
          errorText = state.errors[SummaryField.Text.Layers]?.text(),
          onChange = { actions.onEditText(SummaryField.Text.Layers, it) },
          modifier = Modifier.focusRequester(focus.getValue(SummaryField.Text.Layers)),
        )
      },
    ),
  )
}

@Composable
private fun NumberSettingRow(
  title: String,
  hint: String,
  value: String,
  errorText: String?,
  onChange: (String) -> Unit,
  modifier: Modifier = Modifier,
  suffix: String? = null,
) {
  SettingRow(title, AnnotatedString(hint), errorText) {
    GlorianaTextField(
      value = value,
      onValueChange = onChange,
      modifier = modifier.width(NumberFieldWidth),
      error = errorText,
      suffix = suffix,
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
  }
}

@Composable
private fun SummaryFieldError.text(): String = when (this) {
  SummaryFieldError.BlankPrompt -> stringResource(Res.string.summary_prompt_empty_error)
  SummaryFieldError.ConnectionMissing -> stringResource(Res.string.connection_pick_missing_error)
  is SummaryFieldError.WholeNumberRange -> stringResource(
    Res.string.summary_range_error,
    grouped(min),
    grouped(max),
  )
  is SummaryFieldError.PromotedRange -> stringResource(
    Res.string.summary_promoted_range_error,
    grouped(SummarySettings.MIN_PROMOTED),
    grouped(max),
  )
}

@Composable
private fun previewText(preview: SummaryPreview): String {
  val firstCoverage = preview.layerCoverages.first()
  var clauses = pluralStringResource(
    Res.plurals.summary_preview_layer_zero,
    firstCoverage.toInt(),
    grouped(firstCoverage),
  )
  for (layer in 1 until preview.layerCoverages.size) {
    val next = stringResource(
      Res.string.summary_preview_layer_deeper,
      layer,
      grouped(preview.layerCoverages[layer]),
    )
    clauses = stringResource(Res.string.summary_preview_clause_join, clauses, next)
  }
  return stringResource(
    Res.string.summary_preview,
    grouped(preview.verbatimMessages),
    grouped(preview.maxVerbatimMessages),
    clauses,
  )
}

private val SummarySettingsNotSaved = NotSavedCopy(
  NotSavedLine(Res.string.summary_settings_not_saved_storage, Res.string.not_saved_storage_detail),
  NotSavedLine(Res.string.summary_settings_not_saved, Res.string.not_saved_detail),
)
