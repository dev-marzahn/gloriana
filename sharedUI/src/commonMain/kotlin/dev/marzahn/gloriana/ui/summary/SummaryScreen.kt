package dev.marzahn.gloriana.ui.summary

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.marzahn.gloriana.ui.components.BackButton
import dev.marzahn.gloriana.ui.components.Confirmation
import dev.marzahn.gloriana.ui.components.GlorianaConfirmation
import dev.marzahn.gloriana.ui.components.PageTitle
import dev.marzahn.gloriana.ui.components.PanelFrame
import dev.marzahn.gloriana.ui.components.RetryNote
import dev.marzahn.gloriana.ui.components.listMotion
import dev.marzahn.gloriana.ui.components.pushedPagePadding
import dev.marzahn.gloriana.ui.contextlog.ContextLogRoute
import dev.marzahn.gloriana.ui.contextlog.LogOpenedFrom
import dev.marzahn.gloriana.ui.contextlog.openContextLog
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.GuardUnsavedChanges
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.UnsavedPage
import dev.marzahn.gloriana.ui.navigation.discardConfirmation
import dev.marzahn.gloriana.ui.presets.openPreset
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.back_to_chat
import dev.marzahn.gloriana.ui.resources.cancel
import dev.marzahn.gloriana.ui.resources.summary_discard_message
import dev.marzahn.gloriana.ui.resources.summary_discard_title
import dev.marzahn.gloriana.ui.resources.summary_intro
import dev.marzahn.gloriana.ui.resources.summary_load_error
import dev.marzahn.gloriana.ui.resources.summary_load_error_detail
import dev.marzahn.gloriana.ui.resources.summary_quitting_name
import dev.marzahn.gloriana.ui.resources.summary_regenerate
import dev.marzahn.gloriana.ui.resources.summary_regenerate_confirm_body
import dev.marzahn.gloriana.ui.resources.summary_regenerate_confirm_body_no_range
import dev.marzahn.gloriana.ui.resources.summary_regenerate_confirm_body_single
import dev.marzahn.gloriana.ui.resources.summary_regenerate_confirm_title
import dev.marzahn.gloriana.ui.resources.summary_title
import dev.marzahn.gloriana.ui.settings.summary.openSummarySettingsFromSummary
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun SummaryScreen(route: SummaryRoute, modifier: Modifier = Modifier) {
  val viewModel: SummaryViewModel = koinViewModel()
  val navigator = LocalShellNavigator.current
  LaunchedEffect(viewModel, route) { viewModel.show(route.chatId) }
  val state by viewModel.state.collectAsStateWithLifecycle()

  LaunchedEffect(state) {
    if (state is SummaryUiState.Gone) navigator.closeWithoutAsking(Destination.Chats, route)
  }

  val unsaved = unsavedSnippetPage(state) { viewModel.on(SummaryIntent.DiscardForLeave) }
  GuardUnsavedChanges(route, unsaved)

  val leaving: (() -> Unit) -> Unit = { move ->
    navigator.leaving(Destination.Chats, dropping = listOf(route), leave = move)
  }
  val actions = SummaryActions(
    onBack = { navigator.pop(Destination.Chats) },
    onOpenSettings = { leaving { navigator.openSummarySettingsFromSummary() } },
    onOpenPreset = { presetId -> leaving { navigator.openPreset(presetId) } },
    onOpenLog = { logId ->
      leaving { navigator.openContextLog(ContextLogRoute(route.chatId, logId, LogOpenedFrom.Summary)) }
    },
    onIntent = viewModel::on,
  )
  SummaryContent(state, actions, modifier)
}

@Composable
private fun unsavedSnippetPage(state: SummaryUiState, onDiscard: () -> Unit): UnsavedPage? {
  val edit = (state as? SummaryUiState.Shown)?.page?.edit?.takeIf { it.changed }
  return edit?.let {
    UnsavedPage(
      leavingTitle = stringResource(Res.string.summary_discard_title),
      leavingMessage = stringResource(Res.string.summary_discard_message),
      quittingName = stringResource(Res.string.summary_quitting_name),
      discard = onDiscard,
    )
  }
}

@Composable
internal fun SummaryContent(state: SummaryUiState, actions: SummaryActions, modifier: Modifier = Modifier) {
  val spacing = GlorianaTheme.spacing

  LazyColumn(
    modifier.fillMaxSize().imePadding(),
    contentPadding = pushedPagePadding(showsBack = true),
    verticalArrangement = Arrangement.spacedBy(spacing.s12),
  ) {
    item(key = "header") {
      Column(verticalArrangement = Arrangement.spacedBy(spacing.s8)) {
        BackButton(stringResource(Res.string.back_to_chat), actions.onBack)
        PageTitle(stringResource(Res.string.summary_title), intro = stringResource(Res.string.summary_intro))
      }
    }
    when (state) {
      SummaryUiState.Loading, SummaryUiState.Gone -> item(key = "loading") { SummarySkeleton() }
      SummaryUiState.CouldNotLoad -> item(key = "error") {
        RetryNote(
          stringResource(Res.string.summary_load_error),
          Res.string.summary_load_error_detail,
          onRetry = { actions.onIntent(SummaryIntent.RetryLoad) },
        )
      }
      is SummaryUiState.Shown -> shownSummaryItems(state.page, actions)
    }
  }

  val confirm = (state as? SummaryUiState.Shown)?.page?.confirm ?: return
  SummaryConfirmDialog(confirm, actions.onIntent)
}

private fun LazyListScope.shownSummaryItems(page: SummaryPage, actions: SummaryActions) {
  item(key = "status") { SummaryStatusPanel(page, actions.onOpenSettings) }
  page.chatFailure?.let { failure ->
    item(key = "warning-failure") {
      FailedSnippetWarning(
        failure = failure,
        running = page.running,
        keptLogs = page.keptLogs,
        onTryNow = { actions.onIntent(SummaryIntent.TryNow) },
        onOpenSettings = actions.onOpenSettings,
        onOpenLog = actions.onOpenLog,
      )
    }
  }
  page.presetLeftOut?.let { leftOut ->
    item(key = "warning-preset") { PresetLeftOutWarning(leftOut, actions.onOpenPreset) }
  }
  val goneEdit = page.edit?.takeIf { it.gone }
  if (goneEdit != null) {
    item(key = "gone-edit") {
      PanelFrame {
        val spacing = GlorianaTheme.spacing
        Column(Modifier.fillMaxWidth().padding(horizontal = spacing.s16, vertical = spacing.s14)) {
          SnippetEditor(goneEdit, actions.onIntent)
        }
      }
    }
  }
  if (!page.hasSnippets) {
    item(key = "empty") { SummaryEmptyState(page.countdown, page.snippetMessages) }
  } else {
    page.layers.forEach { layer ->
      item(key = "layer-${layer.layer}") { LayerHeading(layer.layer, layer.snippets.size, Modifier.listMotion(this)) }
      items(layer.snippets, key = { it.id.toString() }) { snippet ->
        SnippetCard(snippet, page, actions, Modifier.listMotion(this))
      }
    }
  }
}

@Composable
private fun SummaryConfirmDialog(confirm: SummaryConfirm, onIntent: (SummaryIntent) -> Unit) {
  when (confirm) {
    is SummaryConfirm.DiscardEdit -> GlorianaConfirmation(
      discardConfirmation(
        stringResource(Res.string.summary_discard_title),
        stringResource(Res.string.summary_discard_message),
      ),
      onConfirm = { onIntent(SummaryIntent.ConfirmDiscard) },
      onDismiss = { onIntent(SummaryIntent.DismissConfirm) },
    )
    is SummaryConfirm.RegenerateEdited -> {
      val range = confirm.range
      val body = when {
        range == null -> stringResource(Res.string.summary_regenerate_confirm_body_no_range)
        range.isSingle -> stringResource(Res.string.summary_regenerate_confirm_body_single, range.first)
        else -> stringResource(Res.string.summary_regenerate_confirm_body, range.first, range.last)
      }
      GlorianaConfirmation(
        Confirmation(
          title = stringResource(Res.string.summary_regenerate_confirm_title),
          lines = listOf(body),
          confirmLabel = stringResource(Res.string.summary_regenerate),
          cancelLabel = stringResource(Res.string.cancel),
        ),
        onConfirm = { onIntent(SummaryIntent.ConfirmRegenerate) },
        onDismiss = { onIntent(SummaryIntent.DismissConfirm) },
      )
    }
  }
}
