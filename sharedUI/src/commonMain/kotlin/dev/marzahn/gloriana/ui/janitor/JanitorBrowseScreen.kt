package dev.marzahn.gloriana.ui.janitor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.marzahn.gloriana.logic.janitor.JanitorList
import dev.marzahn.gloriana.logic.janitor.JanitorResult
import dev.marzahn.gloriana.ui.components.BackButton
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.GlorianaMoreMenu
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.MenuItem
import dev.marzahn.gloriana.ui.components.SearchField
import dev.marzahn.gloriana.ui.components.Segment
import dev.marzahn.gloriana.ui.components.SegmentWidth
import dev.marzahn.gloriana.ui.components.SegmentedControl
import dev.marzahn.gloriana.ui.components.Skeleton
import dev.marzahn.gloriana.ui.connections.UnlockPromptSheet
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.ShellInsets
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.all_characters
import dev.marzahn.gloriana.ui.resources.ic_close
import dev.marzahn.gloriana.ui.resources.ic_login_20
import dev.marzahn.gloriana.ui.resources.ic_logout_20
import dev.marzahn.gloriana.ui.resources.janitor_cap_list
import dev.marzahn.gloriana.ui.resources.janitor_cap_search
import dev.marzahn.gloriana.ui.resources.janitor_empty_following
import dev.marzahn.gloriana.ui.resources.janitor_empty_list
import dev.marzahn.gloriana.ui.resources.janitor_list_explore_all
import dev.marzahn.gloriana.ui.resources.janitor_list_following
import dev.marzahn.gloriana.ui.resources.janitor_list_popular
import dev.marzahn.gloriana.ui.resources.janitor_list_trending_24h
import dev.marzahn.gloriana.ui.resources.janitor_list_trending_week
import dev.marzahn.gloriana.ui.resources.janitor_more
import dev.marzahn.gloriana.ui.resources.janitor_search_clear
import dev.marzahn.gloriana.ui.resources.janitor_search_empty
import dev.marzahn.gloriana.ui.resources.janitor_search_header
import dev.marzahn.gloriana.ui.resources.janitor_search_no_results_announced
import dev.marzahn.gloriana.ui.resources.janitor_search_placeholder
import dev.marzahn.gloriana.ui.resources.janitor_search_results_announced
import dev.marzahn.gloriana.ui.resources.janitor_search_signed_out
import dev.marzahn.gloriana.ui.resources.janitor_sign_in
import dev.marzahn.gloriana.ui.resources.janitor_sign_out
import dev.marzahn.gloriana.ui.resources.janitor_signed_in
import dev.marzahn.gloriana.ui.resources.janitor_signed_out
import dev.marzahn.gloriana.ui.resources.janitor_title
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.Navigation
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

private val ResultMinColumnWidth = 320.dp
private val SubtleGap = 2.dp
private const val INITIAL_SKELETON_COUNT = 6
private const val MORE_SKELETON_COUNT = 2
private const val PAGING_THRESHOLD = 5

@Composable
fun JanitorBrowseScreen(
  modifier: Modifier = Modifier,
  viewModel: JanitorBrowseViewModel = koinViewModel(),
) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  val navigator = LocalShellNavigator.current
  val searchFocus = remember { FocusRequester() }
  val onWorkbench = GlorianaTheme.widthClass.navigation == Navigation.Workbench
  val isTopRoute = navigator.stack(Destination.Library).lastOrNull() == JanitorBrowseRoute

  DisposableEffect(viewModel, isTopRoute) {
    viewModel.on(JanitorBrowseIntent.ScreenVisible(isTopRoute))
    onDispose { viewModel.on(JanitorBrowseIntent.ScreenVisible(false)) }
  }

  val keyModifier = if (onWorkbench && state.signedIn) {
    Modifier.onKeyEvent { event ->
      (event.type == KeyEventType.KeyDown && event.key == Key.Slash).also {
        if (it) searchFocus.requestFocus()
      }
    }
  } else {
    Modifier
  }

  JanitorBrowseContent(
    state = state,
    browseNotice = state.importState.notice.takeIf { isTopRoute && state.preview == null },
    searchFocus = searchFocus,
    fetchAvatar = viewModel::fetchAvatar,
    onBack = { navigator.pop(Destination.Library) },
    onIntent = viewModel::on,
    modifier = modifier.then(keyModifier),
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
  onIntent: (JanitorBrowseIntent) -> Unit,
  modifier: Modifier = Modifier,
) {
  val gridState = rememberLazyGridState()
  val spacing = GlorianaTheme.spacing
  val gutter = GlorianaTheme.gutter
  val onWorkbench = GlorianaTheme.widthClass.navigation == Navigation.Workbench

  LaunchedEffect(state.selectedList, state.activeQuery) {
    gridState.scrollToItem(0)
  }
  PagingTrigger(gridState, state.feed, state.signedIn) { onIntent(JanitorBrowseIntent.LoadNextPage) }

  val insetsModifier = if (onWorkbench) Modifier else Modifier.windowInsetsPadding(ShellInsets.safeArea)
  Box(modifier.fillMaxSize().background(GlorianaTheme.colors.canvas).then(insetsModifier)) {
    LazyVerticalGrid(
      columns = GridCells.Adaptive(ResultMinColumnWidth),
      state = gridState,
      modifier = Modifier.fillMaxSize(),
      contentPadding = PaddingValues(gutter),
      horizontalArrangement = Arrangement.spacedBy(spacing.s12),
      verticalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
      browseHeaderItems(state, onWorkbench, searchFocus, onBack, onIntent)
      browseFeedItems(state, onWorkbench, fetchAvatar, onIntent)
    }
    JanitorNoticeHost(
      notice = browseNotice,
      onConsume = { onIntent(JanitorBrowseIntent.ConsumeNotice(it)) },
      modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
    )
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

private fun LazyGridScope.browseHeaderItems(
  state: JanitorBrowseState,
  onWorkbench: Boolean,
  searchFocus: FocusRequester,
  onBack: () -> Unit,
  onIntent: (JanitorBrowseIntent) -> Unit,
) {
  fullSpan("header") {
    val navigator = LocalShellNavigator.current
    JanitorHeader(
      signedIn = state.signedIn,
      showBack = !onWorkbench,
      onBack = onBack,
      onSignIn = navigator::openJanitorSignIn,
      onSignOut = { onIntent(JanitorBrowseIntent.SignOut) },
    )
  }
  fullSpan("search") {
    val placeholder = stringResource(
      if (state.signedIn) Res.string.janitor_search_placeholder else Res.string.janitor_search_signed_out,
    )
    SearchField(
      query = state.queryInput,
      onQueryChange = { next ->
        onIntent(JanitorBrowseIntent.QueryChanged(next))
        if (next.isEmpty() && state.activeQuery != null) onIntent(JanitorBrowseIntent.ClearSearch)
      },
      placeholder = placeholder,
      modifier = Modifier.fillMaxWidth().focusRequester(searchFocus),
      density = if (onWorkbench) ListDensity.Pane else ListDensity.Screen,
      enabled = state.signedIn,
      onSearch = { onIntent(JanitorBrowseIntent.SubmitSearch) },
    )
  }
  fullSpan("tabs-or-search-header") {
    val activeQuery = state.activeQuery
    if (activeQuery != null) {
      val loaded = state.feed as? JanitorFeedState.Loaded
      SearchResultsHeader(activeQuery, loaded?.items?.size, loaded?.searchAnnouncement)
    } else {
      val segments = state.visibleLists.map { list -> Segment(list, stringResource(list.labelRes)) }
      SegmentedControl(
        segments = segments,
        selected = state.selectedList,
        onSelect = { onIntent(JanitorBrowseIntent.SelectList(it)) },
        width = SegmentWidth.Scrolling,
      )
    }
  }
  if (!state.signedIn) {
    fullSpan("signed-out-banner") {
      val navigator = LocalShellNavigator.current
      JanitorSignedOutBanner(
        sessionEnded = state.auth == JanitorAuthStatus.SessionEnded,
        onSignIn = navigator::openJanitorSignIn,
      )
    }
  }
}

private fun LazyGridScope.browseFeedItems(
  state: JanitorBrowseState,
  onWorkbench: Boolean,
  fetchAvatar: suspend (String) -> ByteArray?,
  onIntent: (JanitorBrowseIntent) -> Unit,
) {
  when (val feed = state.feed) {
    JanitorFeedState.Loading -> fullSpan("loading") {
      Skeleton {
        Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s12)) {
          repeat(INITIAL_SKELETON_COUNT) { JanitorResultSkeleton(onWorkbench) }
        }
      }
    }
    is JanitorFeedState.Failed -> fullSpan("error") {
      JanitorPageErrorNote(feed.error, onRetry = { onIntent(JanitorBrowseIntent.Retry) })
    }
    is JanitorFeedState.Loaded -> loadedFeedItems(state, feed, onWorkbench, fetchAvatar, onIntent)
  }
}

private fun LazyGridScope.loadedFeedItems(
  state: JanitorBrowseState,
  feed: JanitorFeedState.Loaded,
  onWorkbench: Boolean,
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
    JanitorResultRow(result, onWorkbench, fetchAvatar) { onIntent(JanitorBrowseIntent.OpenPreview(result)) }
  }
  when {
    feed.loadingMore -> fullSpan("loading-more") {
      Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s12)) {
        repeat(MORE_SKELETON_COUNT) { JanitorResultSkeleton(onWorkbench) }
      }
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
private fun JanitorHeader(
  signedIn: Boolean,
  showBack: Boolean,
  onBack: () -> Unit,
  onSignIn: () -> Unit,
  onSignOut: () -> Unit,
) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  val spacing = GlorianaTheme.spacing
  Column(verticalArrangement = Arrangement.spacedBy(spacing.s8)) {
    if (showBack) BackButton(stringResource(Res.string.all_characters), onBack)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SubtleGap)) {
        Text(stringResource(Res.string.janitor_title), style = type.headlineLarge, color = colors.text)
        Text(
          stringResource(if (signedIn) Res.string.janitor_signed_in else Res.string.janitor_signed_out),
          style = type.bodyMedium,
          color = colors.textMuted,
        )
      }
      val menuItem = if (signedIn) {
        MenuItem(stringResource(Res.string.janitor_sign_out), Res.drawable.ic_logout_20, onSignOut)
      } else {
        MenuItem(stringResource(Res.string.janitor_sign_in), Res.drawable.ic_login_20, onSignIn)
      }
      GlorianaMoreMenu(stringResource(Res.string.janitor_more), listOf(menuItem))
    }
  }
}

@Composable
private fun SearchResultsHeader(query: String, count: Int?, announcementKey: Int?) {
  val announcement = when {
    announcementKey == null || count == null -> null
    count == 0 -> stringResource(Res.string.janitor_search_no_results_announced)
    else -> pluralStringResource(Res.plurals.janitor_search_results_announced, count, count)
  }
  Column {
    Text(
      stringResource(Res.string.janitor_search_header, query),
      style = GlorianaTheme.type.material.labelMedium,
      color = GlorianaTheme.colors.textSubtle,
    )
    if (announcement != null) {
      Box(
        Modifier.size(0.dp).semantics {
          liveRegion = LiveRegionMode.Polite
          contentDescription = announcement
        },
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

private val JanitorList.labelRes: StringResource
  get() = when (this) {
    JanitorList.Trending24h -> Res.string.janitor_list_trending_24h
    JanitorList.TrendingWeek -> Res.string.janitor_list_trending_week
    JanitorList.Popular -> Res.string.janitor_list_popular
    JanitorList.ExploreAll -> Res.string.janitor_list_explore_all
    JanitorList.Following -> Res.string.janitor_list_following
  }
