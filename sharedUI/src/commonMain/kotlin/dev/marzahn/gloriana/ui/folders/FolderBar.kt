package dev.marzahn.gloriana.ui.folders

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.folders.Folder
import dev.marzahn.gloriana.ui.components.GlorianaMoreMenu
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.MenuItem
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.delete
import dev.marzahn.gloriana.ui.resources.folder_more_for
import dev.marzahn.gloriana.ui.resources.folder_move_to
import dev.marzahn.gloriana.ui.resources.folder_rename
import dev.marzahn.gloriana.ui.resources.ic_chevron_right
import dev.marzahn.gloriana.ui.resources.ic_delete
import dev.marzahn.gloriana.ui.resources.ic_drive_file_move
import dev.marzahn.gloriana.ui.resources.ic_edit
import dev.marzahn.gloriana.ui.resources.ic_folder_open
import dev.marzahn.gloriana.ui.theme.GlorianaIndication
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

private val BarHeightScreen = 48.dp
private val BarHeightPane = 32.dp
private val FolderIconSize = 20.dp
private val ChevronSize = 18.dp
private val CrumbGap = 4.dp

fun folderPathOf(openFolderId: Uuid?, allFolders: List<Folder>): List<Folder> {
  if (openFolderId == null) return emptyList()
  val byId = allFolders.associateBy { it.id }
  val chain = mutableListOf<Folder>()
  val seen = hashSetOf<Uuid>()
  var cursor: Uuid? = openFolderId
  while (cursor != null && seen.add(cursor)) {
    val folder = byId[cursor] ?: break
    chain.add(folder)
    cursor = folder.parentId
  }
  return chain.asReversed()
}

@Composable
fun FolderBar(
  rootLabel: String,
  path: List<Folder>,
  density: ListDensity,
  onSelectFolder: (Uuid?) -> Unit,
  onRenameFolder: (Folder) -> Unit,
  onMoveFolder: (Folder) -> Unit,
  onDeleteFolder: (Folder) -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val minHeight = if (density == ListDensity.Pane) BarHeightPane else BarHeightScreen
  val scrollState = rememberScrollState()

  LaunchedEffect(path.size, path.lastOrNull()?.id) {
    scrollState.scrollTo(scrollState.maxValue)
  }

  Row(
    modifier.fillMaxWidth().heightIn(min = minHeight),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Row(
      Modifier
        .weight(1f)
        .horizontalScroll(scrollState)
        .semantics { heading() },
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(CrumbGap),
    ) {
      Icon(
        painterResource(Res.drawable.ic_folder_open),
        contentDescription = null,
        modifier = Modifier.size(FolderIconSize),
        tint = colors.textSubtle,
      )
      CrumbSegment(
        label = rootLabel,
        current = path.isEmpty(),
        minHeight = minHeight,
        onClick = { onSelectFolder(null) },
      )
      path.forEachIndexed { index, folder ->
        Icon(
          painterResource(Res.drawable.ic_chevron_right),
          contentDescription = null,
          modifier = Modifier.size(ChevronSize),
          tint = colors.textSubtle,
        )
        CrumbSegment(
          label = folder.name,
          current = index == path.lastIndex,
          minHeight = minHeight,
          onClick = { onSelectFolder(folder.id) },
        )
      }
    }
    path.lastOrNull()?.let { current ->
      GlorianaMoreMenu(
        contentDescription = stringResource(Res.string.folder_more_for, current.name),
        items = folderMenuItems(
          folder = current,
          onRename = onRenameFolder,
          onMove = onMoveFolder,
          onDelete = onDeleteFolder,
        ),
      )
    }
  }
}

@Composable
fun folderMenuItems(
  folder: Folder,
  onRename: (Folder) -> Unit,
  onMove: (Folder) -> Unit,
  onDelete: (Folder) -> Unit,
): List<MenuItem> = listOf(
  MenuItem(stringResource(Res.string.folder_rename), Res.drawable.ic_edit, { onRename(folder) }),
  MenuItem(stringResource(Res.string.folder_move_to), Res.drawable.ic_drive_file_move, { onMove(folder) }),
  MenuItem(stringResource(Res.string.delete), Res.drawable.ic_delete, { onDelete(folder) }),
)

@Composable
private fun CrumbSegment(
  label: String,
  current: Boolean,
  minHeight: androidx.compose.ui.unit.Dp,
  onClick: () -> Unit,
) {
  val colors = GlorianaTheme.colors
  val shape = GlorianaTheme.shapes.control
  Box(
    Modifier
      .heightIn(min = minHeight)
      .clip(shape)
      .clickable(
        enabled = !current,
        role = Role.Button,
        indication = GlorianaIndication(shape),
        interactionSource = null,
        onClick = onClick,
      )
      .padding(horizontal = CrumbGap),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = label,
      style = GlorianaTheme.type.material.labelLarge,
      color = if (current) colors.text else colors.textMuted,
      maxLines = 1,
    )
  }
}
