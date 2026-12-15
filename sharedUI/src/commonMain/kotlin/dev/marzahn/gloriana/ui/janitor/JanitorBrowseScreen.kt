package dev.marzahn.gloriana.ui.janitor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.marzahn.gloriana.logic.janitor.JanitorList
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.Skeleton
import dev.marzahn.gloriana.ui.connections.UnlockPromptSheet
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LocalDetailColumnInset
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.ShellInsets
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_close
import dev.marzahn.gloriana.ui.resources.janitor_cap_list
import dev.marzahn.gloriana.ui.resources.janitor_cap_search
import dev.marzahn.gloriana.ui.resources.janitor_empty_following
import dev.marzahn.gloriana.ui.resources.janitor_empty_list
import dev.marzahn.gloriana.ui.resources.janitor_search_clear
import dev.marzahn.gloriana.ui.resources.janitor_search_empty
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.Navigation
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

private const val INITIAL_SKELETON_ROWS = 2
private const val MORE_SKELETON_ROWS = 1
private const val PAGING_THRESHOLD = 6

@Composable
fun JanitorBrowseScreen(
  modifier: Modifier = Modifier,
  viewModel: JanitorBrowseViewModel = koinViewModel(),
) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  val navigator = LocalShellNavigator.current
  val searchFocus = remember { FocusRequester() }
  val isTopRoute = navigator.stack(Destination.Library).lastOrNull() == JanitorBrowseRoute

  DisposableEffect(viewModel, isTopRoute) {
    viewModel.on(JanitorBrowseIntent.ScreenVisible(isTopRoute))
    onDispose { viewModel.on(JanitorBrowseIntent.ScreenVisible(false)) }
  }

  JanitorBrowseContent(
    state = state,
    browseNotice = state.importState.notice.takeIf { isTopRoute && state.preview == null },
    searchFocus = searchFocus,
    fetchAvatar = viewModel::fetchAvatar,
    onBack = { navigator.pop(Destination.Library) },
    onSignIn = navigator::openJanitorSignIn,
    onIntent = viewModel::on,
    modifier = modifier,
  )

  JanitorBrowseOverlays(
    state = state,
    showPreview = isTopRoute,
    fetchAvatar = viewModel::fetchAvatar,
    onIntent = viewModel::on,
  )
}

@Composable
private fun JanitorBrowseOverlays(
  state: JanitorBrowseState,
  showPreview: Boolean,
  fetchAvatar: suspend (String) -> ByteArray?,
  onIntent: (JanitorBrowseIntent) -> Unit,
) {
  if (showPreview) {
    val navigator = LocalShellNavigator.current
    state.preview?.let { preview ->
      val failed = state.importState.failure?.takeIf { it.card.id == preview.summary.id }?.error
      JanitorPreviewSheet(
        preview = preview,
        signedIn = state.signedIn,
        importingThisCard = state.importState.runningCardId == preview.summary.id,
        anyImportRunning = state.anyImportRunning,
        failure = failed,
        keysUnreadable = state.keysUnreadable,
        notice = state.importState.notice,
        fetchAvatar = fetchAvatar,
        onImport = { onIntent(JanitorBrowseIntent.ImportPreview) },
        onSignIn = navigator::openJanitorSignIn,
        onConsumeNotice = { onIntent(JanitorBrowseIntent.ConsumeNotice(it)) },
        onDismiss = { onIntent(JanitorBrowseIntent.ClosePreview) },
      )
    }
  }
  state.importState.question?.takeIf { it.showing }?.let { pending ->
    JanitorAlreadyInLibrarySheet(
      question = pending.question,
      onAnswer = { onIntent(JanitorBrowseIntent.AnswerDuplicate(it)) },
    )
  }
  state.unlockPrompt?.let { prompt ->
    UnlockPromptSheet(prompt) { onIntent(JanitorBrowseIntent.Passphrase(it)) }
  }
}

@Composable
internal fun JanitorBrowseContent(
  state: JanitorBrowseState,
  browseNotice: JanitorNotice?,
  searchFocus: FocusRequester,
  fetchAvatar: suspend (String) -> ByteArray?,
  onBack: () -> Unit,
  onSignIn: () -> Unit,
  onIntent: (JanitorBrowseIntent) -> Unit,
  modifier: Modifier = Modifier,
) {
  val gridState = rememberLazyGridState()
  val headerState = rememberJanitorPinnedHeaderState()
  val nestedScrollConnection = rememberJanitorNestedScrollConnection(headerState)
  val widthClass = GlorianaTheme.widthClass
  val onWorkbench = widthClass.navigation == Navigation.Workbench
  val searchActions = rememberJanitorSearchActions(state.signedIn, gridState, headerState, searchFocus)

  ResetScrollOnFeedChange(state, gridState, headerState)
  PagingTrigger(gridState, state.feed, state.signedIn) { onIntent(JanitorBrowseIntent.LoadNextPage) }

  val keyModifier = if (onWorkbench && state.signedIn) {
    Modifier.onKeyEvent { event ->
      (event.type == KeyEventType.KeyDown && event.key == Key.Slash).also { if (it) searchActions.focusSearch() }
    }
  } else {
    Modifier
  }
  val insetsModifier = if (onWorkbench) Modifier else Modifier.windowInsetsPadding(ShellInsets.safeArea)
  val columnInset = LocalDetailColumnInset.current
  val contentInset = GlorianaTheme.gutter + columnInset
  BoxWithConstraints(
    modifier.fillMaxSize().background(GlorianaTheme.colors.canvas).then(insetsModifier).then(keyModifier),
  ) {
    val shortWindow = maxHeight < ShortWindowHeight
    val gridWidth = (maxWidth - contentInset * 2).coerceAtLeast(0.dp)
    val columns = janitorGridColumns(widthClass, gridWidth, GlorianaTheme.spacing.s12)
    Column(Modifier.fillMaxSize().nestedScroll(nestedScrollConnection)) {
      JanitorBrowseHeader(
        state = state,
        headerState = headerState,
        search = JanitorHeaderSearch(
          focusRequester = searchFocus,
          collapseWithTitle = shortWindow,
          density = if (onWorkbench) ListDensity.Pane else ListDensity.Screen,
          onExpandAndFocus = searchActions.scrollToTopAndFocusSearch,
        ),
        showBack = !onWorkbench,
        contentInset = contentInset,
        onBack = onBack,
        onSignIn = onSignIn,
        onIntent = onIntent,
      )
      JanitorBrowseGrid(
        state = state,
        gridState = gridState,
        columns = columns,
        contentInset = contentInset,
        fetchAvatar = fetchAvatar,
        onSignIn = onSignIn,
        onIntent = onIntent,
        modifier = Modifier.weight(1f).fillMaxWidth(),
      )
    }
    JanitorNoticeHost(
      notice = browseNotice,
      onConsume = { onIntent(JanitorBrowseIntent.ConsumeNotice(it)) },
      modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = columnInset).fillMaxWidth(),
    )
  }
}

private data class FeedKey(val list: JanitorList, val activeQuery: String?) {
  companion object {
    val Saver: Saver<FeedKey, Any> = listSaver(
      save = { listOf(it.list.name, it.activeQuery) },
      restore = { saved ->
        FeedKey(
          list = saved[0]?.let(JanitorList::valueOf) ?: JanitorList.Trending24h,
          activeQuery = saved[1],
        )
      },
    )
  }
}

@Composable
private fun ResetScrollOnFeedChange(
  state: JanitorBrowseState,
  gridState: LazyGridState,
  headerState: JanitorPinnedHeaderState,
) {
  val currentKey = FeedKey(state.selectedList, state.activeQuery)
  var lastFeedKey by rememberSaveable(stateSaver = FeedKey.Saver) { mutableStateOf(currentKey) }
  LaunchedEffect(currentKey) {
    if (currentKey != lastFeedKey) {
      lastFeedKey = currentKey
      gridState.scrollToItem(0)
      headerState.expand()
    }
  }
}

@Stable
private class JanitorSearchActions(
  val focusSearch: () -> Unit,
  val scrollToTopAndFocusSearch: () -> Unit,
)

@Composable
private fun rememberJanitorSearchActions(
  signedIn: Boolean,
  gridState: LazyGridState,
  headerState: JanitorPinnedHeaderState,
  searchFocus: FocusRequester,
): JanitorSearchActions {
  val scope = rememberCoroutineScope()
  val isSignedIn by rememberUpdatedState(signedIn)
  var pendingSearchFocus by remember { mutableStateOf(false) }
  LaunchedEffect(pendingSearchFocus, headerState.collapsed) {
    if (pendingSearchFocus && !headerState.collapsed) {
      pendingSearchFocus = false
      searchFocus.requestFocus()
    }
  }
  return remember(scope, gridState, headerState, searchFocus) {
    fun requestSearchFocus() {
      val wasCollapsed = headerState.collapsed
      headerState.expand()
      if (isSignedIn) {
        if (wasCollapsed) pendingSearchFocus = true else searchFocus.requestFocus()
      }
    }
    JanitorSearchActions(
      focusSearch = ::requestSearchFocus,
      scrollToTopAndFocusSearch = {
        scope.launch { gridState.scrollToItem(0) }
        requestSearchFocus()
      },
    )
  }
}

@Composable
private fun JanitorBrowseGrid(
  state: JanitorBrowseState,
  gridState: LazyGridState,
  columns: Int,
  contentInset: Dp,
  fetchAvatar: suspend (String) -> ByteArray?,
  onSignIn: () -> Unit,
  onIntent: (JanitorBrowseIntent) -> Unit,
  modifier: Modifier = Modifier,
) {
  val spacing = GlorianaTheme.spacing
  val gutter = GlorianaTheme.gutter
  LazyVerticalGrid(
    columns = GridCells.Fixed(columns),
    state = gridState,
    modifier = modifier,
    contentPadding = PaddingValues(start = contentInset, end = contentInset, bottom = gutter),
    horizontalArrangement = Arrangement.spacedBy(spacing.s12),
    verticalArrangement = Arrangement.spacedBy(spacing.s12),
  ) {
    if (!state.signedIn) {
      fullSpan("signed-out-banner") {
        JanitorSignedOutBanner(
          sessionEnded = state.auth == JanitorAuthStatus.SessionEnded,
          onSignIn = onSignIn,
        )
      }
    }
    browseFeedItems(state, columns, fetchAvatar, onIntent)
  }
}

@Composable
private fun PagingTrigger(
  gridState: LazyGridState,
  feed: JanitorFeedState,
  signedIn: Boolean,
  onLoadMore: () -> Unit,
) {
  val currentLoadMore by rememberUpdatedState(onLoadMore)
  LaunchedEffect(gridState, feed, signedIn) {
    val loaded = feed as? JanitorFeedState.Loaded ?: return@LaunchedEffect
    if (!signedIn || !loaded.hasMore) return@LaunchedEffect
    if (loaded.loadingMore || loaded.moreError != null) return@LaunchedEffect
    snapshotFlow {
      val layout = gridState.layoutInfo
      val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: 0
      layout.totalItemsCount > 0 && lastVisible >= layout.totalItemsCount - PAGING_THRESHOLD
    }
      .distinctUntilChanged()
      .filter { it }
      .collect { currentLoadMore() }
  }
}

private fun LazyGridScope.browseFeedItems(
  state: JanitorBrowseState,
  columns: Int,
  fetchAvatar: suspend (String) -> ByteArray?,
  onIntent: (JanitorBrowseIntent) -> Unit,
) {
  when (val feed = state.feed) {
    JanitorFeedState.Loading -> fullSpan("loading") {
      Skeleton { JanitorSkeletonRows(rows = INITIAL_SKELETON_ROWS, columns = columns) }
    }
    is JanitorFeedState.Failed -> fullSpan("error") {
      JanitorPageErrorNote(feed.error, onRetry = { onIntent(JanitorBrowseIntent.Retry) })
    }
    is JanitorFeedState.Loaded -> loadedFeedItems(state, feed, columns, fetchAvatar, onIntent)
  }
}

private fun LazyGridScope.loadedFeedItems(
  state: JanitorBrowseState,
  feed: JanitorFeedState.Loaded,
  columns: Int,
  fetchAvatar: suspend (String) -> ByteArray?,
  onIntent: (JanitorBrowseIntent) -> Unit,
) {
  if (feed.items.isEmpty()) {
    fullSpan("empty") {
      JanitorEmptyResults(state.selectedList, state.activeQuery) { onIntent(JanitorBrowseIntent.ClearSearch) }
    }
    return
  }
  items(feed.items, key = { it.id }) { result ->
    JanitorResultCard(result, fetchAvatar, onClick = { onIntent(JanitorBrowseIntent.OpenPreview(result)) })
  }
  when {
    feed.loadingMore -> fullSpan("loading-more") {
      JanitorSkeletonRows(rows = MORE_SKELETON_ROWS, columns = columns)
    }
    feed.moreError != null -> fullSpan("more-error") {
      JanitorMoreErrorNote(feed.moreError, onRetry = { onIntent(JanitorBrowseIntent.LoadNextPage) })
    }
    !state.signedIn -> fullSpan("first-page-end") {
      val navigator = LocalShellNavigator.current
      JanitorFirstPageEndBanner(
        listLabel = stringResource(state.selectedList.labelRes),
        onSignIn = navigator::openJanitorSignIn,
      )
    }
    feed.reachedPaginationLimit -> fullSpan("pagination-cap") {
      val capRes = if (state.activeQuery != null) Res.string.janitor_cap_search else Res.string.janitor_cap_list
      Text(
        stringResource(capRes),
        Modifier.fillMaxWidth().padding(vertical = GlorianaTheme.spacing.s12),
        style = GlorianaTheme.type.material.bodyMedium,
        color = GlorianaTheme.colors.textMuted,
        textAlign = TextAlign.Center,
      )
    }
  }
}

@Composable
private fun JanitorEmptyResults(list: JanitorList, activeQuery: String?, onClearSearch: () -> Unit) {
  val spacing = GlorianaTheme.spacing
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  Column(
    Modifier.fillMaxWidth().padding(vertical = spacing.s24),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(spacing.s12),
  ) {
    val text = when {
      activeQuery != null -> stringResource(Res.string.janitor_search_empty, activeQuery)
      list == JanitorList.Following -> stringResource(Res.string.janitor_empty_following)
      else -> stringResource(Res.string.janitor_empty_list)
    }
    Text(text, style = type.bodyMedium, color = colors.textMuted, textAlign = TextAlign.Center)
    if (activeQuery != null) {
      GlorianaButton(
        stringResource(Res.string.janitor_search_clear),
        onClearSearch,
        kind = ButtonKind.Ghost,
        icon = Res.drawable.ic_close,
      )
    }
  }
}

private fun LazyGridScope.fullSpan(key: String, content: @Composable () -> Unit) {
  item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }
}
