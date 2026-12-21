package dev.marzahn.gloriana.ui.folders

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.marzahn.gloriana.logic.folders.Folder
import dev.marzahn.gloriana.ui.components.EmptyAction
import dev.marzahn.gloriana.ui.components.EmptyBlock
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.RetryNote
import dev.marzahn.gloriana.ui.lists.drawnBoxInset
import dev.marzahn.gloriana.ui.navigation.TopLevelContent
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.add
import dev.marzahn.gloriana.ui.resources.folder_delete_failed_detail
import dev.marzahn.gloriana.ui.resources.folder_delete_failed_headline
import dev.marzahn.gloriana.ui.resources.ic_add_20
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

internal fun LazyListScope.folderBarAndDeleteError(
  rootLabel: StringResource,
  folderPath: List<Folder>,
  deleteFailedFolder: Folder?,
  density: ListDensity,
  actions: FolderNavigationActions,
) {
  item(key = "folder-bar") {
    FolderBar(
      rootLabel = stringResource(rootLabel),
      path = folderPath,
      density = density,
      onSelectFolder = actions.onOpenFolder,
      onRenameFolder = actions.onRenameFolder,
      onMoveFolder = actions.onMoveFolder,
      onDeleteFolder = actions.onDeleteFolder,
      modifier = Modifier.padding(horizontal = drawnBoxInset(density)),
    )
  }
  deleteFailedFolder?.let { failed ->
    item(key = "folder-delete-failed") {
      RetryNote(
        headline = stringResource(Res.string.folder_delete_failed_headline, failed.name),
        detail = Res.string.folder_delete_failed_detail,
        modifier = Modifier.padding(horizontal = drawnBoxInset(density)),
        onRetry = { actions.onRetryDeleteFolder(failed) },
      )
    }
  }
}

@Composable
internal fun emptyLibraryContent(
  icon: DrawableResource,
  heading: StringResource,
  text: StringResource,
  onCreate: () -> Unit,
): TopLevelContent.Empty = TopLevelContent.Empty(
  EmptyBlock(
    icon = icon,
    heading = stringResource(heading),
    text = stringResource(text),
    action = EmptyAction(
      stringResource(Res.string.add),
      Res.drawable.ic_add_20,
      onCreate,
      enabled = true,
    ),
  ),
)
