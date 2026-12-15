package dev.marzahn.gloriana.ui.folders

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.marzahn.gloriana.logic.folders.Folder
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.ui.components.GlorianaMoreMenu
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.ListRow
import dev.marzahn.gloriana.ui.components.RowLine
import dev.marzahn.gloriana.ui.components.RowTile
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.folder_all_kind
import dev.marzahn.gloriana.ui.resources.folder_at_top_kind
import dev.marzahn.gloriana.ui.resources.folder_delete_characters_part
import dev.marzahn.gloriana.ui.resources.folder_delete_lorebooks_part
import dev.marzahn.gloriana.ui.resources.folder_delete_personas_part
import dev.marzahn.gloriana.ui.resources.folder_delete_presets_part
import dev.marzahn.gloriana.ui.resources.folder_in_parent_kind
import dev.marzahn.gloriana.ui.resources.folder_more_for
import dev.marzahn.gloriana.ui.resources.folder_name_duplicate
import dev.marzahn.gloriana.ui.resources.folder_name_duplicate_top
import dev.marzahn.gloriana.ui.resources.folder_name_empty
import dev.marzahn.gloriana.ui.resources.folder_row_empty
import dev.marzahn.gloriana.ui.resources.folder_row_items_and_folders
import dev.marzahn.gloriana.ui.resources.ic_folder
import dev.marzahn.gloriana.ui.resources.library_kind_characters
import dev.marzahn.gloriana.ui.resources.library_kind_lorebooks
import dev.marzahn.gloriana.ui.resources.library_kind_personas
import dev.marzahn.gloriana.ui.resources.library_kind_presets
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

data class FolderRow(
  val folder: Folder,
  val directItemCount: Int,
  val directFolderCount: Int,
)

fun childFolderRows(
  openFolderId: Uuid?,
  allFolders: List<Folder>,
  directItemCounts: Map<Uuid, Int>,
): List<FolderRow> {
  val childCountsByParent = allFolders.groupingBy { it.parentId }.eachCount()
  return allFolders
    .filter { it.parentId == openFolderId }
    .map { folder ->
      FolderRow(
        folder = folder,
        directItemCount = directItemCounts[folder.id] ?: 0,
        directFolderCount = childCountsByParent[folder.id] ?: 0,
      )
    }
}

data class FolderMoveItem(val id: Uuid, val name: String)

sealed interface FolderDialog {
  data class New(
    val parent: Folder?,
    val thenMoveFolder: Folder? = null,
    val thenMoveItem: FolderMoveItem? = null,
  ) : FolderDialog

  data class Rename(val folder: Folder) : FolderDialog

  data class MoveFolder(val folder: Folder) : FolderDialog

  data class MoveItem(val item: FolderMoveItem, val currentFolderId: Uuid?) : FolderDialog
}

class FolderDialogCallbacks(
  val onOpenNewFromMoveFolder: (Folder) -> Unit,
  val onOpenNewFromMoveItem: (FolderMoveItem) -> Unit = {},
  val onDismiss: () -> Unit,
)

@Composable
fun folderErrorText(error: FolderNameError?): String? = when (error) {
  null -> null
  FolderNameError.Empty -> stringResource(Res.string.folder_name_empty)
  is FolderNameError.Duplicate -> if (error.parentName != null) {
    stringResource(Res.string.folder_name_duplicate, error.parentName, error.name)
  } else {
    stringResource(Res.string.folder_name_duplicate_top, error.name)
  }
}

private val LibraryItemKind.pluralLabel: StringResource
  get() = when (this) {
    LibraryItemKind.Character -> Res.string.library_kind_characters
    LibraryItemKind.Persona -> Res.string.library_kind_personas
    LibraryItemKind.Lorebook -> Res.string.library_kind_lorebooks
    LibraryItemKind.Preset -> Res.string.library_kind_presets
  }

val LibraryItemKind.itemCountPlural: PluralStringResource
  get() = when (this) {
    LibraryItemKind.Character -> Res.plurals.folder_delete_characters_part
    LibraryItemKind.Persona -> Res.plurals.folder_delete_personas_part
    LibraryItemKind.Lorebook -> Res.plurals.folder_delete_lorebooks_part
    LibraryItemKind.Preset -> Res.plurals.folder_delete_presets_part
  }

@Composable
fun LibraryItemKind.folderRootLabel(): String =
  stringResource(Res.string.folder_all_kind, stringResource(pluralLabel))

@Composable
private fun LibraryItemKind.newFolderSubtitle(parent: Folder?): String {
  val kindLabel = stringResource(pluralLabel)
  return parent?.let { stringResource(Res.string.folder_in_parent_kind, it.name, kindLabel) }
    ?: stringResource(Res.string.folder_at_top_kind, kindLabel)
}

@Composable
fun FolderOverlays(
  folders: LibraryFolderController,
  dialog: FolderDialog?,
  callbacks: FolderDialogCallbacks,
) {
  val dialogError by folders.dialogError.collectAsStateWithLifecycle()
  val dialogBusy by folders.dialogBusy.collectAsStateWithLifecycle()
  val deletePreview by folders.deletePreview.collectAsStateWithLifecycle()

  when (dialog) {
    is FolderDialog.New -> NewFolderOverlay(folders, dialog, dialogError, dialogBusy, callbacks.onDismiss)
    is FolderDialog.Rename -> RenameFolderSheet(
      currentName = dialog.folder.name,
      error = folderErrorText(dialogError),
      busy = dialogBusy,
      onNameChange = folders::clearError,
      onRename = { name -> folders.rename(dialog.folder, name) { callbacks.onDismiss() } },
      onDismiss = {
        folders.clearError()
        callbacks.onDismiss()
      },
    )
    is FolderDialog.MoveFolder ->
      MoveFolderOverlay(folders, dialog.folder, callbacks.onOpenNewFromMoveFolder, callbacks.onDismiss)
    is FolderDialog.MoveItem ->
      MoveItemOverlay(folders, dialog, callbacks.onOpenNewFromMoveItem, callbacks.onDismiss)
    null -> Unit
  }

  deletePreview?.let { preview ->
    DeleteFolderConfirmation(
      preview = preview,
      itemPlural = folders.kind.itemCountPlural,
      onConfirm = folders::confirmDelete,
      onDismiss = folders::dismissDelete,
      busy = dialogBusy,
    )
  }
}

@Composable
private fun NewFolderOverlay(
  folders: LibraryFolderController,
  dialog: FolderDialog.New,
  dialogError: FolderNameError?,
  dialogBusy: Boolean,
  onDismiss: () -> Unit,
) {
  NewFolderSheet(
    subtitle = folders.kind.newFolderSubtitle(dialog.parent),
    error = folderErrorText(dialogError),
    busy = dialogBusy,
    onNameChange = folders::clearError,
    onCreate = { name ->
      when {
        dialog.thenMoveItem != null ->
          folders.createAndMoveItem(dialog.thenMoveItem.id, dialog.thenMoveItem.name, name, onDismiss)
        dialog.thenMoveFolder != null ->
          folders.create(name, parentId = null) { created ->
            onDismiss()
            folders.move(dialog.thenMoveFolder, created)
          }
        else -> folders.create(name, parentId = dialog.parent?.id) { onDismiss() }
      }
    },
    onDismiss = {
      folders.clearError()
      onDismiss()
    },
  )
}

@Composable
private fun MoveFolderOverlay(
  folders: LibraryFolderController,
  folder: Folder,
  onOpenNew: (Folder) -> Unit,
  onDismiss: () -> Unit,
) {
  val targets by remember(folder.id, folder.parentId) {
    folders.moveTargets(folder.parentId, movingFolderId = folder.id)
  }.collectAsStateWithLifecycle(emptyList())
  MoveToFolderPicker(
    subjectName = folder.name,
    rootLabel = folders.kind.folderRootLabel(),
    targets = targets,
    onPickFolder = { target ->
      onDismiss()
      folders.move(folder, target.folder)
    },
    onNewFolder = { onOpenNew(folder) },
    onDismiss = onDismiss,
  )
}

@Composable
private fun MoveItemOverlay(
  folders: LibraryFolderController,
  dialog: FolderDialog.MoveItem,
  onOpenNew: (FolderMoveItem) -> Unit,
  onDismiss: () -> Unit,
) {
  val targets by remember(dialog.item.id, dialog.currentFolderId) {
    folders.moveTargets(dialog.currentFolderId)
  }.collectAsStateWithLifecycle(emptyList())
  MoveToFolderPicker(
    subjectName = dialog.item.name,
    rootLabel = folders.kind.folderRootLabel(),
    targets = targets,
    onPickFolder = { target ->
      onDismiss()
      folders.moveItem(dialog.item.id, dialog.item.name, target.folder)
    },
    onNewFolder = { onOpenNew(dialog.item) },
    onDismiss = onDismiss,
  )
}

@Composable
fun ItemFolderMoveOverlays(
  item: FolderMoveItem,
  currentFolderId: Uuid?,
  mover: ItemFolderMover,
  movingToFolder: Boolean,
  onDismissMove: () -> Unit,
) {
  var creatingFolder by rememberSaveable { mutableStateOf(false) }
  if (movingToFolder) {
    val targets by remember(item.id, currentFolderId) {
      mover.moveTargets(currentFolderId)
    }.collectAsStateWithLifecycle(emptyList())
    MoveToFolderPicker(
      subjectName = item.name,
      rootLabel = mover.kind.folderRootLabel(),
      targets = targets,
      onPickFolder = { target ->
        onDismissMove()
        mover.moveItem(item.id, item.name, target.folder)
      },
      onNewFolder = {
        onDismissMove()
        mover.clearError()
        creatingFolder = true
      },
      onDismiss = onDismissMove,
    )
  }
  if (creatingFolder) {
    val dialogError by mover.dialogError.collectAsStateWithLifecycle()
    val dialogBusy by mover.dialogBusy.collectAsStateWithLifecycle()
    NewFolderSheet(
      subtitle = mover.kind.newFolderSubtitle(parent = null),
      error = folderErrorText(dialogError),
      busy = dialogBusy,
      onNameChange = mover::clearError,
      onCreate = { name ->
        mover.createAndMoveItem(item.id, item.name, name) { creatingFolder = false }
      },
      onDismiss = {
        mover.clearError()
        creatingFolder = false
      },
    )
  }
}

@Composable
fun FolderListRow(
  item: FolderRow,
  kind: LibraryItemKind,
  density: ListDensity,
  onOpen: (Uuid) -> Unit,
  onRename: (Folder) -> Unit,
  onMove: (Folder) -> Unit,
  onDelete: (Folder) -> Unit,
  modifier: Modifier = Modifier,
) {
  val subtitle = when {
    item.directItemCount == 0 && item.directFolderCount == 0 -> stringResource(Res.string.folder_row_empty)
    item.directFolderCount > 0 -> {
      val itemsPart = pluralStringResource(kind.itemCountPlural, item.directItemCount, item.directItemCount)
      pluralStringResource(
        Res.plurals.folder_row_items_and_folders,
        item.directFolderCount,
        itemsPart,
        item.directFolderCount,
      )
    }
    else -> pluralStringResource(kind.itemCountPlural, item.directItemCount, item.directItemCount)
  }
  ListRow(
    name = item.folder.name,
    line = RowLine.Plain(subtitle),
    onClick = { onOpen(item.folder.id) },
    avatar = { RowTile(Res.drawable.ic_folder, density) },
    modifier = modifier,
    density = density,
    trailing = {
      GlorianaMoreMenu(
        stringResource(Res.string.folder_more_for, item.folder.name),
        folderMenuItems(item.folder, onRename, onMove, onDelete),
      )
    },
  )
}
