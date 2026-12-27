package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.flowWithLifecycle
import dev.marzahn.gloriana.ui.characters.showLibrary
import dev.marzahn.gloriana.ui.components.AvatarSize
import dev.marzahn.gloriana.ui.components.EmptyAction
import dev.marzahn.gloriana.ui.components.EmptyBlock
import dev.marzahn.gloriana.ui.components.FilterChipPicker
import dev.marzahn.gloriana.ui.components.GroupLabel
import dev.marzahn.gloriana.ui.components.LineTone
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.ListRow
import dev.marzahn.gloriana.ui.components.RowLine
import dev.marzahn.gloriana.ui.components.RowSelection
import dev.marzahn.gloriana.ui.components.highlightedMatch
import dev.marzahn.gloriana.ui.components.listMotion
import dev.marzahn.gloriana.ui.components.rangeOf
import dev.marzahn.gloriana.ui.components.rowInset
import dev.marzahn.gloriana.ui.components.textWith
import dev.marzahn.gloriana.ui.lists.KeyHints
import dev.marzahn.gloriana.ui.lists.couldNotLoadNote
import dev.marzahn.gloriana.ui.lists.loadingRows
import dev.marzahn.gloriana.ui.lists.topLevelListPadding
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.OnReselect
import dev.marzahn.gloriana.ui.navigation.SharedItem
import dev.marzahn.gloriana.ui.navigation.TitleControls
import dev.marzahn.gloriana.ui.navigation.TitleCreate
import dev.marzahn.gloriana.ui.navigation.TopLevelContent
import dev.marzahn.gloriana.ui.navigation.TopLevelScreen
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.chat_line_draft
import dev.marzahn.gloriana.ui.resources.chat_line_failed
import dev.marzahn.gloriana.ui.resources.chat_line_no_connection
import dev.marzahn.gloriana.ui.resources.chat_line_no_messages
import dev.marzahn.gloriana.ui.resources.chat_line_unfinished
import dev.marzahn.gloriana.ui.resources.chat_line_writing
import dev.marzahn.gloriana.ui.resources.chat_line_you
import dev.marzahn.gloriana.ui.resources.chats_earlier
import dev.marzahn.gloriana.ui.resources.chats_empty_heading
import dev.marzahn.gloriana.ui.resources.chats_empty_text
import dev.marzahn.gloriana.ui.resources.chats_error
import dev.marzahn.gloriana.ui.resources.chats_error_detail
import dev.marzahn.gloriana.ui.resources.chats_nothing_picked
import dev.marzahn.gloriana.ui.resources.chats_nothing_picked_text
import dev.marzahn.gloriana.ui.resources.chats_pick_character
import dev.marzahn.gloriana.ui.resources.chats_search_summary_prefix
import dev.marzahn.gloriana.ui.resources.chats_search_with_character
import dev.marzahn.gloriana.ui.resources.chats_start_new
import dev.marzahn.gloriana.ui.resources.chats_today
import dev.marzahn.gloriana.ui.resources.create
import dev.marzahn.gloriana.ui.resources.ic_arrow_forward_20
import dev.marzahn.gloriana.ui.resources.ic_error
import dev.marzahn.gloriana.ui.resources.ic_forum
import dev.marzahn.gloriana.ui.resources.ic_hub
import dev.marzahn.gloriana.ui.resources.ic_pending
import dev.marzahn.gloriana.ui.resources.message_image
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.Navigation
import kotlinx.coroutines.flow.Flow
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import kotlin.uuid.Uuid

@Composable
fun ChatsScreen(modifier: Modifier = Modifier) {
  val viewModel: ChatsViewModel = koinViewModel()
  val state by viewModel.state.collectAsStateWithLifecycle()
  val navigator = LocalShellNavigator.current
  val onWorkbench = GlorianaTheme.widthClass.navigation == Navigation.Workbench
  var characterPickerOpen by rememberSaveable { mutableStateOf(false) }

  OnReselect(Destination.Chats, viewModel::resetOnReselect)

  val actions = ChatsActions(
    onPickCharacter = { navigator.showLibrary() },
    onOpen = navigator::pickChat,
    onRetry = viewModel::retry,
    search = ChatSearchActions(
      onSearchChange = viewModel::setSearchText,
      characterPicker = FilterChipPicker(characterPickerOpen) { characterPickerOpen = true },
      onSelectCharacter = viewModel::setFilterCharacter,
      onRetrySearch = viewModel::retrySearch,
    ),
  )
  val selected = navigator.shownChat()?.takeIf { onWorkbench }
  val liveChanges = countWhileShown(viewModel.finishedOrFailed)
  ChatsContent(state, actions, selected, rememberChatTimes(), modifier, liveChanges)
  val loaded = state as? ChatsState.Loaded
  if (characterPickerOpen && loaded != null) {
    ChatCharacterFilterPicker(
      characters = loaded.filterCharacters,
      selectedId = loaded.filterCharacter?.id,
      onSelect = viewModel::setFilterCharacter,
      onDismiss = { characterPickerOpen = false },
    )
  }
}

@Composable
private fun countWhileShown(chatIds: Flow<Uuid>): Map<Uuid, Int> {
  val counts = remember { mutableStateMapOf<Uuid, Int>() }
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  LaunchedEffect(chatIds, lifecycle) {
    chatIds.flowWithLifecycle(lifecycle).collect { counts[it] = (counts[it] ?: 0) + 1 }
  }
  return counts
}

@Composable
internal fun ChatsContent(
  state: ChatsState,
  actions: ChatsActions,
  selected: Uuid?,
  times: ChatTimes,
  modifier: Modifier = Modifier,
  liveChanges: Map<Uuid, Int> = emptyMap(),
) {
  val searchFocus = remember { FocusRequester() }
  val content = if (state is ChatsState.Loaded && state.totalChats == 0) {
    TopLevelContent.Empty(
      EmptyBlock(
        icon = Res.drawable.ic_forum,
        heading = stringResource(Res.string.chats_empty_heading),
        text = stringResource(Res.string.chats_empty_text),
        action = EmptyAction(
          stringResource(Res.string.chats_pick_character),
          Res.drawable.ic_arrow_forward_20,
          actions.onPickCharacter,
          enabled = true,
        ),
      ),
    )
  } else {
    val nothingPicked = EmptyBlock(
      icon = Res.drawable.ic_forum,
      heading = stringResource(Res.string.chats_nothing_picked),
      text = stringResource(Res.string.chats_nothing_picked_text),
    )
    val listState = rememberLazyListState()
    TopLevelContent.Items(
      nothingPicked,
      TitleControls(
        TitleCreate(actions.onPickCharacter, label = Res.string.create, description = Res.string.chats_start_new),
      ),
      keyHints = KeyHints.Browse.takeIf { state is ChatsState.Loaded },
      scroll = listState,
    ) {
      ChatRows(state, actions, selected, times, liveChanges, listState, searchFocus)
    }
  }
  TopLevelScreen(Destination.Chats, content, modifier)
}

@Composable
private fun ChatRows(
  state: ChatsState,
  actions: ChatsActions,
  selected: Uuid?,
  times: ChatTimes,
  liveChanges: Map<Uuid, Int>,
  listState: LazyListState,
  searchFocus: FocusRequester,
) {
  val inPane = GlorianaTheme.widthClass.navigation == Navigation.Workbench
  val density = if (inPane) ListDensity.Pane else ListDensity.Screen
  val listModifier = Modifier.fillMaxSize().onKeyEvent { event ->
    val focusSearch = event.type == KeyEventType.KeyDown && event.key == Key.Slash && state is ChatsState.Loaded
    focusSearch.also { if (it) searchFocus.requestFocus() }
  }
  LazyColumn(
    listModifier,
    state = listState,
    contentPadding = if (inPane) topLevelListPadding(top = GlorianaTheme.spacing.s12) else topLevelListPadding(),
  ) {
    when (state) {
      ChatsState.Loading -> loadingRows()
      ChatsState.CouldNotLoad ->
        couldNotLoadNote(Res.string.chats_error, Res.string.chats_error_detail, density, actions.onRetry)
      is ChatsState.Loaded -> {
        chatSearchRows(state, actions.search, density, searchFocus)
        foundChatRows(state, actions, times, density) {
          ChatListRow(it, it.id == selected, density, times, liveChanges[it.id] ?: 0, actions, state.activeQuery)
        }
      }
    }
  }
}

private fun LazyListScope.foundChatRows(
  state: ChatsState.Loaded,
  actions: ChatsActions,
  times: ChatTimes,
  density: ListDensity,
  row: @Composable LazyItemScope.(ChatRow) -> Unit,
) {
  val noMatchReason = state.noMatchReason
  if (noMatchReason != null) {
    item(key = "chat-no-match") {
      ChatSearchNoMatch(noMatchReason, density, onClearCharacter = actions.search::clearCharacter)
    }
  } else {
    val (today, earlier) = state.rows.partition { times.isToday(it.activeAt) }
    for ((label, rows) in listOf(Res.string.chats_today to today, Res.string.chats_earlier to earlier)) {
      if (rows.isEmpty()) continue
      item(key = label.key, contentType = "group") { GroupLabel(stringResource(label), density.rowInset) }
      items(rows, key = { it.id.toString() }) { row(it) }
    }
  }
}

@Composable
private fun LazyItemScope.ChatListRow(
  row: ChatRow,
  selected: Boolean,
  density: ListDensity,
  times: ChatTimes,
  liveChanges: Int,
  actions: ChatsActions,
  searchQuery: String,
) {
  val avatar = if (density == ListDensity.Pane) AvatarSize.ListPane else AvatarSize.List
  val colors = GlorianaTheme.colors
  val title = if (searchQuery.isNotBlank()) {
    highlightedMatch(row.title, searchQuery, colors.accentText)
  } else {
    AnnotatedString(row.title)
  }
  ListRow(
    name = title,
    line = row.displayLine(searchQuery),
    thirdLine = row.status?.rowLine(),
    onClick = { actions.onOpen(row) },
    avatar = { ChatAvatar(row.picture, avatar.side) },
    modifier = Modifier.listMotion(this),
    selection = if (selected) RowSelection.Selected else RowSelection.Unselected,
    density = density,
    time = times.rowTime(row.activeAt),
    shared = SharedItem.chat(row.id),
    liveChanges = liveChanges,
  )
}

@Composable
private fun ChatRow.displayLine(searchQuery: String): RowLine {
  val query = searchQuery.trim()
  val accent = GlorianaTheme.colors.accentText
  val activeMatch = match
  if (query.isEmpty() || activeMatch == null) return excerpt.rowLine()
  return when (activeMatch) {
    is ChatMatch.Summary -> {
      val highlightedSnippet = highlightedMatch(summaryMatchSnippet(activeMatch.text, query), query, accent)
      RowLine.Styled(textWith(Res.string.chats_search_summary_prefix, highlightedSnippet))
    }
    is ChatMatch.Character -> if (title.rangeOf(query) == null) {
      val highlightedName = highlightedMatch(activeMatch.name, query, accent)
      RowLine.Styled(textWith(Res.string.chats_search_with_character, highlightedName))
    } else {
      excerpt.rowLine()
    }
  }
}

@Composable
private fun ChatRowExcerpt.rowLine(): RowLine = when (this) {
  is ChatRowExcerpt.Said -> {
    val text = parts.read()
    RowLine.Plain(if (byUser) stringResource(Res.string.chat_line_you, text) else text)
  }
  ChatRowExcerpt.NoMessages -> RowLine.Plain(stringResource(Res.string.chat_line_no_messages), LineTone.Subtle)
  is ChatRowExcerpt.Draft -> RowLine.Styled(draftLine(parts.read()))
}

@Composable
private fun draftLine(draft: String): AnnotatedString {
  val colors = GlorianaTheme.colors
  val line = textWith(Res.string.chat_line_draft, AnnotatedString(draft, SpanStyle(color = colors.textMuted)))
  return buildAnnotatedString { withStyle(SpanStyle(color = colors.accentText)) { append(line) } }
}

@Composable
private fun List<ExcerptPart>.read(): String {
  val image = stringResource(Res.string.message_image)
  return joinToString(" ") { part ->
    when (part) {
      is ExcerptPart.Words -> part.text
      ExcerptPart.Image -> image
    }
  }
}

@Composable
private fun ChatRowStatus.rowLine(): RowLine = when (this) {
  ChatRowStatus.Writing -> RowLine.Running(stringResource(Res.string.chat_line_writing))
  ChatRowStatus.Failed ->
    RowLine.Flagged(Res.drawable.ic_error, stringResource(Res.string.chat_line_failed), LineTone.Danger)
  ChatRowStatus.NoConnection ->
    RowLine.Flagged(Res.drawable.ic_hub, stringResource(Res.string.chat_line_no_connection), LineTone.Muted)
  ChatRowStatus.Unfinished ->
    RowLine.Flagged(Res.drawable.ic_pending, stringResource(Res.string.chat_line_unfinished), LineTone.Subtle)
}
