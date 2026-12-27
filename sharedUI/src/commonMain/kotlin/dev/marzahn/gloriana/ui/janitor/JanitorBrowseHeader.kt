package dev.marzahn.gloriana.ui.janitor

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animate
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.janitor.JanitorList
import dev.marzahn.gloriana.ui.components.BackButton
import dev.marzahn.gloriana.ui.components.Edge
import dev.marzahn.gloriana.ui.components.EdgeAlignment
import dev.marzahn.gloriana.ui.components.GlorianaIconButton
import dev.marzahn.gloriana.ui.components.GlorianaMoreMenu
import dev.marzahn.gloriana.ui.components.MenuItem
import dev.marzahn.gloriana.ui.components.SearchField
import dev.marzahn.gloriana.ui.components.Segment
import dev.marzahn.gloriana.ui.components.SegmentWidth
import dev.marzahn.gloriana.ui.components.SegmentedControl
import dev.marzahn.gloriana.ui.components.searchShortcutHint
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.all_characters
import dev.marzahn.gloriana.ui.resources.back_to
import dev.marzahn.gloriana.ui.resources.ic_arrow_back_tight
import dev.marzahn.gloriana.ui.resources.ic_login_20
import dev.marzahn.gloriana.ui.resources.ic_logout_20
import dev.marzahn.gloriana.ui.resources.ic_search
import dev.marzahn.gloriana.ui.resources.janitor_list_explore_all
import dev.marzahn.gloriana.ui.resources.janitor_list_following
import dev.marzahn.gloriana.ui.resources.janitor_list_popular
import dev.marzahn.gloriana.ui.resources.janitor_list_trending_24h
import dev.marzahn.gloriana.ui.resources.janitor_list_trending_week
import dev.marzahn.gloriana.ui.resources.janitor_more
import dev.marzahn.gloriana.ui.resources.janitor_search_action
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
import dev.marzahn.gloriana.ui.theme.LookMotion
import dev.marzahn.gloriana.ui.theme.crossfadeLayout
import dev.marzahn.gloriana.ui.theme.fadeInLayout
import dev.marzahn.gloriana.ui.theme.fadeOutLayout
import dev.marzahn.gloriana.ui.theme.resizeUnclipped
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

private val TopBarHeight = 48.dp
private val SubtleGap = 2.dp
private val SearchTopGap = 4.dp
internal val ShortWindowHeight = 480.dp
internal const val JANITOR_PINNED_HEADER_TAG = "janitor-pinned-header"
internal const val JANITOR_TOP_BAR_TAG = "janitor-top-bar"
internal const val JANITOR_COLLAPSED_BACK_TAG = "janitor-collapsed-back"
internal const val JANITOR_LIST_CONTROL_TAG = "janitor-list-control"

private const val COLLAPSED_EPSILON_PX = 0.5f

@Stable
internal class JanitorPinnedHeaderState(
  initialFraction: Float = 0f,
) {
  private var savedFraction: Float = initialFraction.coerceIn(0f, 1f)
  var collapseLimitPx: Float by mutableFloatStateOf(0f)
    private set
  var collapsedPx: Float by mutableFloatStateOf(0f)
    private set

  val collapsed: Boolean by derivedStateOf {
    collapseLimitPx > 0f && collapsedPx >= collapseLimitPx - COLLAPSED_EPSILON_PX
  }

  val collapsedFraction: Float
    get() = if (collapseLimitPx > 0f) (collapsedPx / collapseLimitPx).coerceIn(0f, 1f) else savedFraction

  fun updateCollapseLimit(limitPx: Float) {
    val clampedLimit = limitPx.coerceAtLeast(0f)
    if (clampedLimit == collapseLimitPx) return
    val fraction = if (collapseLimitPx > 0f) collapsedFraction else savedFraction
    collapseLimitPx = clampedLimit
    collapsedPx = (fraction * clampedLimit).coerceIn(0f, clampedLimit)
    savedFraction = collapsedFraction
  }

  fun expand() {
    collapsedPx = 0f
    savedFraction = 0f
  }

  internal fun consumePreScroll(deltaY: Float): Offset {
    if (deltaY >= 0f || collapseLimitPx <= 0f) return Offset.Zero
    return consumeVertical(deltaY)
  }

  internal fun consumePostScroll(deltaY: Float): Offset {
    if (deltaY <= 0f || collapseLimitPx <= 0f) return Offset.Zero
    return consumeVertical(deltaY)
  }

  internal suspend fun snap(motion: LookMotion, reducedMotion: Boolean) {
    if (collapseLimitPx <= 0f || collapsedPx <= 0f || collapsedPx >= collapseLimitPx) return
    val target = if (collapsedPx >= collapseLimitPx / 2f) collapseLimitPx else 0f
    if (reducedMotion) {
      collapsedPx = target
      savedFraction = collapsedFraction
      return
    }
    animate(
      initialValue = collapsedPx,
      targetValue = target,
      animationSpec = motion.spatial.default.spec(),
    ) { value, _ ->
      collapsedPx = value.coerceIn(0f, collapseLimitPx)
      savedFraction = collapsedFraction
    }
  }

  private fun consumeVertical(deltaY: Float): Offset {
    val prev = collapsedPx
    val next = (prev - deltaY).coerceIn(0f, collapseLimitPx)
    collapsedPx = next
    savedFraction = collapsedFraction
    return Offset(0f, prev - next)
  }

  companion object {
    val Saver: Saver<JanitorPinnedHeaderState, Float> = Saver(
      save = { it.collapsedFraction },
      restore = ::JanitorPinnedHeaderState,
    )
  }
}

@Composable
internal fun rememberJanitorPinnedHeaderState(): JanitorPinnedHeaderState =
  rememberSaveable(saver = JanitorPinnedHeaderState.Saver) { JanitorPinnedHeaderState() }

@Composable
internal fun rememberJanitorNestedScrollConnection(headerState: JanitorPinnedHeaderState): NestedScrollConnection {
  val motion by rememberUpdatedState(GlorianaTheme.motion)
  val reducedMotion by rememberUpdatedState(GlorianaTheme.reducedMotion)
  return remember(headerState) {
    object : NestedScrollConnection {
      override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
        headerState.consumePreScroll(available.y)

      override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
        headerState.consumePostScroll(available.y)

      override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        headerState.snap(motion, reducedMotion)
        return Velocity.Zero
      }
    }
  }
}

@Stable
internal data class JanitorHeaderSearch(
  val focusRequester: FocusRequester,
  val collapseWithTitle: Boolean,
  val onExpandAndFocus: () -> Unit,
)

@Composable
internal fun JanitorBrowseHeader(
  state: JanitorBrowseState,
  headerState: JanitorPinnedHeaderState,
  search: JanitorHeaderSearch,
  showBack: Boolean,
  contentInset: Dp,
  onBack: () -> Unit,
  onSignIn: () -> Unit,
  onIntent: (JanitorBrowseIntent) -> Unit,
  modifier: Modifier = Modifier,
) {
  val spacing = GlorianaTheme.spacing
  val colors = GlorianaTheme.colors
  Column(
    modifier
      .fillMaxWidth()
      .background(colors.canvas)
      .testTag(JANITOR_PINNED_HEADER_TAG),
  ) {
    JanitorTopBar(
      signedIn = state.signedIn,
      collapsed = headerState.collapsed,
      showBack = showBack,
      showSearchAction = search.collapseWithTitle && headerState.collapsed,
      contentInset = contentInset,
      onBack = onBack,
      onSignIn = onSignIn,
      onSignOut = { onIntent(JanitorBrowseIntent.SignOut) },
      onSearchAction = search.onExpandAndFocus,
    )
    CollapsibleHeaderSlot(headerState) {
      val collapsedModifier = if (headerState.collapsed) Modifier.clearAndSetSemantics {} else Modifier
      Column(Modifier.fillMaxWidth().padding(horizontal = contentInset).then(collapsedModifier)) {
        JanitorTitleBlock(signedIn = state.signedIn, asHeading = !headerState.collapsed)
        Spacer(Modifier.height(spacing.s8))
        if (search.collapseWithTitle) {
          Spacer(Modifier.height(SearchTopGap))
          JanitorSearchField(
            state = state,
            search = search,
            onIntent = onIntent,
            modifier = Modifier.fillMaxWidth(),
          )
          Spacer(Modifier.height(spacing.s6))
        }
      }
    }
    Column(Modifier.fillMaxWidth()) {
      Spacer(Modifier.height(SearchTopGap))
      if (!search.collapseWithTitle) {
        JanitorSearchField(
          state = state,
          search = search,
          onIntent = onIntent,
          modifier = Modifier.fillMaxWidth().padding(horizontal = contentInset),
        )
        Spacer(Modifier.height(spacing.s10))
      }
      JanitorListControlRow(state, contentInset, onIntent)
      Spacer(Modifier.height(spacing.s12))
    }
  }
}

@Composable
private fun JanitorTopBar(
  signedIn: Boolean,
  collapsed: Boolean,
  showBack: Boolean,
  showSearchAction: Boolean,
  contentInset: Dp,
  onBack: () -> Unit,
  onSignIn: () -> Unit,
  onSignOut: () -> Unit,
  onSearchAction: () -> Unit,
) {
  val motion = GlorianaTheme.motion
  val reducedMotion = GlorianaTheme.reducedMotion
  val menuItem = if (signedIn) {
    MenuItem(stringResource(Res.string.janitor_sign_out), Res.drawable.ic_logout_20, onSignOut)
  } else {
    MenuItem(stringResource(Res.string.janitor_sign_in), Res.drawable.ic_login_20, onSignIn)
  }
  Row(
    Modifier
      .fillMaxWidth()
      .height(TopBarHeight)
      .background(GlorianaTheme.colors.canvas)
      .padding(end = contentInset)
      .testTag(JANITOR_TOP_BAR_TAG),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    JanitorTopBarLeading(
      collapsed = collapsed,
      showBack = showBack,
      contentInset = contentInset,
      onBack = onBack,
      modifier = Modifier.weight(1f),
    )
    AnimatedVisibility(
      visible = showSearchAction,
      enter = if (reducedMotion) EnterTransition.None else motion.fadeInLayout(),
      exit = if (reducedMotion) ExitTransition.None else motion.fadeOutLayout(),
    ) {
      GlorianaIconButton(
        icon = Res.drawable.ic_search,
        contentDescription = stringResource(Res.string.janitor_search_action),
        onClick = onSearchAction,
      )
    }
    GlorianaMoreMenu(stringResource(Res.string.janitor_more), listOf(menuItem))
  }
}

@Composable
private fun JanitorTopBarLeading(
  collapsed: Boolean,
  showBack: Boolean,
  contentInset: Dp,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val motion = GlorianaTheme.motion
  val reducedMotion = GlorianaTheme.reducedMotion
  val allCharacters = stringResource(Res.string.all_characters)
  val title = stringResource(Res.string.janitor_title)
  AnimatedContent(
    targetState = collapsed,
    modifier = modifier,
    transitionSpec = {
      if (reducedMotion) {
        EnterTransition.None togetherWith ExitTransition.None using SizeTransform(clip = false)
      } else {
        motion.crossfadeLayout() using motion.resizeUnclipped()
      }
    },
    label = "janitor-bar-title",
  ) { isCollapsed ->
    if (isCollapsed) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        if (showBack) {
          GlorianaIconButton(
            Res.drawable.ic_arrow_back_tight,
            stringResource(Res.string.back_to, allCharacters),
            onBack,
            Modifier.testTag(JANITOR_COLLAPSED_BACK_TAG),
            edge = EdgeAlignment(Edge.Start, contentInset),
          )
        } else {
          Spacer(Modifier.width(contentInset))
        }
        Text(
          title,
          modifier = Modifier.weight(1f, fill = false).semantics { heading() },
          style = GlorianaTheme.type.material.titleLarge,
          color = GlorianaTheme.colors.text,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    } else {
      Box(Modifier.fillMaxWidth().padding(start = contentInset), contentAlignment = Alignment.CenterStart) {
        if (showBack) {
          BackButton(allCharacters, onBack)
        }
      }
    }
  }
}

@Composable
private fun JanitorTitleBlock(signedIn: Boolean, asHeading: Boolean) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  Column(Modifier.fillMaxWidth()) {
    Text(
      stringResource(Res.string.janitor_title),
      modifier = if (asHeading) Modifier.semantics { heading() } else Modifier,
      style = type.headlineLarge,
      color = colors.text,
    )
    Spacer(Modifier.height(SubtleGap))
    Text(
      stringResource(if (signedIn) Res.string.janitor_signed_in else Res.string.janitor_signed_out),
      style = type.bodyMedium,
      color = colors.textMuted,
    )
  }
}

@Composable
private fun JanitorSearchField(
  state: JanitorBrowseState,
  search: JanitorHeaderSearch,
  onIntent: (JanitorBrowseIntent) -> Unit,
  modifier: Modifier = Modifier,
) {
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
    modifier = modifier.focusRequester(search.focusRequester),
    enabled = state.signedIn,
    onSearch = { onIntent(JanitorBrowseIntent.SubmitSearch) },
    shortcutHint = searchShortcutHint(),
  )
}

@Composable
private fun JanitorListControlRow(
  state: JanitorBrowseState,
  contentInset: Dp,
  onIntent: (JanitorBrowseIntent) -> Unit,
) {
  Box(Modifier.fillMaxWidth().testTag(JANITOR_LIST_CONTROL_TAG)) {
    val activeQuery = state.activeQuery
    if (activeQuery != null) {
      val loaded = state.feed as? JanitorFeedState.Loaded
      SearchResultsHeader(
        activeQuery,
        loaded?.items?.size,
        loaded?.searchAnnouncement,
        Modifier.padding(horizontal = contentInset),
      )
    } else {
      val segments = state.visibleLists.map { list -> Segment(list, stringResource(list.labelRes)) }
      SegmentedControl(
        segments = segments,
        selected = state.selectedList,
        onSelect = { onIntent(JanitorBrowseIntent.SelectList(it)) },
        width = SegmentWidth.Scrolling,
        edgePadding = contentInset,
      )
    }
  }
}

@Composable
private fun SearchResultsHeader(
  query: String,
  count: Int?,
  announcementKey: Int?,
  modifier: Modifier = Modifier,
) {
  val announcement = when {
    announcementKey == null || count == null -> null
    count == 0 -> stringResource(Res.string.janitor_search_no_results_announced)
    else -> pluralStringResource(Res.plurals.janitor_search_results_announced, count, count)
  }
  Column(modifier) {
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
private fun CollapsibleHeaderSlot(
  headerState: JanitorPinnedHeaderState,
  modifier: Modifier = Modifier,
  content: @Composable () -> Unit,
) {
  Layout(
    content = {
      Box(Modifier.onSizeChanged { headerState.updateCollapseLimit(it.height.toFloat()) }) {
        content()
      }
    },
    modifier = modifier.clipToBounds(),
  ) { measurables, constraints ->
    val placeable = measurables.single().measure(constraints.copy(minHeight = 0))
    val offsetPx = headerState.collapsedPx.roundToInt().coerceIn(0, placeable.height)
    val visibleHeight = (placeable.height - offsetPx).coerceAtLeast(0)
    layout(placeable.width, visibleHeight) {
      placeable.placeRelative(0, -offsetPx)
    }
  }
}

internal val JanitorList.labelRes: StringResource
  get() = when (this) {
    JanitorList.Trending24h -> Res.string.janitor_list_trending_24h
    JanitorList.TrendingWeek -> Res.string.janitor_list_trending_week
    JanitorList.Popular -> Res.string.janitor_list_popular
    JanitorList.ExploreAll -> Res.string.janitor_list_explore_all
    JanitorList.Following -> Res.string.janitor_list_following
  }
