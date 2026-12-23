package dev.marzahn.gloriana.ui.connections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.connection.Sampler
import dev.marzahn.gloriana.ui.components.DetailPage
import dev.marzahn.gloriana.ui.components.DetailSkeleton
import dev.marzahn.gloriana.ui.components.FieldNote
import dev.marzahn.gloriana.ui.components.NoteCard
import dev.marzahn.gloriana.ui.components.NoteLine
import dev.marzahn.gloriana.ui.components.NotSavedCopy
import dev.marzahn.gloriana.ui.components.NotSavedLine
import dev.marzahn.gloriana.ui.components.PageBack
import dev.marzahn.gloriana.ui.components.PageTitle
import dev.marzahn.gloriana.ui.components.Panel
import dev.marzahn.gloriana.ui.components.PinnedActions
import dev.marzahn.gloriana.ui.components.RetryNote
import dev.marzahn.gloriana.ui.components.SaveButton
import dev.marzahn.gloriana.ui.components.SkeletonHeader
import dev.marzahn.gloriana.ui.components.joinedInPairs
import dev.marzahn.gloriana.ui.components.notSavedText
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.GuardUnsavedChanges
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.UnsavedPage
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.back_to_settings
import dev.marzahn.gloriana.ui.resources.discard_model_settings
import dev.marzahn.gloriana.ui.resources.discard_title
import dev.marzahn.gloriana.ui.resources.formats_two
import dev.marzahn.gloriana.ui.resources.ic_tune_20
import dev.marzahn.gloriana.ui.resources.model_settings
import dev.marzahn.gloriana.ui.resources.model_settings_error
import dev.marzahn.gloriana.ui.resources.model_settings_error_detail
import dev.marzahn.gloriana.ui.resources.model_settings_footer
import dev.marzahn.gloriana.ui.resources.model_settings_intro
import dev.marzahn.gloriana.ui.resources.model_settings_not_saved
import dev.marzahn.gloriana.ui.resources.model_settings_not_saved_storage
import dev.marzahn.gloriana.ui.resources.not_saved_detail
import dev.marzahn.gloriana.ui.resources.not_saved_storage_detail
import dev.marzahn.gloriana.ui.resources.sampler_sent_with
import dev.marzahn.gloriana.ui.resources.section_samplers
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

private class ModelSettingsActions(
  val onBack: () -> Unit,
  val onRetry: () -> Unit,
  val onEdit: (Sampler, String) -> Unit,
  val onSave: () -> Unit,
)

@Composable
fun ModelSettingsScreen(modifier: Modifier = Modifier) {
  val viewModel: ModelSettingsViewModel = koinViewModel()
  val navigator = LocalShellNavigator.current
  val state by viewModel.state.collectAsStateWithLifecycle()
  val focus = remember { Sampler.entries.associateWith { FocusRequester() } }
  LaunchedEffect(viewModel) { viewModel.focusRequests.collect { focus.getValue(it).requestFocus() } }
  val unsaved = (state as? ModelSettingsState.Shown)?.takeIf { it.unsaved.losesEditsOnLeave }?.let {
    UnsavedPage(
      stringResource(Res.string.discard_title),
      stringResource(Res.string.discard_model_settings),
      stringResource(Res.string.model_settings),
      viewModel::discard,
    )
  }
  GuardUnsavedChanges(ModelSettingsRoute, unsaved)
  val actions = ModelSettingsActions(
    onBack = { navigator.pop(Destination.Settings) },
    onRetry = viewModel::retry,
    onEdit = viewModel::edit,
    onSave = viewModel::save,
  )
  ModelSettingsContent(state, actions, focus, modifier)
}

@Composable
private fun ModelSettingsContent(
  state: ModelSettingsState,
  actions: ModelSettingsActions,
  focus: Map<Sampler, FocusRequester>,
  modifier: Modifier = Modifier,
) {
  val shown = state as? ModelSettingsState.Shown
  DetailPage(
    back = PageBack(stringResource(Res.string.back_to_settings), actions.onBack),
    modifier = modifier,
    header = {
      PageTitle(
        stringResource(Res.string.model_settings),
        intro = stringResource(Res.string.model_settings_intro)
          .takeUnless { state is ModelSettingsState.CouldNotLoad },
      )
    },
    pinnedActions = shown?.let { page ->
      PinnedActions(noticeKey = page.note) {
        SaveButton(page.unsaved.isSaving, page.canSave, actions.onSave)
      }
    },
  ) {
    when (state) {
      ModelSettingsState.Loading -> DetailSkeleton(SkeletonHeader.None, buttons = 1)
      ModelSettingsState.CouldNotLoad ->
        RetryNote(stringResource(Res.string.model_settings_error), Res.string.model_settings_error_detail) {
          actions.onRetry()
        }
      is ModelSettingsState.Shown -> ShownSettings(state, actions, focus)
    }
  }
}

@Composable
private fun ShownSettings(
  state: ModelSettingsState.Shown,
  actions: ModelSettingsActions,
  focus: Map<Sampler, FocusRequester>,
) {
  state.note?.let { failure -> NoteCard { NoteLine(notSavedText(failure, ModelSettingsNotSaved)) } }
  Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8)) {
    Panel(
      Res.drawable.ic_tune_20,
      stringResource(Res.string.section_samplers),
      Sampler.entries.mapNotNull { sampler ->
        val widest = sampler.widestRange() ?: return@mapNotNull null
        {
          SamplerRow(
            sampler = sampler,
            range = widest,
            text = state.unsaved.draft[sampler],
            hint = stringResource(sampler.about(SeedFallback.Random)),
            errorText = state.errors[sampler]?.text(),
            onChange = { actions.onEdit(sampler, it) },
            controlModifier = Modifier.focusRequester(focus.getValue(sampler)),
            note = sentWithNote(sampler),
          )
        }
      },
    )
    FieldNote(AnnotatedString(stringResource(Res.string.model_settings_footer)), null)
  }
}

private val ModelSettingsNotSaved = NotSavedCopy(
  NotSavedLine(Res.string.model_settings_not_saved_storage, Res.string.not_saved_storage_detail),
  NotSavedLine(Res.string.model_settings_not_saved, Res.string.not_saved_detail),
)

@Composable
private fun sentWithNote(sampler: Sampler): String? {
  val formats = ApiFormat.entries.filter { sampler in it.samplerRanges }
  if (formats.size == ApiFormat.entries.size) return null
  return stringResource(
    Res.string.sampler_sent_with,
    joinedInPairs(formats.map { stringResource(it.label) }, Res.string.formats_two),
  )
}
