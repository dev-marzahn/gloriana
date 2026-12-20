package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.marzahn.gloriana.ui.lists.ScrollViewport
import dev.marzahn.gloriana.ui.lists.rememberScrollViewport
import dev.marzahn.gloriana.ui.navigation.DetailMaxWidth
import dev.marzahn.gloriana.ui.navigation.LocalDetailColumnInset
import dev.marzahn.gloriana.ui.navigation.LocalSafeWindowHeightPx
import dev.marzahn.gloriana.ui.navigation.PinnedHeaderSeparator
import dev.marzahn.gloriana.ui.navigation.SharedItem
import dev.marzahn.gloriana.ui.navigation.sharedName
import dev.marzahn.gloriana.ui.navigation.sharedPicture
import dev.marzahn.gloriana.ui.navigation.tileMorphShape
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.delete_failed
import dev.marzahn.gloriana.ui.resources.delete_failed_detail
import dev.marzahn.gloriana.ui.resources.ic_check_20
import dev.marzahn.gloriana.ui.resources.ic_refresh_20
import dev.marzahn.gloriana.ui.resources.not_saved
import dev.marzahn.gloriana.ui.resources.not_saved_storage
import dev.marzahn.gloriana.ui.resources.retry
import dev.marzahn.gloriana.ui.resources.save
import dev.marzahn.gloriana.ui.resources.saving
import dev.marzahn.gloriana.ui.state.SaveFailure
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.Navigation
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

const val DETAIL_HEADER_TAG = "detail-header"
const val DETAIL_HEADER_ACTIONS_TAG = "detail-header-actions"
const val DETAIL_PINNED_ACTIONS_TAG = "detail-pinned-actions"

internal val HeaderTile = 56.dp
private const val HEADER_ICON_SHARE = 0.5f
private const val MAX_PINNED_BLOCK_DIVISOR = 3
private val SeparatorThickness = 1.dp
private val SkeletonName = 180.dp
private val SkeletonMeta = 120.dp
private val SkeletonButtonHeight = 40.dp
private val SkeletonButtonWidth = 96.dp
private val SkeletonPanel = 220.dp

enum class BackButtonShown { BelowTheWorkbench, OnEveryWidth }

sealed interface PageExit {
  data object None : PageExit

  class To(val label: String, val onExit: () -> Unit) : PageExit
}

class PageBack(
  val label: String,
  val onBack: () -> Unit,
  val shown: BackButtonShown = BackButtonShown.BelowTheWorkbench,
  val exit: PageExit = PageExit.None,
)

sealed interface PageName {
  data class Named(val name: String) : PageName

  data class Unnamed(val placeholder: String) : PageName

  companion object {
    fun of(name: String, placeholder: String): PageName = if (name.isBlank()) Unnamed(placeholder) else Named(name)
  }
}

class PinnedActions(
  val noticeKey: Any? = null,
  val content: @Composable FlowRowScope.() -> Unit,
)

typealias HeaderActions = @Composable RowScope.() -> Unit

@Composable
fun DetailPage(
  back: PageBack,
  modifier: Modifier = Modifier,
  viewport: ScrollViewport = rememberScrollViewport(),
  header: (@Composable ColumnScope.() -> Unit)? = null,
  headerActions: HeaderActions? = null,
  pinnedActions: PinnedActions? = null,
  content: @Composable ColumnScope.() -> Unit,
) {
  val colors = GlorianaTheme.colors
  val density = LocalDensity.current
  val onWorkbench = GlorianaTheme.widthClass.navigation == Navigation.Workbench
  val showsBack = !onWorkbench || back.shown == BackButtonShown.OnEveryWidth
  val headerActionsNeedBackRow = headerActions != null && pinnedActions == null
  val hasBackRow = showsBack || back.exit is PageExit.To || headerActionsNeedBackRow
  val config = PinnedTopConfig.current(hasBackRow, hasActions = pinnedActions != null)
  var measurements by remember(viewport.scroll) { mutableStateOf(PinnedTopMeasurements()) }
  val updateMeasurements: ((PinnedTopMeasurements) -> PinnedTopMeasurements) -> Unit = { transform ->
    val next = transform(measurements)
    if (next != measurements) measurements = next
  }
  val geometry = remember(config, measurements) { PinnedTopGeometry(config, measurements) }
  var actionsHasFocus by remember { mutableStateOf(false) }
  val clearance = remember(geometry, actionsHasFocus) {
    ClearOfPinnedTop { (if (actionsHasFocus) 0 else geometry.stuckCoverHeightPx).toFloat() }
  }
  DisposableEffect(viewport, geometry) {
    viewport.bindTopInset { geometry.pinnedCoverHeightPx(viewport.scroll.value) }
    onDispose { viewport.bindTopInset { 0 } }
  }
  DetailPinnedTop.RevealNotice(pinnedActions?.noticeKey, viewport, geometry)
  FormScope {
    Column(
      modifier
        .fillMaxSize()
        .background(colors.canvas)
        .onSizeChanged { size -> updateMeasurements { it.copy(pageHeightPx = size.height) } },
    ) {
      if (hasBackRow) {
        DetailPinnedTop.BackBar(
          back,
          showsBack,
          headerActions,
          config.centerInPane,
          onHeight = { height -> updateMeasurements { it.copy(backRowHeightPx = height) } },
        )
      }
      LongFieldHost(viewport.scroll, clearance, Modifier.weight(1f).fillMaxWidth()) {
        DetailPinnedTop.ScrollBody(
          viewport,
          geometry,
          updateMeasurements,
          header,
          headerActions.takeUnless { hasBackRow },
          pinnedActions,
          onActionsFocus = { actionsHasFocus = it },
          content = content,
        )
        DetailPinnedTop.Separator(viewport, geometry, density)
      }
    }
  }
}

@Immutable
private data class PinnedTopConfig(
  val hasBackRow: Boolean,
  val hasActions: Boolean,
  val centerInPane: Boolean,
  val topPaddingPx: Int,
  val stuckTopPx: Int,
  val stuckBottomPadPx: Int,
  val safeWindowHeightPx: Int,
) {
  companion object {
    @Composable
    fun current(hasBackRow: Boolean, hasActions: Boolean): PinnedTopConfig {
      val spacing = GlorianaTheme.spacing
      val widthClass = GlorianaTheme.widthClass
      val density = LocalDensity.current
      return PinnedTopConfig(
        hasBackRow = hasBackRow,
        hasActions = hasActions,
        centerInPane = LocalDetailColumnInset.current > 0.dp,
        topPaddingPx = with(density) { spacing.s8.roundToPx() },
        stuckTopPx = with(density) { (if (widthClass.pointerDense) spacing.s8 else 0.dp).roundToPx() },
        stuckBottomPadPx = with(density) { widthClass.gapPast(ButtonSize.Regular.minHeight, spacing.s12).roundToPx() },
        safeWindowHeightPx = LocalSafeWindowHeightPx.current,
      )
    }
  }
}

@Immutable
private data class PinnedTopMeasurements(
  val pageHeightPx: Int = 0,
  val backRowHeightPx: Int = 0,
  val actionsHeightPx: Int = 0,
  val slotTopInContentPx: Int = 0,
  val contentTopInContentPx: Int = 0,
)

@Immutable
private data class PinnedTopGeometry(
  val config: PinnedTopConfig,
  val measurements: PinnedTopMeasurements,
) {
  val slotTopAtRestPx: Int get() = config.topPaddingPx + measurements.slotTopInContentPx

  private val contentTopAtRestPx: Int get() = config.topPaddingPx + measurements.contentTopInContentPx

  private val safeAreaHeightPx: Int get() = config.safeWindowHeightPx.takeIf { it > 0 } ?: measurements.pageHeightPx

  val actionsCanStick: Boolean
    get() {
      if (!config.hasActions || measurements.actionsHeightPx <= 0 || safeAreaHeightPx <= 0) return false
      val backHeight = if (config.hasBackRow) measurements.backRowHeightPx else 0
      val proposedBlockHeight = backHeight + config.stuckTopPx + measurements.actionsHeightPx + config.stuckBottomPadPx
      return proposedBlockHeight * MAX_PINNED_BLOCK_DIVISOR <= safeAreaHeightPx
    }

  val stuckCoverHeightPx: Int
    get() = if (actionsCanStick) config.stuckTopPx + measurements.actionsHeightPx + config.stuckBottomPadPx else 0

  fun isActionsStuck(scrollValue: Int): Boolean =
    actionsCanStick && scrollValue > 0 && slotTopAtRestPx - scrollValue <= config.stuckTopPx

  fun pinnedCoverHeightPx(scrollValue: Int): Int = if (isActionsStuck(scrollValue)) stuckCoverHeightPx else 0

  fun actionsShiftPx(scrollValue: Int): Int =
    if (actionsCanStick) (scrollValue + config.stuckTopPx - slotTopAtRestPx).coerceAtLeast(0) else 0

  fun separatorOffsetY(scrollValue: Int, linePx: Int): Int =
    if (isActionsStuck(scrollValue)) (pinnedCoverHeightPx(scrollValue) - linePx).coerceAtLeast(0) else 0

  fun isBehindPinnedCover(scrollValue: Int, contentLocalY: Float): Boolean {
    val cover = pinnedCoverHeightPx(scrollValue)
    return cover > 0 && contentTopAtRestPx - scrollValue + contentLocalY < cover
  }
}

private class ClearOfPinnedTop(private val topInset: () -> Float) : BringIntoViewSpec {
  override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
    val inset = topInset().coerceIn(0f, (containerSize - 1f).coerceAtLeast(0f))
    val leading = offset - inset
    val trailingPastEnd = offset + size - containerSize
    val tallerThanClearArea = size > containerSize - inset
    return when {
      leading >= 0f && trailingPastEnd <= 0f -> 0f
      leading < 0f || tallerThanClearArea -> leading
      else -> trailingPastEnd
    }
  }
}

private object DetailPinnedTop {
  private fun Modifier.columnWidth(centerInPane: Boolean): Modifier =
    if (centerInPane) widthIn(max = DetailMaxWidth).fillMaxWidth() else fillMaxWidth()

  @Composable
  fun BackBar(
    back: PageBack,
    showsBack: Boolean,
    headerActions: HeaderActions?,
    centerInPane: Boolean,
    onHeight: (Int) -> Unit,
    modifier: Modifier = Modifier,
  ) {
    Box(
      modifier
        .fillMaxWidth()
        .background(GlorianaTheme.colors.canvas)
        .onSizeChanged { onHeight(it.height) },
      contentAlignment = Alignment.TopCenter,
    ) {
      Row(
        Modifier.columnWidth(centerInPane).padding(horizontal = GlorianaTheme.gutter),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(Modifier.weight(1f)) {
          if (showsBack) BackButton(back.label, back.onBack)
        }
        val exit = back.exit
        if (exit is PageExit.To) GlorianaButton(exit.label, exit.onExit, kind = ButtonKind.Ghost)
        headerActions?.let { HeaderActionsRow(it) }
      }
    }
  }

  private fun Modifier.blockTapsBehindPinnedCover(
    scroll: ScrollState,
    geometry: () -> PinnedTopGeometry,
  ): Modifier = pointerInput(scroll) {
    awaitPointerEventScope {
      while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        event.changes.forEach { change ->
          if (change.changedToDown() && geometry().isBehindPinnedCover(scroll.value, change.position.y)) {
            change.consume()
          }
        }
      }
    }
  }

  @Composable
  fun ScrollBody(
    viewport: ScrollViewport,
    geometry: PinnedTopGeometry,
    onMeasure: ((PinnedTopMeasurements) -> PinnedTopMeasurements) -> Unit,
    header: (@Composable ColumnScope.() -> Unit)?,
    actionsRowHeaderActions: HeaderActions?,
    pinnedActions: PinnedActions?,
    onActionsFocus: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
  ) {
    val spacing = GlorianaTheme.spacing
    val gutter = GlorianaTheme.gutter
    val currentGeometry by rememberUpdatedState(geometry)
    Column(
      modifier
        .fillMaxSize()
        .then(viewport.modifier)
        .verticalScroll(viewport.scroll)
        .padding(top = spacing.s8, bottom = gutter),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(spacing.s16),
    ) {
      if (header != null) {
        Column(
          Modifier.columnWidth(geometry.config.centerInPane).padding(horizontal = gutter),
          verticalArrangement = Arrangement.spacedBy(spacing.s16),
          content = header,
        )
      }
      if (pinnedActions != null) {
        ActionsRow(pinnedActions, actionsRowHeaderActions, viewport, geometry, onMeasure, onActionsFocus)
      }
      Column(
        Modifier.columnWidth(geometry.config.centerInPane)
          .padding(horizontal = gutter)
          .onPlaced { coordinates ->
            val top = coordinates.positionInParent().y.roundToInt()
            onMeasure { it.copy(contentTopInContentPx = top) }
          }
          .blockTapsBehindPinnedCover(viewport.scroll) { currentGeometry },
        verticalArrangement = Arrangement.spacedBy(spacing.s16),
        content = content,
      )
    }
  }

  @Composable
  private fun ActionsRow(
    pinnedActions: PinnedActions,
    headerActions: HeaderActions?,
    viewport: ScrollViewport,
    geometry: PinnedTopGeometry,
    onMeasure: ((PinnedTopMeasurements) -> PinnedTopMeasurements) -> Unit,
    onFocusChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
  ) {
    val spacing = GlorianaTheme.spacing
    val canvas = GlorianaTheme.colors.canvas
    val verticalGap = if (GlorianaTheme.widthClass.pointerDense) spacing.s8 else 0.dp
    Box(
      modifier
        .fillMaxWidth()
        .zIndex(1f)
        .onPlaced { coordinates ->
          val top = coordinates.positionInParent().y.roundToInt()
          onMeasure { it.copy(slotTopInContentPx = top) }
        }
        .onSizeChanged { size -> onMeasure { it.copy(actionsHeightPx = size.height) } }
        .offset { IntOffset(0, geometry.actionsShiftPx(viewport.scroll.value)) }
        .onFocusChanged { onFocusChanged(it.hasFocus) }
        .drawBehind {
          val scrollValue = viewport.scroll.value
          if (geometry.isActionsStuck(scrollValue)) {
            val topOffset = geometry.config.stuckTopPx.toFloat()
            val coverHeight = geometry.pinnedCoverHeightPx(scrollValue).toFloat()
            drawRect(canvas, topLeft = Offset(0f, -topOffset), size = Size(size.width, coverHeight))
          }
        },
      contentAlignment = Alignment.TopCenter,
    ) {
      Row(
        Modifier.columnWidth(geometry.config.centerInPane)
          .padding(horizontal = GlorianaTheme.gutter)
          .testTag(DETAIL_PINNED_ACTIONS_TAG),
      ) {
        FlowRow(
          Modifier.weight(1f),
          horizontalArrangement = Arrangement.spacedBy(spacing.s8),
          verticalArrangement = Arrangement.spacedBy(verticalGap),
          content = pinnedActions.content,
        )
        headerActions?.let { HeaderActionsRow(it) }
      }
    }
  }

  @Composable
  fun Separator(
    viewport: ScrollViewport,
    geometry: PinnedTopGeometry,
    density: Density,
    modifier: Modifier = Modifier,
  ) {
    val linePx = with(density) { SeparatorThickness.roundToPx() }
    PinnedHeaderSeparator(
      viewport.scroll,
      modifier
        .fillMaxWidth()
        .offset { IntOffset(0, geometry.separatorOffsetY(viewport.scroll.value, linePx)) },
    )
  }

  @Composable
  fun RevealNotice(noticeKey: Any?, viewport: ScrollViewport, geometry: PinnedTopGeometry) {
    val settle = GlorianaTheme.motion.spatial.default
    val reducedMotion = GlorianaTheme.reducedMotion
    var lastNoticeKey by remember { mutableStateOf(noticeKey) }
    LaunchedEffect(noticeKey) {
      val previous = lastNoticeKey
      lastNoticeKey = noticeKey
      if (noticeKey != null && noticeKey != previous && geometry.isActionsStuck(viewport.scroll.value)) {
        val target = (geometry.slotTopAtRestPx - geometry.config.stuckTopPx).coerceAtLeast(0)
        if (viewport.scroll.value > target) {
          if (reducedMotion) {
            viewport.scroll.scrollTo(target)
          } else {
            viewport.scroll.animateScrollTo(target, settle.specWithoutOvershoot())
          }
        }
      }
    }
  }
}

@Composable
private fun HeaderActionsRow(actions: HeaderActions) {
  Row(
    Modifier.testTag(DETAIL_HEADER_ACTIONS_TAG),
    horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s4),
    content = actions,
  )
}

@Composable
internal fun DetailHeader(
  icon: DrawableResource,
  name: PageName,
  meta: @Composable FlowRowScope.() -> Unit,
  modifier: Modifier = Modifier,
  metaModifier: Modifier = Modifier,
  shared: SharedItem? = null,
) {
  DetailHeader(
    tile = {
      Box(
        Modifier.size(HeaderTile).background(GlorianaTheme.colors.surface2, tileMorphShape()),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          painterResource(icon),
          null,
          Modifier.scaleWithContainer(HeaderTile).size(HeaderTile * HEADER_ICON_SHARE),
          tint = GlorianaTheme.colors.textMuted,
        )
      }
    },
    name = name,
    meta = meta,
    modifier = modifier,
    shared = shared,
    metaModifier = metaModifier,
  )
}

@Composable
internal fun DetailHeader(
  name: PageName,
  meta: @Composable FlowRowScope.() -> Unit,
  modifier: Modifier = Modifier,
  metaModifier: Modifier = Modifier,
  tile: (@Composable () -> Unit)? = null,
  shared: SharedItem? = null,
) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  val spacing = GlorianaTheme.spacing
  Column(modifier.testTag(DETAIL_HEADER_TAG), verticalArrangement = Arrangement.spacedBy(spacing.s10)) {
    val nameModifier = Modifier.sharedName(shared)
    when (name) {
      is PageName.Named -> Text(name.name, nameModifier, style = type.headlineLarge, color = colors.text)
      is PageName.Unnamed -> Text(name.placeholder, nameModifier, style = type.headlineLarge, color = colors.textSubtle)
    }
    Row(
      horizontalArrangement = Arrangement.spacedBy(spacing.s14),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (tile != null) Box(Modifier.sharedPicture(shared)) { tile() }
      FlowRow(
        metaModifier,
        horizontalArrangement = Arrangement.spacedBy(spacing.s6),
        verticalArrangement = Arrangement.spacedBy(spacing.s6),
        maxLines = 2,
        content = meta,
      )
    }
  }
}

@Composable
fun MetaText(
  text: String,
  modifier: Modifier = Modifier,
  style: TextStyle = GlorianaTheme.type.material.bodyMedium,
  color: Color = GlorianaTheme.colors.textMuted,
) {
  Text(
    text = text,
    modifier = modifier,
    style = style,
    color = color,
    maxLines = 1,
    softWrap = false,
    overflow = TextOverflow.Ellipsis,
  )
}

@Composable
fun PageTitle(title: String, modifier: Modifier = Modifier, intro: String? = null) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  Column(modifier, verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6)) {
    Text(title, style = type.headlineLarge, color = colors.text)
    if (intro != null) Text(intro, style = type.bodyMedium, color = colors.textMuted)
  }
}

@Composable
fun SaveButton(saving: Boolean, enabled: Boolean, onSave: () -> Unit, modifier: Modifier = Modifier) {
  GlorianaButton(
    stringResource(if (saving) Res.string.saving else Res.string.save),
    onSave,
    modifier,
    kind = ButtonKind.Primary,
    icon = Res.drawable.ic_check_20,
    enabled = enabled,
  )
}

@Composable
fun NotDeletedNote(name: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
  NoteCard(modifier) {
    NoteLine(
      boldThenPlain(stringResource(Res.string.delete_failed, name), stringResource(Res.string.delete_failed_detail)),
    )
    GlorianaButton(stringResource(Res.string.retry), onRetry, icon = Res.drawable.ic_refresh_20)
  }
}

class NotSavedLine(val headline: StringResource, val detail: StringResource)

class NotSavedCopy(val storageFull: NotSavedLine, val other: NotSavedLine) {
  companion object {
    fun forANamedItem(storageFullDetail: StringResource, otherDetail: StringResource) = NotSavedCopy(
      NotSavedLine(Res.string.not_saved_storage, storageFullDetail),
      NotSavedLine(Res.string.not_saved, otherDetail),
    )
  }
}

@Composable
fun notSavedText(failure: SaveFailure, copy: NotSavedCopy, vararg headlineArgs: Any): AnnotatedString {
  val line = when (failure) {
    SaveFailure.Storage -> copy.storageFull
    SaveFailure.Other -> copy.other
  }
  return boldThenPlain(stringResource(line.headline, *headlineArgs), stringResource(line.detail))
}

@Composable
fun NotSavedNote(failure: SaveFailure, copy: NotSavedCopy, name: String, modifier: Modifier = Modifier) {
  NoteCard(modifier) { NoteLine(notSavedText(failure, copy, name)) }
}

enum class SkeletonHeader { Tile, None }

@Composable
fun DetailSkeleton(header: SkeletonHeader, buttons: Int, modifier: Modifier = Modifier) {
  val spacing = GlorianaTheme.spacing
  Skeleton(modifier) {
    Column(verticalArrangement = Arrangement.spacedBy(spacing.s16)) {
      if (header == SkeletonHeader.Tile) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.s10)) {
          SkeletonBlock(Modifier.size(width = SkeletonName, height = spacing.s20))
          Row(
            horizontalArrangement = Arrangement.spacedBy(spacing.s14),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            SkeletonBlock(Modifier.size(HeaderTile))
            SkeletonBlock(Modifier.size(width = SkeletonMeta, height = spacing.s12))
          }
        }
      }
      Row(horizontalArrangement = Arrangement.spacedBy(spacing.s8)) {
        repeat(buttons) { SkeletonBlock(Modifier.size(width = SkeletonButtonWidth, height = SkeletonButtonHeight)) }
      }
      SkeletonBlock(Modifier.fillMaxWidth().height(SkeletonPanel), on = SkeletonSurface.Raised)
    }
  }
}
