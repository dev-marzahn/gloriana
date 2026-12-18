package dev.marzahn.gloriana.ui.contextlog

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.contextlog.ContextLogSummary
import dev.marzahn.gloriana.logic.contextlog.RequestKind
import dev.marzahn.gloriana.ui.chats.ChatTimes
import dev.marzahn.gloriana.ui.chats.rememberChatTimes
import dev.marzahn.gloriana.ui.components.BackButtonShown
import dev.marzahn.gloriana.ui.components.DetailPage
import dev.marzahn.gloriana.ui.components.EmptyBlock
import dev.marzahn.gloriana.ui.components.EmptyState
import dev.marzahn.gloriana.ui.components.GroupLabel
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.ListRow
import dev.marzahn.gloriana.ui.components.PageBack
import dev.marzahn.gloriana.ui.components.PageTitle
import dev.marzahn.gloriana.ui.components.RetryNote
import dev.marzahn.gloriana.ui.components.RowLine
import dev.marzahn.gloriana.ui.components.RowTile
import dev.marzahn.gloriana.ui.components.Skeleton
import dev.marzahn.gloriana.ui.lists.RowSkeletons
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.back_to_chat
import dev.marzahn.gloriana.ui.resources.chats_earlier
import dev.marzahn.gloriana.ui.resources.chats_error_detail
import dev.marzahn.gloriana.ui.resources.chats_today
import dev.marzahn.gloriana.ui.resources.context_logs
import dev.marzahn.gloriana.ui.resources.context_logs_empty
import dev.marzahn.gloriana.ui.resources.context_logs_empty_text
import dev.marzahn.gloriana.ui.resources.context_logs_error
import dev.marzahn.gloriana.ui.resources.context_logs_lede
import dev.marzahn.gloriana.ui.resources.ic_receipt_long
import dev.marzahn.gloriana.ui.resources.log_answering_character
import dev.marzahn.gloriana.ui.resources.log_answering_you
import dev.marzahn.gloriana.ui.resources.log_continuing
import dev.marzahn.gloriana.ui.resources.log_improving_draft
import dev.marzahn.gloriana.ui.resources.log_summarising
import dev.marzahn.gloriana.ui.resources.log_writing_as
import dev.marzahn.gloriana.ui.resources.log_failed
import dev.marzahn.gloriana.ui.resources.log_mark_after
import dev.marzahn.gloriana.ui.resources.log_failed_spoken
import dev.marzahn.gloriana.ui.resources.log_tokens_and_model
import dev.marzahn.gloriana.ui.state.StoredValue
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun ContextLogsScreen(route: ContextLogsRoute, modifier: Modifier = Modifier) {
  val viewModel: ContextLogsViewModel = koinViewModel()
  val navigator = LocalShellNavigator.current
  LaunchedEffect(viewModel, route) { viewModel.show(route.chatId) }
  val state by viewModel.state.collectAsStateWithLifecycle()
  val actions = ContextLogsActions(
    onBack = { navigator.pop(Destination.Chats) },
    onOpen = { navigator.openContextLog(ContextLogRoute(route.chatId, it, LogOpenedFrom.ContextLogs)) },
    onRetry = viewModel::retry,
  )
  ContextLogsContent(state, actions, rememberChatTimes(), modifier)
}

@Composable
internal fun ContextLogsContent(
  state: StoredValue<List<ContextLogSummary>>,
  actions: ContextLogsActions,
  times: ChatTimes,
  modifier: Modifier = Modifier,
) {
  val back = PageBack(stringResource(Res.string.back_to_chat), actions.onBack, BackButtonShown.OnEveryWidth)
  DetailPage(back, modifier) {
    PageTitle(stringResource(Res.string.context_logs), intro = stringResource(Res.string.context_logs_lede))
    when (state) {
      StoredValue.Loading -> Skeleton { RowSkeletons() }
      StoredValue.CouldNotLoad -> RetryNote(
        stringResource(Res.string.context_logs_error),
        Res.string.chats_error_detail,
        onRetry = actions.onRetry,
      )
      is StoredValue.Found -> if (state.value.isEmpty()) NoLogs() else LogRows(state.value, actions, times)
    }
  }
}

@Composable
private fun NoLogs() {
  val block = EmptyBlock(
    Res.drawable.ic_receipt_long,
    stringResource(Res.string.context_logs_empty),
    stringResource(Res.string.context_logs_empty_text),
  )
  EmptyState(block, Modifier.fillMaxWidth().padding(top = GlorianaTheme.spacing.s24))
}

@Composable
private fun LogRows(logs: List<ContextLogSummary>, actions: ContextLogsActions, times: ChatTimes) {
  val (today, earlier) = logs.partition { times.isToday(it.sentAt) }
  Column {
    LogGroup(Res.string.chats_today, today, actions, times)
    LogGroup(Res.string.chats_earlier, earlier, actions, times)
  }
}

@Composable
private fun LogGroup(
  label: StringResource,
  logs: List<ContextLogSummary>,
  actions: ContextLogsActions,
  times: ChatTimes,
) {
  if (logs.isEmpty()) return
  GroupLabel(stringResource(label), GlorianaTheme.spacing.s8)
  logs.forEach { LogRow(it, times) { actions.onOpen(it.id) } }
}

@Composable
private fun purpose(log: ContextLogSummary): String {
  val latest = log.latestMessage.orEmpty()
  val writesAs = log.writesAs.orEmpty()
  return when (log.kind) {
    RequestKind.Reply, RequestKind.Swipe -> when (log.latestMessageBy) {
      MessageRole.Character -> stringResource(Res.string.log_answering_character, writesAs, latest)
      MessageRole.User, null -> stringResource(Res.string.log_answering_you, latest)
    }
    RequestKind.Continue -> stringResource(Res.string.log_continuing, writesAs, latest)
    RequestKind.Impersonate -> stringResource(Res.string.log_writing_as, writesAs)
    RequestKind.Summarisation -> stringResource(Res.string.log_summarising)
    RequestKind.ImproveWriting -> stringResource(Res.string.log_improving_draft, latest)
  }
}

@Composable
private fun LogRow(log: ContextLogSummary, times: ChatTimes, onOpen: () -> Unit) {
  val colors = GlorianaTheme.colors
  val kind = kindName(log.kind)
  val purpose = purpose(log)
  val time = times.rowTime(log.sentAt)
  val spoken = listOfNotNull(
    kind,
    stringResource(Res.string.log_failed_spoken).takeIf { log.failure != null },
    purpose,
    spokenTokens(log.total),
    log.model,
    time,
  ).joinToString(", ")
  ListRow(
    name = kind,
    line = RowLine.Plain(purpose),
    thirdLine = RowLine.Plain(stringResource(Res.string.log_tokens_and_model, tokens(log.total), log.model)),
    onClick = onOpen,
    avatar = { RowTile(Res.drawable.ic_receipt_long, ListDensity.Screen) },
    modifier = Modifier.clearAndSetSemantics {
      contentDescription = spoken
      role = Role.Button
      onClick {
        onOpen()
        true
      }
    },
    time = time,
    nameMark = log.failure?.let {
      {
        Text(
          stringResource(Res.string.log_mark_after, stringResource(Res.string.log_failed)),
          style = GlorianaTheme.type.material.titleMedium,
          color = colors.dangerText,
        )
      }
    },
  )
}
