package dev.marzahn.gloriana.ui.folders

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.folders.FolderMoveTarget
import dev.marzahn.gloriana.logic.folders.MoveTargetDisabled
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.highlightedMatch
import dev.marzahn.gloriana.ui.picker.PickerDialog
import dev.marzahn.gloriana.ui.picker.PickerHeader
import dev.marzahn.gloriana.ui.picker.PickerSearchField
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.folder_new
import dev.marzahn.gloriana.ui.resources.ic_check_20
import dev.marzahn.gloriana.ui.resources.ic_create_new_folder
import dev.marzahn.gloriana.ui.resources.ic_folder
import dev.marzahn.gloriana.ui.resources.ic_home_20
import dev.marzahn.gloriana.ui.resources.move_to_folder_has_same_name
import dev.marzahn.gloriana.ui.resources.move_to_folder_here
import dev.marzahn.gloriana.ui.resources.move_to_folder_no_match
import dev.marzahn.gloriana.ui.resources.move_to_folder_search
import dev.marzahn.gloriana.ui.resources.move_to_folder_title
import dev.marzahn.gloriana.ui.resources.move_to_folder_top_level
import dev.marzahn.gloriana.ui.resources.search_clear
import dev.marzahn.gloriana.ui.theme.GlorianaIndication
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.disabledUnless
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private val IndentStep = 24.dp
private val TileSize = 40.dp
private val AddRowMinHeight = 44.dp

@Composable
fun MoveToFolderPicker(
  subjectName: String,
  rootLabel: String,
  targets: List<FolderMoveTarget>,
  onPickFolder: (FolderMoveTarget) -> Unit,
  onNewFolder: () -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var query by rememberSaveable { mutableStateOf("") }
  val topLevel = remember(targets) { targets.firstOrNull { it.folder == null } }
  val folderTargets = remember(targets) { targets.filter { it.folder != null } }
  val needle = query.trim()
  val visibleFolders = remember(folderTargets, needle) {
    if (needle.isEmpty()) folderTargets else folderTargets.filter { it.fullPath.contains(needle, ignoreCase = true) }
  }

  PickerDialog(onDismiss = onDismiss) { frame ->
    Column(modifier.fillMaxWidth().weight(1f)) {
      PickerHeader(
        title = stringResource(Res.string.move_to_folder_title),
        subtitle = subjectName,
        exit = frame.exit,
        onExit = onDismiss,
      )
      PickerSearchField(
        query = query,
        onQueryChange = { query = it },
        placeholder = pluralStringResource(Res.plurals.move_to_folder_search, folderTargets.size, folderTargets.size),
      )
      LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
        if (needle.isEmpty() && topLevel != null) topLevelDestination(topLevel, rootLabel, onPickFolder)
        folderDestinations(visibleFolders, needle, onPickFolder) { query = "" }
        item(key = "new-folder-add-row") { NewFolderAddRow(onClick = onNewFolder) }
      }
    }
  }
}

private fun LazyListScope.topLevelDestination(
  target: FolderMoveTarget,
  rootLabel: String,
  onPickFolder: (FolderMoveTarget) -> Unit,
) {
  item(key = "top-level") {
    val isCurrent = target.disabled == MoveTargetDisabled.CurrentPlace
    DestinationRow(
      row = DestinationRowModel(
        icon = Res.drawable.ic_home_20,
        title = stringResource(Res.string.move_to_folder_top_level),
        subtitle = if (isCurrent) stringResource(Res.string.move_to_folder_here, rootLabel) else rootLabel,
        conflictDetail = (target.disabled as? MoveTargetDisabled.NameConflict)?.let {
          stringResource(Res.string.move_to_folder_has_same_name, it.folderName)
        },
        query = "",
        depth = 0,
        current = isCurrent,
        enabled = target.disabled == null,
      ),
      onClick = { onPickFolder(target) },
    )
  }
}

private fun LazyListScope.folderDestinations(
  visibleFolders: List<FolderMoveTarget>,
  needle: String,
  onPickFolder: (FolderMoveTarget) -> Unit,
  onClearQuery: () -> Unit,
) {
  if (visibleFolders.isEmpty() && needle.isNotEmpty()) {
    item(key = "no-match") { FolderNoMatch(needle, onClearQuery) }
    return
  }
  items(visibleFolders, key = { checkNotNull(it.folder).id.toString() }) { target ->
    val folder = checkNotNull(target.folder)
    val isCurrent = target.disabled == MoveTargetDisabled.CurrentPlace
    val countText = target.directItemCount.toString()
    DestinationRow(
      row = DestinationRowModel(
        icon = Res.drawable.ic_folder,
        title = if (needle.isEmpty()) folder.name else target.fullPath,
        subtitle = if (isCurrent) stringResource(Res.string.move_to_folder_here, countText) else countText,
        conflictDetail = (target.disabled as? MoveTargetDisabled.NameConflict)?.let {
          stringResource(Res.string.move_to_folder_has_same_name, it.folderName)
        },
        query = needle,
        depth = if (needle.isEmpty()) target.depth else 0,
        current = isCurrent,
        enabled = target.disabled == null,
      ),
      onClick = { onPickFolder(target) },
    )
  }
}

@Composable
private fun FolderNoMatch(needle: String, onClearQuery: () -> Unit) {
  Column(
    Modifier.fillMaxWidth().padding(GlorianaTheme.spacing.s24),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8),
  ) {
    Text(
      stringResource(Res.string.move_to_folder_no_match, needle),
      style = GlorianaTheme.type.material.bodyMedium,
      color = GlorianaTheme.colors.textMuted,
    )
    GlorianaButton(label = stringResource(Res.string.search_clear), onClick = onClearQuery, kind = ButtonKind.Ghost)
  }
}

private data class DestinationRowModel(
  val icon: DrawableResource,
  val title: String,
  val subtitle: String,
  val conflictDetail: String?,
  val query: String,
  val depth: Int,
  val current: Boolean,
  val enabled: Boolean,
)

@Composable
private fun DestinationRow(row: DestinationRowModel, onClick: () -> Unit) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val shape = GlorianaTheme.shapes.control
  val active = row.enabled || row.current
  val currentBg = if (row.current) {
    Modifier.background(colors.accentSoft, shape).border(1.dp, colors.accent, shape)
  } else {
    Modifier
  }
  val rowModifier = Modifier
    .fillMaxWidth()
    .padding(horizontal = spacing.s12, vertical = 2.dp)
    .clip(shape)
    .then(currentBg)
    .clickable(
      enabled = row.enabled,
      role = Role.Button,
      indication = GlorianaIndication(shape),
      interactionSource = null,
      onClick = onClick,
    )
    .padding(
      start = spacing.s16 + IndentStep * row.depth - spacing.s12,
      end = spacing.s12,
      top = spacing.s8,
      bottom = spacing.s8,
    )

  Row(
    rowModifier,
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing.s12),
  ) {
    Box(Modifier.size(TileSize).background(colors.surface2, shape), contentAlignment = Alignment.Center) {
      Icon(
        painterResource(row.icon),
        contentDescription = null,
        tint = (if (row.current) colors.accentText else colors.textMuted).disabledUnless(active),
      )
    }
    DestinationRowText(row, active, Modifier.weight(1f))
    if (row.current) {
      Icon(painterResource(Res.drawable.ic_check_20), contentDescription = null, tint = colors.accentText)
    }
  }
}

@Composable
private fun DestinationRowText(row: DestinationRowModel, active: Boolean, modifier: Modifier = Modifier) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  Column(modifier) {
    Text(
      text = highlightedMatch(row.title, row.query, colors.accentText),
      style = type.bodyLarge,
      color = colors.text.disabledUnless(active),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    Text(
      text = row.conflictDetail ?: row.subtitle,
      style = type.bodySmall,
      color = (if (row.current) colors.accentText else colors.textSubtle).disabledUnless(active),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun NewFolderAddRow(onClick: () -> Unit) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val shape = GlorianaTheme.shapes.control
  Row(
    Modifier
      .fillMaxWidth()
      .padding(horizontal = spacing.s16, vertical = spacing.s12)
      .heightIn(min = AddRowMinHeight)
      .clip(shape)
      .drawBehind {
        val stroke = Stroke(
          width = 1.dp.toPx(),
          pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())),
        )
        drawRoundRect(color = colors.borderStrong, cornerRadius = CornerRadius(10.dp.toPx()), style = stroke)
      }
      .clickable(
        role = Role.Button,
        indication = GlorianaIndication(shape),
        interactionSource = null,
        onClick = onClick,
      )
      .padding(horizontal = spacing.s16, vertical = spacing.s10),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing.s8, Alignment.CenterHorizontally),
  ) {
    Icon(painterResource(Res.drawable.ic_create_new_folder), contentDescription = null, tint = colors.textMuted)
    Text(
      text = stringResource(Res.string.folder_new),
      style = GlorianaTheme.type.material.labelLarge,
      color = colors.textMuted,
    )
  }
}
