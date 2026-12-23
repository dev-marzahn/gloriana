package dev.marzahn.gloriana.ui.contextlog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.marzahn.gloriana.logic.contextlog.ContextLog
import dev.marzahn.gloriana.ui.chats.ChatTimes
import dev.marzahn.gloriana.ui.chats.rememberChatTimes
import dev.marzahn.gloriana.ui.components.BackButtonShown
import dev.marzahn.gloriana.ui.components.DetailHeader
import dev.marzahn.gloriana.ui.components.DetailPage
import dev.marzahn.gloriana.ui.components.DetailSkeleton
import dev.marzahn.gloriana.ui.components.EmptyAction
import dev.marzahn.gloriana.ui.components.EmptyBlock
import dev.marzahn.gloriana.ui.components.EmptyState
import dev.marzahn.gloriana.ui.components.PageBack
import dev.marzahn.gloriana.ui.components.PageName
import dev.marzahn.gloriana.ui.components.Panel
import dev.marzahn.gloriana.ui.components.RetryNote
import dev.marzahn.gloriana.ui.components.SkeletonHeader
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.chats_error_detail
import dev.marzahn.gloriana.ui.resources.context_log_error
import dev.marzahn.gloriana.ui.resources.context_log_gone
import dev.marzahn.gloriana.ui.resources.context_log_gone_text
import dev.marzahn.gloriana.ui.resources.context_log_see_kept
import dev.marzahn.gloriana.ui.resources.ic_arrow_forward_20
import dev.marzahn.gloriana.ui.resources.ic_history
import dev.marzahn.gloriana.ui.resources.ic_layers
import dev.marzahn.gloriana.ui.resources.ic_receipt_long
import dev.marzahn.gloriana.ui.resources.log_estimate_line
import dev.marzahn.gloriana.ui.resources.log_failed
import dev.marzahn.gloriana.ui.resources.log_meta_item
import dev.marzahn.gloriana.ui.resources.log_sent_on
import dev.marzahn.gloriana.ui.resources.log_this_request
import dev.marzahn.gloriana.ui.resources.log_used
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun ContextLogScreen(route: ContextLogRoute, modifier: Modifier = Modifier) {
  val viewModel: ContextLogViewModel = koinViewModel()
  val navigator = LocalShellNavigator.current
  LaunchedEffect(viewModel, route) { viewModel.show(route) }
  val state by viewModel.state.collectAsStateWithLifecycle()
  val actions = ContextLogActions(
    onBack = { navigator.pop(Destination.Chats) },
    onShowLogs = { navigator.showLogsKept(route) },
    onIntent = viewModel::on,
  )
  ContextLogContent(state, actions, rememberChatTimes(), route.openedFrom, modifier)
}

@Composable
internal fun ContextLogContent(
  state: ContextLogPageState,
  actions: ContextLogActions,
  times: ChatTimes,
  openedFrom: LogOpenedFrom,
  modifier: Modifier = Modifier,
) {
  val back = PageBack(stringResource(openedFrom.backTo), actions.onBack, BackButtonShown.OnEveryWidth)
  DetailPage(back, modifier) {
    when (state) {
      ContextLogPageState.Loading -> DetailSkeleton(SkeletonHeader.Tile, buttons = 0)
      ContextLogPageState.CouldNotLoad ->
        RetryNote(stringResource(Res.string.context_log_error), Res.string.chats_error_detail) {
          actions.onIntent(ContextLogIntent.Retry)
        }
      ContextLogPageState.Gone -> GoneLog(actions.onShowLogs)
      is ContextLogPageState.Shown -> LogParts(state, times, actions.onIntent)
    }
  }
}

@Composable
private fun GoneLog(onShowLogs: () -> Unit) {
  val block = EmptyBlock(
    Res.drawable.ic_history,
    stringResource(Res.string.context_log_gone),
    stringResource(Res.string.context_log_gone_text),
    EmptyAction(
      stringResource(Res.string.context_log_see_kept),
      Res.drawable.ic_arrow_forward_20,
      onShowLogs,
      enabled = true,
    ),
  )
  EmptyState(block, Modifier.fillMaxWidth().padding(top = GlorianaTheme.spacing.s24))
}

@Composable
private fun LogParts(state: ContextLogPageState.Shown, times: ChatTimes, onIntent: (ContextLogIntent) -> Unit) {
  val log = state.page.log
  Header(log, times)
  if (log.summary.kind.usesLibrary) {
    Panel(Res.drawable.ic_layers, stringResource(Res.string.log_used), usedRows(log))
  }
  Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8)) {
    Panel(Res.drawable.ic_receipt_long, stringResource(Res.string.log_this_request), requestRows(state.page))
    if (state.page.hasEstimate) {
      Text(
        stringResource(Res.string.log_estimate_line),
        style = GlorianaTheme.type.material.bodySmall,
        color = GlorianaTheme.colors.textSubtle,
      )
    }
  }
  PromptPart(state, onIntent)
  LorebookPart(log.firedEntries)
  DroppedPart(log)
}

@Composable
private fun Header(log: ContextLog, times: ChatTimes) {
  val summary = log.summary
  val sent = stringResource(Res.string.log_sent_on, times.date(summary.sentAt), times.time(summary.sentAt))
  DetailHeader(
    icon = Res.drawable.ic_receipt_long,
    name = PageName.Named(kindName(summary.kind)),
    meta = {
      val colors = GlorianaTheme.colors
      val items = listOfNotNull(
        MetaItem(sent, colors.textMuted),
        MetaItem(log.host, colors.textMuted),
        MetaItem(summary.model, colors.textMuted),
        summary.failure?.let { MetaItem(stringResource(Res.string.log_failed), colors.dangerText) },
      )
      separated(items.map { it.text }).zip(items).forEach { (text, item) ->
        Text(text, style = GlorianaTheme.type.material.bodyMedium, color = item.color)
      }
    },
  )
}

private class MetaItem(val text: String, val color: Color)

@Composable
private fun separated(items: List<String>): List<String> =
  items.dropLast(1).map { stringResource(Res.string.log_meta_item, it) } + items.takeLast(1)
