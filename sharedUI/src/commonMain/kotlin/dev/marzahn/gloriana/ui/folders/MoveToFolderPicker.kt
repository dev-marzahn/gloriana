package dev.marzahn.gloriana.ui.folders

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.folders.FolderMoveTarget
import dev.marzahn.gloriana.logic.folders.MoveTargetDisabled
import dev.marzahn.gloriana.ui.components.AddRow
import dev.marzahn.gloriana.ui.components.AddRowSize
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.RowTile
import dev.marzahn.gloriana.ui.components.fadeWhenDisabled
import dev.marzahn.gloriana.ui.components.highlightedMatch
import dev.marzahn.gloriana.ui.picker.PickerDialog
import dev.marzahn.gloriana.ui.picker.PickerHeader
import dev.marzahn.gloriana.ui.picker.PickerRowFrame
import dev.marzahn.gloriana.ui.picker.PickerSearchField
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.folder_new
import dev.marzahn.gloriana.ui.resources.ic_create_new_folder_20
import dev.marzahn.gloriana.ui.resources.ic_folder
import dev.marzahn.gloriana.ui.resources.ic_home_20
import dev.marzahn.gloriana.ui.resources.move_to_folder_has_same_name
import dev.marzahn.gloriana.ui.resources.move_to_folder_here
import dev.marzahn.gloriana.ui.resources.move_to_folder_no_match
import dev.marzahn.gloriana.ui.resources.move_to_folder_search
import dev.marzahn.gloriana.ui.resources.move_to_folder_title
import dev.marzahn.gloriana.ui.resources.move_to_folder_top_level
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private val IndentStep = 24.dp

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
    item(key = "no-match") {
      PickerNoMatch(stringResource(Res.string.move_to_folder_no_match, needle), onClearQuery)
    }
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
  val type = GlorianaTheme.type.material
  PickerRowFrame(
    row.current,
    onClick,
    Modifier.padding(horizontal = GlorianaTheme.spacing.s8).fadeWhenDisabled(row.enabled || row.current),
    enabled = row.enabled,
  ) {
    RowTile(row.icon, ListDensity.Screen, Modifier.padding(start = IndentStep * row.depth))
    Column(Modifier.weight(1f)) {
      Text(
        text = highlightedMatch(row.title, row.query, colors.accentText),
        style = type.titleMedium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = row.conflictDetail ?: row.subtitle,
        style = type.bodyMedium,
        color = colors.textMuted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun NewFolderAddRow(onClick: () -> Unit) {
  val spacing = GlorianaTheme.spacing
  AddRow(
    stringResource(Res.string.folder_new),
    onClick,
    AddRowSize.S,
    Modifier.padding(horizontal = spacing.s16, vertical = spacing.s12),
    icon = Res.drawable.ic_create_new_folder_20,
  )
}
