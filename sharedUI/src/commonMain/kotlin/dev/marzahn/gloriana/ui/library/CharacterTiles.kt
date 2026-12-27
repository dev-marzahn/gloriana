package dev.marzahn.gloriana.ui.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.logic.folders.Folder
import dev.marzahn.gloriana.ui.bulkimport.icon
import dev.marzahn.gloriana.ui.characters.CharacterPicture
import dev.marzahn.gloriana.ui.characters.ImportStatusLine
import dev.marzahn.gloriana.ui.characters.RunningFile
import dev.marzahn.gloriana.ui.characters.RunningStatus
import dev.marzahn.gloriana.ui.components.GlorianaMenu
import dev.marzahn.gloriana.ui.components.IsSkeleton
import dev.marzahn.gloriana.ui.components.RunningLine
import dev.marzahn.gloriana.ui.components.markedMatch
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.folders.folderMenuItems
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.add
import dev.marzahn.gloriana.ui.resources.bulk_tile_progress
import dev.marzahn.gloriana.ui.resources.bulk_tile_reading
import dev.marzahn.gloriana.ui.resources.favourite_character_tile
import dev.marzahn.gloriana.ui.resources.folder_tile_count_and_folders
import dev.marzahn.gloriana.ui.resources.folder_tile_count_only
import dev.marzahn.gloriana.ui.resources.ic_add
import dev.marzahn.gloriana.ui.resources.ic_draft
import dev.marzahn.gloriana.ui.resources.ic_favorite_filled
import dev.marzahn.gloriana.ui.resources.ic_folder
import dev.marzahn.gloriana.ui.resources.import_announce
import dev.marzahn.gloriana.ui.theme.GlorianaIndication
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.animateControlAlpha
import dev.marzahn.gloriana.ui.theme.focusRing
import dev.marzahn.gloriana.ui.theme.lookShadow
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private const val TILE_RATIO = 3f / 4f
private const val FADE_AT_BOTTOM = 0.72f
private const val DASH_ON = 6f
private const val SHORT_CAPTION = 0.6f
private const val DASH_OFF = 4f
private val DraftIconSize = 32.dp
private val FolderIconPhone = 32.dp
private val FolderIconPane = 24.dp
private val FavouriteBadgeSize = 24.dp
private val FavouriteIconSize = 16.dp
private val FavouriteInset = 6.dp
private val PictureMatch = SpanStyle(fontWeight = FontWeight.Bold, textDecoration = TextDecoration.Underline)

class TileMetrics(val textInset: Dp, val fadeAbove: Dp, val inPane: Boolean)

val PhoneTile = TileMetrics(textInset = 8.dp, fadeAbove = 24.dp, inPane = false)
val PaneTile = TileMetrics(textInset = 6.dp, fadeAbove = 16.dp, inPane = true)

@Composable
private fun TileFrame(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
  val shape = GlorianaTheme.shapes.control
  Box(
    modifier
      .aspectRatio(TILE_RATIO)
      .lookShadow(GlorianaTheme.shadows.soft, shape)
      .clip(shape)
      .border(1.dp, GlorianaTheme.colors.border, shape),
    content = content,
  )
}

@Composable
fun CharacterTileView(
  tile: CharacterTile,
  selected: Boolean,
  metrics: TileMetrics,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  searchQuery: String = "",
) {
  val shape = GlorianaTheme.shapes.control
  val colors = GlorianaTheme.colors
  val outline by animateControlAlpha(if (selected) 1f else 0f, label = "selected-outline")
  val favouriteLabel = stringResource(Res.string.favourite_character_tile, tile.name)
  TileFrame(
    modifier
      .semantics {
        this.selected = selected
        if (tile.favourite) contentDescription = favouriteLabel
      }
      .tappable(shape, onClick = onClick)
      .border(ElizabethTokens.focusWidth, colors.accent.copy(alpha = outline), shape)
      .border(ElizabethTokens.focusWidth + ElizabethTokens.hairline, colors.raised.copy(alpha = outline), shape),
  ) {
    CharacterPicture(tile.id, tile.name, tile.avatarPath, Modifier.fillMaxSize())
    if (tile.favourite) {
      Box(
        Modifier
          .align(Alignment.TopEnd)
          .padding(FavouriteInset)
          .size(FavouriteBadgeSize)
          .background(colors.pictureShade, CircleShape),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          painterResource(Res.drawable.ic_favorite_filled),
          contentDescription = null,
          modifier = Modifier.size(FavouriteIconSize),
          tint = colors.onAvatar,
        )
      }
    }
    TileName(tile.name, searchQuery, metrics, Modifier.align(Alignment.BottomStart))
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FolderTileView(
  folder: Folder,
  directItemCount: Int,
  directFolderCount: Int,
  metrics: TileMetrics,
  onOpen: () -> Unit,
  onRename: (Folder) -> Unit,
  onMove: (Folder) -> Unit,
  onDelete: (Folder) -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = GlorianaTheme.colors
  val shape = GlorianaTheme.shapes.control
  var menuOpen by remember(folder.id) { mutableStateOf(false) }
  val interactionSource = remember { MutableInteractionSource() }
  Box(
    modifier
      .aspectRatio(TILE_RATIO)
      .clip(shape)
      .background(colors.surface2, shape)
      .border(1.dp, colors.border, shape)
      .focusRing(interactionSource, shape)
      .secondaryClick(folder.id) { menuOpen = true }
      .combinedClickable(
        role = Role.Button,
        indication = GlorianaIndication(shape),
        interactionSource = interactionSource,
        onClick = onOpen,
        onLongClick = { menuOpen = true },
      )
      .padding(metrics.textInset),
  ) {
    FolderTileBody(folder.name, directItemCount, directFolderCount, metrics)
    GlorianaMenu(
      expanded = menuOpen,
      onDismiss = { menuOpen = false },
      items = folderMenuItems(folder, onRename, onMove, onDelete),
    )
  }
}

private fun Modifier.secondaryClick(key: Any, onSecondaryClick: () -> Unit): Modifier = pointerInput(key) {
  awaitPointerEventScope {
    while (true) {
      val event = awaitPointerEvent()
      if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) onSecondaryClick()
    }
  }
}

@Composable
private fun BoxScope.FolderTileBody(
  name: String,
  directItemCount: Int,
  directFolderCount: Int,
  metrics: TileMetrics,
) {
  val colors = GlorianaTheme.colors
  val iconSize = if (metrics.inPane) FolderIconPane else FolderIconPhone
  val subtitle = if (directFolderCount > 0) {
    pluralStringResource(
      Res.plurals.folder_tile_count_and_folders,
      directFolderCount,
      directItemCount,
      directFolderCount,
    )
  } else {
    stringResource(Res.string.folder_tile_count_only, directItemCount)
  }
  Icon(
    painterResource(Res.drawable.ic_folder),
    contentDescription = null,
    modifier = Modifier.align(Alignment.TopStart).size(iconSize),
    tint = colors.textMuted,
  )
  Column(Modifier.align(Alignment.BottomStart).fillMaxWidth()) {
    Text(
      text = name,
      style = GlorianaTheme.type.material.titleSmall,
      color = colors.text,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
    )
    Text(
      text = subtitle,
      style = GlorianaTheme.type.material.bodySmall,
      color = colors.textSubtle,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun TileName(name: String, searchQuery: String, metrics: TileMetrics, modifier: Modifier = Modifier) {
  val colors = GlorianaTheme.colors
  val fadeAbovePx = with(LocalDensity.current) { metrics.fadeAbove.toPx() }
  val style = if (metrics.inPane) GlorianaTheme.type.material.labelMedium else GlorianaTheme.type.material.titleSmall
  Box(
    modifier
      .fillMaxWidth()
      .drawBehind {
        val textStart = (fadeAbovePx / size.height).coerceIn(0f, 1f)
        drawRect(
          Brush.verticalGradient(
            0f to colors.pictureShade.copy(alpha = 0f),
            textStart to colors.pictureShade,
            1f to colors.pictureShade.copy(alpha = FADE_AT_BOTTOM),
          ),
        )
      }
      .padding(start = metrics.textInset, end = metrics.textInset, bottom = metrics.textInset, top = metrics.fadeAbove),
  ) {
    Text(
      markedMatch(name, searchQuery, PictureMatch),
      style = style,
      color = colors.onAvatar,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
fun RunningTileView(file: RunningFile, metrics: TileMetrics, onChoose: () -> Unit, modifier: Modifier = Modifier) {
  val colors = GlorianaTheme.colors
  val announcement = stringResource(Res.string.import_announce, file.name, file.position, file.of)
  val live = if (file.status == RunningStatus.Importing) {
    Modifier.semantics {
      liveRegion = LiveRegionMode.Polite
      contentDescription = announcement
    }
  } else {
    Modifier
  }
  TileFrame(modifier.background(colors.surface2).then(live)) {
    if (file.status != RunningStatus.NeedsAnswer) {
      Icon(
        painterResource(Res.drawable.ic_draft),
        null,
        Modifier.align(Alignment.TopCenter).padding(top = DraftIconSize).size(DraftIconSize),
        tint = colors.textSubtle,
      )
    }
    Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(metrics.textInset)) {
      Text(
        file.name,
        style = GlorianaTheme.type.material.titleSmall,
        color = colors.text,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      Spacer(Modifier.height(GlorianaTheme.spacing.s6 / 2))
      ImportStatusLine(file.status, onChoose)
    }
  }
}

@Composable
fun BulkRunningTileView(
  tile: BulkRunningTile,
  metrics: TileMetrics,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = GlorianaTheme.colors
  val shape = GlorianaTheme.shapes.control
  val icon = tile.sourceKind.icon.regular
  val status = if (tile.reading || tile.total == 0) {
    stringResource(Res.string.bulk_tile_reading)
  } else {
    stringResource(Res.string.bulk_tile_progress, tile.done, tile.total)
  }
  TileFrame(modifier.background(colors.surface2).tappable(shape, onClick = onClick)) {
    Icon(
      painterResource(icon),
      null,
      Modifier.align(Alignment.TopCenter).padding(top = DraftIconSize).size(DraftIconSize),
      tint = colors.textSubtle,
    )
    Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(metrics.textInset)) {
      Text(
        tile.sourceName,
        style = GlorianaTheme.type.material.titleSmall,
        color = colors.text,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      Spacer(Modifier.height(GlorianaTheme.spacing.s6 / 2))
      RunningLine(status)
    }
  }
}

@Composable
fun CreateTile(onClick: () -> Unit, modifier: Modifier = Modifier) {
  val colors = GlorianaTheme.colors
  val shape = GlorianaTheme.shapes.control
  val radius = GlorianaTheme.shapes.controlRadius
  Box(
    modifier
      .aspectRatio(TILE_RATIO)
      .clip(shape)
      .drawBehind {
        drawRoundRect(
          colors.borderStrong,
          cornerRadius = CornerRadius(radius.toPx()),
          style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(DASH_ON, DASH_OFF))),
        )
      }
      .tappable(shape, onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Icon(painterResource(Res.drawable.ic_add), null, tint = colors.textMuted)
      Text(stringResource(Res.string.add), style = GlorianaTheme.type.material.labelLarge, color = colors.textMuted)
    }
  }
}

@Composable
fun SkeletonTile(modifier: Modifier = Modifier) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  Box(
    modifier
      .semantics { set(IsSkeleton, Unit) }
      .aspectRatio(TILE_RATIO)
      .background(colors.surface2, GlorianaTheme.shapes.control),
  ) {
    val bar = Modifier.height(spacing.s10)
    val barShape = GlorianaTheme.shapes.tag
    Column(
      Modifier.align(Alignment.BottomStart).padding(spacing.s8),
      verticalArrangement = Arrangement.spacedBy(spacing.s6),
    ) {
      Box(bar.fillMaxWidth().background(colors.surface3, barShape))
      Box(bar.fillMaxWidth(SHORT_CAPTION).background(colors.surface3, barShape))
    }
  }
}
