package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.lists.ScrollViewport
import dev.marzahn.gloriana.ui.lists.rememberScrollViewport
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

const val DETAIL_HEADER_TAG = "detail-header"

internal val HeaderTile = 56.dp
private const val HEADER_ICON_SHARE = 0.5f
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

@Composable
fun DetailPage(
  back: PageBack,
  modifier: Modifier = Modifier,
  viewport: ScrollViewport = rememberScrollViewport(),
  content: @Composable ColumnScope.() -> Unit,
) {
  val spacing = GlorianaTheme.spacing
  val onWorkbench = GlorianaTheme.widthClass.navigation == Navigation.Workbench
  val showsBack = !onWorkbench || back.shown == BackButtonShown.OnEveryWidth
  val hasBackRow = showsBack || back.exit is PageExit.To
  FormScope {
    Column(
      modifier
        .fillMaxSize()
        .imePadding()
        .then(viewport.modifier)
        .verticalScroll(viewport.scroll)
        .padding(pushedPagePadding(showsBack = hasBackRow)),
      verticalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
      BackRow(back, showsBack)
      Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.s16),
        content = content,
      )
    }
  }
}

@Composable
private fun BackRow(back: PageBack, showsBack: Boolean) {
  when (val exit = back.exit) {
    PageExit.None -> if (showsBack) BackButton(back.label, back.onBack)
    is PageExit.To -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      if (showsBack) BackButton(back.label, back.onBack)
      Spacer(Modifier.weight(1f))
      GlorianaButton(exit.label, exit.onExit, kind = ButtonKind.Ghost)
    }
  }
}

@Composable
internal fun DetailHeader(
  icon: DrawableResource,
  name: PageName,
  meta: @Composable FlowRowScope.() -> Unit,
  modifier: Modifier = Modifier,
  metaModifier: Modifier = Modifier,
  shared: SharedItem? = null,
  actions: @Composable RowScope.() -> Unit = {},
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
    actions = actions,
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
  actions: @Composable RowScope.() -> Unit = {},
) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  val spacing = GlorianaTheme.spacing
  Row(modifier.testTag(DETAIL_HEADER_TAG), horizontalArrangement = Arrangement.spacedBy(spacing.s14)) {
    if (tile != null) Box(Modifier.sharedPicture(shared)) { tile() }
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.s6)) {
      val nameModifier = Modifier.sharedName(shared)
      when (name) {
        is PageName.Named -> Text(name.name, nameModifier, style = type.headlineLarge, color = colors.text)
        is PageName.Unnamed ->
          Text(name.placeholder, nameModifier, style = type.headlineLarge, color = colors.textSubtle)
      }
      FlowRow(
        metaModifier,
        horizontalArrangement = Arrangement.spacedBy(spacing.s6),
        verticalArrangement = Arrangement.spacedBy(spacing.s6),
        content = meta,
      )
    }
    actions()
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
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s14)) {
          SkeletonBlock(Modifier.size(HeaderTile))
          Column(verticalArrangement = Arrangement.spacedBy(spacing.s8)) {
            SkeletonBlock(Modifier.size(width = SkeletonName, height = spacing.s20))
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
